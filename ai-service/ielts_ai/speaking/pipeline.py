"""Deterministic orchestration for audio-aware IELTS Speaking evaluation."""

from __future__ import annotations

from statistics import mean
from time import perf_counter

from ielts_ai.agents.speaking import (
    SpeakingExaminerAgent,
    SpeakingReviewerAgent,
    deterministic_audio_evidence,
)
from ielts_ai.retrieval.models import RetrievalQuery
from ielts_ai.scoring import round_half
from ielts_ai.validation.speaking_review import assess_speaking_review

from .schemas import (
    SPEAKING_CRITERIA,
    SpeakingEvidence,
    SpeakingPipelineResult,
    SpeakingResponseInput,
    SpeakingReviewSummary,
    SpeakingExaminerResult,
)
from .analyzer import DeterministicSpeakingAnalyzer


class SpeakingPipeline:
    """Code analyzer -> compact Hybrid RAG -> one blocking Examiner call."""

    def __init__(self, runtime) -> None:
        if runtime.speaking_retriever is None:
            raise RuntimeError("Speaking hybrid retriever is not initialized")
        self.runtime = runtime
        self.retriever = runtime.speaking_retriever
        self.analyzer = DeterministicSpeakingAnalyzer()
        self.examiner = SpeakingExaminerAgent(runtime.llm)
        self.reviewer = SpeakingReviewerAgent(runtime.llm)

    def evaluate(
        self,
        *,
        responses: list[dict],
        evaluate_type: str,
        part: str | None,
    ) -> SpeakingPipelineResult:
        started = perf_counter()
        values = [SpeakingResponseInput.model_validate(item) for item in responses]
        rejected = [
            reason
            for item in values
            if item.audio_features is not None
            for reason in item.audio_features.quality.reason_codes
            if item.audio_features.quality.status == "REJECT"
        ]
        if rejected:
            return self._rejected(
                reason="Audio quality gate rejected input: " + ", ".join(sorted(set(rejected)))
            )

        analyzer = self.analyzer.analyze(values)
        generated_evidence = self._valid_transcript_evidence(values, analyzer.evidence)
        audio_evidence = [
            SpeakingEvidence.model_validate(item)
            for item in deterministic_audio_evidence(values)
        ]
        analyzer = analyzer.model_copy(update={"evidence": generated_evidence + audio_evidence})
        analyzed_at = perf_counter()
        target_part = "full_session" if evaluate_type == "full" else (part or values[0].part)
        retrieval = self.retriever.retrieve(
            RetrievalQuery(
                text=self._retrieval_query(values, analyzer),
                skill="speaking",
                task_or_part=target_part,
                rubric_version=self.runtime.settings.rubric_version,
                required_criteria=SPEAKING_CRITERIA,
                provisional_band_range=analyzer.provisional_band_range,
            )
        )
        retrieved_at = perf_counter()
        pronunciation_available = self._pronunciation_evidence_available(values)
        examiner_call = self.examiner.run(
            responses=values,
            analyzer=analyzer,
            retrieval=retrieval,
            pronunciation_evidence_available=pronunciation_available,
            evaluate_type=evaluate_type,
        )
        examiner = self._enforce_pronunciation_policy(examiner_call.value, pronunciation_available)
        examined_at = perf_counter()
        decision = assess_speaking_review(
            responses=values,
            analyzer=analyzer,
            examiner=examiner,
            retrieval=retrieval,
            evaluate_type=evaluate_type,
            model_confidence_threshold=(
                self.runtime.settings.reviewer_model_confidence_threshold
            ),
            criterion_confidence_threshold=(
                self.runtime.settings.reviewer_criterion_confidence_threshold
            ),
        )
        criteria = self._normalize_evidence_references(examiner.criteria, analyzer.evidence)
        pronunciation_status = examiner.pronunciation_status
        review = SpeakingReviewSummary(
            required=decision.required,
            performed=False,
            decision="PENDING" if decision.required else "NOT_REQUIRED",
            reason_codes=list(decision.reason_codes),
        )

        if not pronunciation_available:
            pronunciation = criteria["pronunciation"].model_copy(update={"band": None, "evidence_ids": []})
            criteria = {**criteria, "pronunciation": pronunciation}
            pronunciation_status = "INSUFFICIENT_AUDIO_EVIDENCE"
        elif pronunciation_status == "AVAILABLE":
            pronunciation_status = "EXPERIMENTAL"
        self._validate_evidence(criteria, analyzer.evidence)
        bands = [criteria[name].band for name in SPEAKING_CRITERIA]
        overall = round_half(mean(bands)) if all(value is not None for value in bands) else None
        confidence = mean(value.confidence for value in criteria.values())
        completed_at = perf_counter()
        return SpeakingPipelineResult(
            status="COMPLETED",
            criteria=criteria,
            overall_band=overall,
            confidence=confidence,
            pronunciation_status=pronunciation_status,
            covered_parts=analyzer.covered_parts,
            evidence=analyzer.evidence,
            strengths=examiner.strengths,
            priority_improvements=examiner.priority_improvements,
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
        responses: list[dict],
        evaluate_type: str,
        part: str | None,
        score: SpeakingPipelineResult,
    ) -> SpeakingPipelineResult:
        """Run the Reviewer outside the user-facing scoring critical path."""
        review_started = perf_counter()
        if score.status != "COMPLETED" or not score.review.required:
            return score.model_copy(update={"score_status": "FINAL"})
        values = [SpeakingResponseInput.model_validate(item) for item in responses]
        analyzer = self.analyzer.analyze(values)
        audio_evidence = [
            SpeakingEvidence.model_validate(item)
            for item in deterministic_audio_evidence(values)
        ]
        analyzer = analyzer.model_copy(update={"evidence": self._valid_transcript_evidence(values, analyzer.evidence) + audio_evidence})
        target_part = "full_session" if evaluate_type == "full" else (part or values[0].part)
        retrieval = self.retriever.retrieve(
            RetrievalQuery(
                text=self._retrieval_query(values, analyzer),
                skill="speaking",
                task_or_part=target_part,
                rubric_version=self.runtime.settings.rubric_version,
                required_criteria=SPEAKING_CRITERIA,
                provisional_band_range=analyzer.provisional_band_range,
            )
        )
        pronunciation_available = self._pronunciation_evidence_available(values)
        examiner = SpeakingExaminerResult(
            schema_version="2.0",
            skill="speaking",
            criteria=score.criteria,
            retrieval_document_ids=score.retrieval_document_ids,
            model_confidence=score.confidence or 0.0,
            pronunciation_status=score.pronunciation_status,
        )
        reviewer_call = self.reviewer.run(
            responses=values,
            analyzer=analyzer,
            examiner=examiner,
            retrieval=retrieval,
            reason_codes=tuple(score.review.reason_codes),
            pronunciation_evidence_available=pronunciation_available,
            evaluate_type=evaluate_type,
        )
        reviewer = reviewer_call.value
        if reviewer.decision == "REJECT":
            return self._rejected(
                reason=reviewer.rationale,
                evidence=analyzer.evidence,
                retrieval_audit=retrieval.audit,
                retrieval_ids=retrieval.document_ids,
                retrieval_version=retrieval.index_version,
                examiner_attempts=score.examiner_attempt_count,
                reviewer_attempts=reviewer_call.attempt_count,
                repaired=score.json_repaired or reviewer_call.repaired,
            )
        criteria = score.criteria
        pronunciation_status = score.pronunciation_status
        if reviewer.decision == "ADJUST" and reviewer.criteria:
            criteria = self._normalize_evidence_references(
                reviewer.criteria, analyzer.evidence
            )
            pronunciation_status = reviewer.pronunciation_status
        checked = self._enforce_pronunciation_policy(
            examiner.model_copy(update={"criteria": criteria, "pronunciation_status": pronunciation_status}),
            pronunciation_available,
        )
        criteria = checked.criteria
        pronunciation_status = checked.pronunciation_status
        self._validate_evidence(criteria, analyzer.evidence)
        bands = [criteria[name].band for name in SPEAKING_CRITERIA]
        overall = round_half(mean(bands)) if all(item is not None for item in bands) else None
        return score.model_copy(
            update={
                "criteria": criteria,
                "overall_band": overall,
                "confidence": mean(item.confidence for item in criteria.values()),
                "pronunciation_status": pronunciation_status,
                "score_status": "FINAL",
                "review": SpeakingReviewSummary(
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
    def _normalize_evidence_references(criteria, evidence):
        allowed = {item.evidence_id for item in evidence}
        by_criterion: dict[str, list[str]] = {}
        for item in evidence:
            by_criterion.setdefault(item.criterion, []).append(item.evidence_id)
        normalized = {}
        for name, value in criteria.items():
            identifiers = [item for item in value.evidence_ids if item in allowed]
            if not identifiers and name != "pronunciation":
                identifiers = by_criterion.get(name, [])
            normalized[name] = value.model_copy(update={"evidence_ids": identifiers})
        return normalized

    @staticmethod
    def _valid_transcript_evidence(responses, evidence):
        return [
            item for item in evidence
            if item.source_type == "transcript" and item.quote
            and any(response.part == item.part and item.quote in response.text for response in responses)
        ]

    @staticmethod
    def _pronunciation_evidence_available(responses: list[SpeakingResponseInput]) -> bool:
        return bool(responses) and all(
            item.audio_features is not None
            and item.audio_features.quality.status == "PASS"
            and item.audio_features.asr_confidence >= 0.45
            and item.audio_features.speech_duration_seconds >= 3.0
            for item in responses
        )

    @staticmethod
    def _enforce_pronunciation_policy(examiner, available: bool):
        if available:
            if examiner.criteria["pronunciation"].band is None:
                raise ValueError("Usable audio requires a numeric experimental Pronunciation estimate")
            return examiner.model_copy(update={"pronunciation_status": "EXPERIMENTAL"})
        pronunciation = examiner.criteria["pronunciation"].model_copy(update={"band": None, "evidence_ids": []})
        return examiner.model_copy(
            update={
                "criteria": {**examiner.criteria, "pronunciation": pronunciation},
                "pronunciation_status": "INSUFFICIENT_AUDIO_EVIDENCE",
            }
        )

    @staticmethod
    def _validate_evidence(criteria, evidence) -> None:
        allowed = {item.evidence_id for item in evidence}
        unknown = {
            evidence_id
            for value in criteria.values()
            for evidence_id in value.evidence_ids
            if evidence_id not in allowed
        }
        if unknown:
            raise ValueError(f"Speaking criteria reference unknown evidence: {sorted(unknown)}")

    @staticmethod
    def _retrieval_query(responses, analyzer) -> str:
        session = " ".join(
            f"{item.part} question {item.question} answer {item.text[:800]}"
            for item in responses
        )
        return f"{session} audio warnings {' '.join(analyzer.audio_quality_warnings)}"

    @staticmethod
    def to_legacy(result: SpeakingPipelineResult) -> dict:
        language_scores = [result.criteria[name].band for name in SPEAKING_CRITERIA if name != "pronunciation" and name in result.criteria]
        language_band = round_half(mean(language_scores)) if len(language_scores) == 3 and all(value is not None for value in language_scores) else None
        return {
            "status": result.status,
            "score_status": result.score_status,
            "overall_band": result.overall_band,
            "language_band": language_band,
            "score_scope": "FULL_SESSION_ESTIMATE" if result.overall_band is not None else "LANGUAGE_ONLY",
            "criteria_scores": {name: value.band for name, value in result.criteria.items()},
            "detailed_feedback": "\n".join(value.feedback for value in result.criteria.values()),
            "examiner_feedback": "AI-estimated IELTS Speaking band; pronunciation may be experimental.",
            "strengths": result.strengths,
            "areas_for_improvement": result.priority_improvements,
            "confidence": result.confidence,
            "pronunciation_status": result.pronunciation_status,
            "audio_evidence": [item.model_dump() for item in result.evidence if item.source_type == "audio_feature"],
            "review": result.review.model_dump(),
            "retrieval_audit": result.retrieval_audit,
        }

    @staticmethod
    def _rejected(
        *, reason, evidence=None, retrieval_audit=None, retrieval_ids=None,
        retrieval_version="unavailable", analyzer_attempts=0, examiner_attempts=0,
        reviewer_attempts=0, repaired=False,
    ) -> SpeakingPipelineResult:
        return SpeakingPipelineResult(
            status="REJECTED",
            criteria={},
            overall_band=None,
            confidence=None,
            pronunciation_status="INSUFFICIENT_AUDIO_EVIDENCE",
            covered_parts=[],
            evidence=evidence or [],
            strengths=[],
            priority_improvements=[],
            review=SpeakingReviewSummary(
                required=reviewer_attempts > 0,
                performed=reviewer_attempts > 0,
                decision="REJECT" if reviewer_attempts > 0 else "NOT_REQUIRED",
                reason_codes=[],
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
