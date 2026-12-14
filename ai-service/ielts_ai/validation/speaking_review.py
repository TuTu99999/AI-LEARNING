"""Deterministic Speaking validation and conditional-review rules."""

from __future__ import annotations

from dataclasses import dataclass

from ielts_ai.retrieval.models import RetrievalBundle
from ielts_ai.speaking.schemas import (
    SPEAKING_CRITERIA,
    SpeakingAnalyzerResult,
    SpeakingExaminerResult,
    SpeakingResponseInput,
)


@dataclass(frozen=True)
class SpeakingReviewDecision:
    required: bool
    reason_codes: tuple[str, ...]


def assess_speaking_review(
    *,
    responses: list[SpeakingResponseInput],
    analyzer: SpeakingAnalyzerResult,
    examiner: SpeakingExaminerResult,
    retrieval: RetrievalBundle,
    evaluate_type: str,
    model_confidence_threshold: float = 0.75,
    criterion_confidence_threshold: float = 0.65,
) -> SpeakingReviewDecision:
    reasons: list[str] = []
    if examiner.model_confidence < model_confidence_threshold:
        reasons.append("LOW_MODEL_CONFIDENCE")
    if any(
        value.confidence < criterion_confidence_threshold
        for value in examiner.criteria.values()
    ):
        reasons.append("LOW_CRITERION_CONFIDENCE")
    if set(examiner.criteria) != set(SPEAKING_CRITERIA):
        reasons.append("CRITERIA_MISMATCH")
    allowed_evidence = {item.evidence_id for item in analyzer.evidence}
    if any(
        evidence_id not in allowed_evidence
        for value in examiner.criteria.values()
        for evidence_id in value.evidence_ids
    ):
        reasons.append("UNKNOWN_EVIDENCE_ID")
    allowed_documents = set(retrieval.document_ids)
    if any(item not in allowed_documents for item in examiner.retrieval_document_ids):
        reasons.append("UNKNOWN_RETRIEVAL_DOCUMENT")
    rubric_criteria = {
        hit.document.metadata.get("criterion")
        for hit in retrieval.hits
        if hit.document.document_type == "rubric_descriptor"
    }
    if not set(SPEAKING_CRITERIA).issubset(rubric_criteria):
        reasons.append("MISSING_RUBRIC_DESCRIPTOR")
    if evaluate_type == "full" and set(analyzer.covered_parts) != {"part1", "part2", "part3"}:
        reasons.append("INCOMPLETE_PART_COVERAGE")
    for response in responses:
        if response.audio_features is None:
            continue
        if response.audio_features.quality.status != "PASS":
            reasons.append("AUDIO_QUALITY_WARNING")
        if response.audio_features.asr_confidence < 0.60:
            reasons.append("LOW_ASR_CONFIDENCE")
    return SpeakingReviewDecision(bool(reasons), tuple(dict.fromkeys(reasons)))
