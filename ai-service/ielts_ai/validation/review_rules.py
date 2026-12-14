"""Deterministic review triggers for Writing examiner output."""

from __future__ import annotations

from dataclasses import dataclass

from ielts_ai.retrieval.models import RetrievalBundle
from ielts_ai.writing.schemas import (
    WritingAnalyzerResult,
    WritingExaminerResult,
    WritingFeatures,
    WritingTask,
)

from .evidence import evidence_validation_failures, referenced_evidence_failures


@dataclass(frozen=True)
class ReviewDecision:
    required: bool
    reason_codes: tuple[str, ...]


def expected_writing_criteria(task: WritingTask) -> tuple[str, ...]:
    task_criterion = "task_achievement" if task == "task1" else "task_response"
    return (
        task_criterion,
        "coherence_cohesion",
        "lexical_resource",
        "grammatical_range_accuracy",
    )


def assess_writing_review(
    *,
    task: WritingTask,
    essay: str,
    features: WritingFeatures,
    analyzer: WritingAnalyzerResult,
    examiner: WritingExaminerResult,
    retrieval: RetrievalBundle,
    model_confidence_threshold: float = 0.75,
    criterion_confidence_threshold: float = 0.65,
) -> ReviewDecision:
    reasons: list[str] = []
    expected = set(expected_writing_criteria(task))
    actual = set(examiner.criteria)
    if actual != expected:
        reasons.append("CRITERIA_MISMATCH")
    if examiner.model_confidence < model_confidence_threshold:
        reasons.append("LOW_MODEL_CONFIDENCE")
    if any(
        value.confidence < criterion_confidence_threshold
        for value in examiner.criteria.values()
    ):
        reasons.append("LOW_CRITERION_CONFIDENCE")

    evidence_issues = evidence_validation_failures(essay, analyzer.evidence)
    reasons.extend(code.split(":", 1)[0] for code in evidence_issues)
    evidence_ids = {item.evidence_id for item in analyzer.evidence}
    reference_issues = referenced_evidence_failures(
        evidence_ids,
        {
            criterion: value.evidence_ids
            for criterion, value in examiner.criteria.items()
        },
    )
    reasons.extend(code.split(":", 1)[0] for code in reference_issues)

    bands = [value.band for value in examiner.criteria.values()]
    if bands and max(bands) - min(bands) > 2.0:
        reasons.append("CRITERION_SPREAD_GT_2")
    if bands:
        task_band = sum(bands) / len(bands)
        low, high = analyzer.provisional_band_range
        if task_band < low - 1.0 or task_band > high + 1.0:
            reasons.append("OUTSIDE_PROVISIONAL_RANGE")
        if features.too_short and task_band > 5.0:
            reasons.append("SHORT_RESPONSE_HIGH_SCORE")

    retrieved_rubric_criteria = {
        hit.document.metadata.get("criterion")
        for hit in retrieval.by_type("rubric_descriptor")
    }
    if not expected.issubset(retrieved_rubric_criteria):
        reasons.append("MISSING_REQUIRED_RUBRIC")

    # The examiner must acknowledge exactly the context it used. Extra IDs are
    # rejected because they cannot be audited against this retrieval run.
    retrieved_ids = set(retrieval.document_ids)
    if not set(examiner.retrieval_document_ids).issubset(retrieved_ids):
        reasons.append("UNKNOWN_RETRIEVAL_DOCUMENT")
    if not examiner.retrieval_document_ids:
        reasons.append("MISSING_RETRIEVAL_CITATION")

    unique_reasons = tuple(dict.fromkeys(reasons))
    return ReviewDecision(required=bool(unique_reasons), reason_codes=unique_reasons)
