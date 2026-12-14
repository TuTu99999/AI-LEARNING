"""Deterministic orchestration for the bounded Writing multi-agent pipeline."""

from __future__ import annotations

from statistics import mean
from time import perf_counter

from ielts_ai.agents.writing import WritingExaminerAgent, WritingReviewerAgent
from ielts_ai.errors import ModelResponseError
from ielts_ai.retrieval.models import RetrievalQuery
from ielts_ai.scoring import round_half
from ielts_ai.validation.evidence import (
    evidence_validation_failures,
    referenced_evidence_failures,
)
from ielts_ai.validation.review_rules import (
    ReviewDecision,
    assess_writing_review,
    expected_writing_criteria,
)

from .preprocessing import preprocess_writing
from .analyzer import DeterministicWritingAnalyzer
from .calibration import calibrate_criteria
from .schemas import (
    WritingCriterionResult,
    WritingExaminerResult,
    WritingPipelineResult,
    WritingReviewSummary,
    WritingTask,
)


class WritingPipeline:
    """Code analyzer -> compact Hybrid RAG -> one blocking Examiner call."""

    def __init__(self, runtime) -> None:
        if runtime.writing_retriever is None:
            raise RuntimeError("Writing hybrid retriever is not initialized")
        self.runtime = runtime
        self.retriever = runtime.writing_retriever
        self.analyzer = DeterministicWritingAnalyzer()
        self.examiner = WritingExaminerAgent(runtime.llm)
        self.reviewer = WritingReviewerAgent(runtime.llm)

    def evaluate(
        self,
        *,
        task: WritingTask,
        question: str,
        essay: str,
    ) -> WritingPipelineResult:
        started = perf_counter()
        features = preprocess_writing(task, question, essay)
        if features.extremely_short:
            return self._rejected(
                task=task,
                reason="Writing response is too short to evaluate reliably",
            )

        analyzer = self.analyzer.analyze(
            task=task,
            question=question,
            essay=essay,
            features=features,
        )
        valid_evidence = [
            item
            for item in analyzer.evidence
            if not evidence_validation_failures(essay, [item])
        ]
        analyzer = analyzer.model_copy(update={"evidence": valid_evidence})
        analyzed_at = perf_counter()
        retrieval = self.retriever.retrieve(
            RetrievalQuery(
                text=self._retrieval_query(question, essay, features, analyzer),
                skill="writing",
                task_or_part=task,
                rubric_version=self.runtime.settings.rubric_version,
                required_criteria=expected_writing_criteria(task),
                provisional_band_range=analyzer.provisional_band_range,
                question_type=features.question_type,
            )
        )
        retrieved_at = perf_counter()
        examiner_call = self.examiner.run(
            task=task,
            question=question,
            essay=essay,
            features=features,
            analyzer=analyzer,
            retrieval=retrieval,
        )
        examiner = examiner_call.value.model_copy(
            update={
                "criteria": calibrate_criteria(
                    task,
                    examiner_call.value.criteria,
                    task1_offset=self.runtime.settings.writing_task1_band_offset,
                    task2_offset=self.runtime.settings.writing_task2_band_offset,
                )
            }
        )
        examined_at = perf_counter()
        decision = assess_writing_review(
            task=task,
            essay=essay,
            features=features,
            analyzer=analyzer,
            examiner=examiner,
            retrieval=retrieval,
            model_confidence_threshold=(
                self.runtime.settings.reviewer_model_confidence_threshold
            ),
            criterion_confidence_threshold=(
                self.runtime.settings.reviewer_criterion_confidence_threshold
            ),
        )
        if analyzer.task_type != task:
            decision = self._add_reason(decision, "ANALYZER_TASK_MISMATCH")

        criteria = self._normalize_evidence_references(
            task, examiner.criteria, valid_evidence
        )
        review = WritingReviewSummary(
            required=decision.required,
            performed=False,
            decision="PENDING" if decision.required else "NOT_REQUIRED",
            reason_codes=list(decision.reason_codes),
        )

        self._validate_criteria_names(task, criteria)
        bands = [criteria[name].band for name in expected_writing_criteria(task)]
        task_band = round_half(mean(bands))
        confidence = round(mean(value.confidence for value in criteria.values()), 4)
        completed_at = perf_counter()
        return WritingPipelineResult(
            status="COMPLETED",
            task=task,
            criteria=criteria,
            task_band=task_band,
            confidence=confidence,
            evidence=valid_evidence,
            strengths=examiner.strengths[:3],
            priority_improvements=examiner.priority_improvements[:3],
            review=review,
            retrieval_audit=retrieval.audit,
            retrieval_document_ids=retrieval.document_ids,
            retrieval_index_version=retrieval.index_version,
            analyzer_attempt_count=0,
            examiner_attempt_count=examiner_call.attempt_count,
            reviewer_attempt_count=0,
            json_repaired=examiner_call.repaired,
            score_status="PROVISIONAL" if decision.required else "FINAL",
            timings_ms={
                "deterministic_analysis": round((analyzed_at - started) * 1_000, 2),
                "hybrid_retrieval": round((retrieved_at - analyzed_at) * 1_000, 2),
                "examiner_llm": round((examined_at - retrieved_at) * 1_000, 2),
                "rule_validation": round((completed_at - examined_at) * 1_000, 2),
                "score_total": round((completed_at - started) * 1_000, 2),
            },
        )

    def review(
        self,
        *,
        task: WritingTask,
        question: str,
        essay: str,
        score: WritingPipelineResult,
    ) -> WritingPipelineResult:
        """Run the slow Reviewer after the provisional score is already visible."""
        review_started = perf_counter()
        if score.status != "COMPLETED" or not score.review.required:
            return score.model_copy(update={"score_status": "FINAL"})
        features = preprocess_writing(task, question, essay)
        analyzer = self.analyzer.analyze(
            task=task, question=question, essay=essay, features=features
        )
        retrieval = self.retriever.retrieve(
            RetrievalQuery(
                text=self._retrieval_query(question, essay, features, analyzer),
                skill="writing",
                task_or_part=task,
                rubric_version=self.runtime.settings.rubric_version,
                required_criteria=expected_writing_criteria(task),
                provisional_band_range=analyzer.provisional_band_range,
                question_type=features.question_type,
            )
        )
        examiner = WritingExaminerResult(
            schema_version="2.0",
            skill="writing",
            criteria=score.criteria,
            retrieval_document_ids=score.retrieval_document_ids,
            model_confidence=score.confidence or 0.0,
        )
        reviewer_call = self.reviewer.run(
            task=task,
            essay=essay,
            analyzer=analyzer,
            examiner=examiner,
            retrieval=retrieval,
            reason_codes=tuple(score.review.reason_codes),
        )
        reviewer = reviewer_call.value
        if reviewer.decision == "REJECT":
            return self._rejected(
                task=task,
                reason=reviewer.rationale,
                evidence=analyzer.evidence,
                retrieval_audit=retrieval.audit,
                retrieval_ids=retrieval.document_ids,
                retrieval_version=retrieval.index_version,
                reason_codes=score.review.reason_codes,
                examiner_attempts=score.examiner_attempt_count,
                reviewer_attempts=reviewer_call.attempt_count,
                repaired=score.json_repaired or reviewer_call.repaired,
            )
        criteria = score.criteria
        if reviewer.decision == "ADJUST" and reviewer.criteria:
            criteria = self._normalize_evidence_references(
                task, reviewer.criteria, analyzer.evidence
            )
            criteria = calibrate_criteria(
                task,
                criteria,
                task1_offset=self.runtime.settings.writing_task1_band_offset,
                task2_offset=self.runtime.settings.writing_task2_band_offset,
            )
        task_band = round_half(
            mean(criteria[name].band for name in expected_writing_criteria(task))
        )
        confidence = round(mean(item.confidence for item in criteria.values()), 4)
        return score.model_copy(
            update={
                "criteria": criteria,
                "task_band": task_band,
                "confidence": confidence,
                "score_status": "FINAL",
                "review": WritingReviewSummary(
                    required=True,
                    performed=True,
                    decision=reviewer.decision,
                    reason_codes=score.review.reason_codes,
                    rationale=reviewer.rationale,
                ),
                "reviewer_attempt_count": reviewer_call.attempt_count,
                "json_repaired": score.json_repaired or reviewer_call.repaired,
                "timings_ms": {
                    **score.timings_ms,
                    "background_reviewer": round(
                        (perf_counter() - review_started) * 1_000, 2
                    ),
                },
            }
        )

    @staticmethod
    def _normalize_evidence_references(task, criteria, evidence):
        by_criterion: dict[str, list[str]] = {}
        allowed = {item.evidence_id for item in evidence}
        for item in evidence:
            by_criterion.setdefault(item.criterion, []).append(item.evidence_id)
        normalized = {}
        for name in expected_writing_criteria(task):
            value = criteria[name]
            identifiers = [item for item in value.evidence_ids if item in allowed]
            if not identifiers:
                identifiers = by_criterion.get(name) or [evidence[0].evidence_id]
            normalized[name] = value.model_copy(update={"evidence_ids": identifiers[:8]})
        return normalized

    @staticmethod
    def to_legacy(result: WritingPipelineResult) -> dict:
        if result.status != "COMPLETED":
            return {
                "status": result.status,
                "score_status": result.score_status,
                "rejection_reason": result.rejection_reason,
                "overall_band": None,
                "criteria_scores": {},
                "detailed_feedback": {},
                "examiner_feedback": result.rejection_reason or "Rejected",
                "strengths": [],
                "areas_for_improvement": [],
                "confidence": None,
                "evidence": [item.model_dump() for item in result.evidence],
                "review": result.review.model_dump(),
                "retrieval_audit": result.retrieval_audit,
            }
        scores = {
            name: value.band for name, value in result.criteria.items()
        }
        feedback = {
            name: value.feedback for name, value in result.criteria.items()
        }
        # The legacy mobile/backend contract calls the task-specific criterion
        # task_achievement for both tasks. Keep that adapter at the boundary.
        if result.task == "task2":
            scores["task_achievement"] = scores.pop("task_response")
            feedback["task_achievement"] = feedback.pop("task_response")
        return {
            "status": result.status,
            "score_status": result.score_status,
            "overall_band": result.task_band,
            "criteria_scores": scores,
            "detailed_feedback": feedback,
            "examiner_feedback": "AI-estimated IELTS band; see evidence-linked criterion feedback.",
            "strengths": result.strengths,
            "areas_for_improvement": result.priority_improvements,
            "confidence": result.confidence,
            "evidence": [item.model_dump() for item in result.evidence],
            "review": result.review.model_dump(),
            "retrieval_audit": result.retrieval_audit,
            "retrieval_document_ids": result.retrieval_document_ids,
            "retrieval_index_version": result.retrieval_index_version,
        }

    @staticmethod
    def _retrieval_query(question, essay, features, analyzer) -> str:
        findings = " ".join(
            f"{item.criterion} {item.signal} {item.reason}"
            for item in analyzer.evidence
        )
        errors = " ".join(item.error_code for item in analyzer.error_candidates)
        return (
            f"Question type {features.question_type}. Prompt: {question}. "
            f"Candidate excerpt: {essay[:1500]}. Findings: {findings}. "
            f"Errors: {errors}."
        )

    @staticmethod
    def _validate_criteria_names(
        task: WritingTask,
        criteria: dict[str, WritingCriterionResult],
    ) -> None:
        expected = set(expected_writing_criteria(task))
        if set(criteria) != expected:
            raise ModelResponseError(
                f"Writing criteria mismatch: expected={sorted(expected)}, "
                f"received={sorted(criteria)}"
            )

    @classmethod
    def _validate_reviewer_adjustment(
        cls,
        *,
        task: WritingTask,
        essay: str,
        evidence,
        criteria: dict[str, WritingCriterionResult],
    ) -> None:
        cls._validate_criteria_names(task, criteria)
        evidence_failures = evidence_validation_failures(essay, evidence)
        reference_failures = referenced_evidence_failures(
            {item.evidence_id for item in evidence},
            {name: value.evidence_ids for name, value in criteria.items()},
        )
        if evidence_failures or reference_failures:
            raise ModelResponseError(
                "Reviewer returned ungrounded evidence references: "
                + ", ".join(evidence_failures + reference_failures)
            )

    @staticmethod
    def _add_reason(decision: ReviewDecision, reason: str) -> ReviewDecision:
        reasons = tuple(dict.fromkeys((*decision.reason_codes, reason)))
        return ReviewDecision(required=True, reason_codes=reasons)

    @staticmethod
    def _rejected(
        *,
        task: WritingTask,
        reason: str,
        evidence=None,
        retrieval_audit=None,
        retrieval_ids=None,
        retrieval_version="unavailable",
        reason_codes=None,
        analyzer_attempts=0,
        examiner_attempts=0,
        reviewer_attempts=0,
        repaired=False,
    ) -> WritingPipelineResult:
        return WritingPipelineResult(
            status="REJECTED",
            task=task,
            criteria={},
            task_band=None,
            confidence=None,
            evidence=evidence or [],
            strengths=[],
            priority_improvements=[],
            review=WritingReviewSummary(
                required=bool(reason_codes),
                performed=reviewer_attempts > 0,
                decision="REJECT" if reviewer_attempts > 0 else "NOT_REQUIRED",
                reason_codes=reason_codes or [],
                rationale=reason,
            ),
            retrieval_audit=retrieval_audit or [],
            retrieval_document_ids=retrieval_ids or [],
            retrieval_index_version=retrieval_version,
            analyzer_attempt_count=analyzer_attempts,
            examiner_attempt_count=examiner_attempts,
            reviewer_attempt_count=reviewer_attempts,
            json_repaired=repaired,
            rejection_reason=reason,
        )
