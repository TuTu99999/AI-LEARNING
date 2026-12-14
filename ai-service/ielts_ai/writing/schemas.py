"""Strict schemas shared by Writing agents, validation and API adapters."""

from __future__ import annotations

from typing import Literal

from pydantic import Field, field_validator, model_validator

from ielts_ai.schemas.common import Band, BandModel, Confidence, StrictModel


WritingTask = Literal["task1", "task2"]


class WritingFeatures(StrictModel):
    word_count: int = Field(ge=0)
    paragraph_count: int = Field(ge=0)
    sentence_count: int = Field(ge=0)
    sentence_length_min: int = Field(ge=0)
    sentence_length_mean: float = Field(ge=0)
    sentence_length_max: int = Field(ge=0)
    repeated_ngrams: list[str]
    question_type: str
    has_overview_candidate: bool
    has_thesis_candidate: bool
    has_conclusion_candidate: bool
    prompt_overlap: float = Field(ge=0.0, le=1.0)
    control_character_count: int = Field(ge=0)
    too_short: bool
    extremely_short: bool


class AnalyzerCoverage(StrictModel):
    answered_all_parts: bool
    missing_requirements: list[str]


class AnalyzerStructure(StrictModel):
    has_thesis: bool | None
    has_overview: bool | None
    has_conclusion: bool | None
    paragraph_count: int = Field(ge=0)


class WritingEvidence(StrictModel):
    evidence_id: str = Field(min_length=1, max_length=64)
    start: int = Field(ge=0)
    end: int = Field(gt=0)
    quote: str = Field(min_length=1, max_length=1_500)
    criterion: str = Field(min_length=1)
    signal: Literal["strength", "weakness", "error"]
    reason: str = Field(min_length=1, max_length=1_000)

    @model_validator(mode="after")
    def validate_range(self) -> "WritingEvidence":
        if self.end <= self.start:
            raise ValueError("evidence end must be greater than start")
        return self


class ErrorCandidate(StrictModel):
    error_code: str = Field(min_length=1)
    evidence_id: str = Field(min_length=1)
    suggestion: str = Field(min_length=1)


class WritingAnalyzerResult(BandModel):
    task_type: WritingTask
    coverage: AnalyzerCoverage
    structure: AnalyzerStructure
    evidence: list[WritingEvidence] = Field(min_length=1, max_length=20)
    error_candidates: list[ErrorCandidate] = Field(default_factory=list, max_length=12)
    provisional_band_range: tuple[Band, Band]

    @model_validator(mode="after")
    def validate_band_range(self) -> "WritingAnalyzerResult":
        if self.provisional_band_range[0] > self.provisional_band_range[1]:
            raise ValueError("provisional_band_range must be ascending")
        identifiers = [item.evidence_id for item in self.evidence]
        if len(identifiers) != len(set(identifiers)):
            raise ValueError("evidence IDs must be unique")
        return self


class WritingCriterionResult(StrictModel):
    band: Band
    confidence: Confidence
    evidence_ids: list[str] = Field(min_length=1, max_length=8)
    feedback: str = Field(default="", max_length=2_000)

    @field_validator("band")
    @classmethod
    def require_half_band(cls, value: float) -> float:
        if abs(value * 2 - round(value * 2)) > 1e-9:
            raise ValueError("IELTS bands must use 0.5 increments")
        return value


class WritingScoreCriterion(StrictModel):
    """Minimal criterion contract used only by the blocking score call."""

    band: Band
    confidence: Confidence
    evidence_ids: list[str] = Field(min_length=1, max_length=8)

    @field_validator("band")
    @classmethod
    def require_half_band(cls, value: float) -> float:
        if abs(value * 2 - round(value * 2)) > 1e-9:
            raise ValueError("IELTS bands must use 0.5 increments")
        return value


class WritingScoreResult(StrictModel):
    schema_version: Literal["2.0"]
    skill: Literal["writing"]
    criteria: dict[str, WritingScoreCriterion]
    retrieval_document_ids: list[str]
    model_confidence: Confidence

    @field_validator("criteria")
    @classmethod
    def require_four_criteria(cls, value):
        if len(value) != 4:
            raise ValueError("Writing scorer must return exactly four criteria")
        return value


class WritingExaminerResult(StrictModel):
    schema_version: Literal["2.0"]
    skill: Literal["writing"]
    criteria: dict[str, WritingCriterionResult]
    strengths: list[str] = Field(default_factory=list, max_length=3)
    priority_improvements: list[str] = Field(default_factory=list, max_length=3)
    retrieval_document_ids: list[str]
    model_confidence: Confidence

    @field_validator("criteria")
    @classmethod
    def require_four_criteria(
        cls, value: dict[str, WritingCriterionResult]
    ) -> dict[str, WritingCriterionResult]:
        if len(value) != 4:
            raise ValueError("Writing examiner must return exactly four criteria")
        return value


class WritingReviewerResult(StrictModel):
    decision: Literal["CONFIRM", "ADJUST", "REJECT"]
    criteria: dict[str, WritingCriterionResult] | None = None
    rationale: str = Field(min_length=1, max_length=2_000)

    @model_validator(mode="after")
    def validate_adjustment(self) -> "WritingReviewerResult":
        if self.decision == "ADJUST" and not self.criteria:
            raise ValueError("ADJUST requires corrected criteria")
        if self.decision != "ADJUST" and self.criteria is not None:
            raise ValueError("Only ADJUST may return corrected criteria")
        return self


class WritingReviewSummary(StrictModel):
    required: bool
    performed: bool
    decision: Literal["PENDING", "NOT_REQUIRED", "CONFIRM", "ADJUST", "REJECT"]
    reason_codes: list[str]
    rationale: str | None = None


class WritingPipelineResult(StrictModel):
    status: Literal["COMPLETED", "REJECTED"]
    task: WritingTask
    criteria: dict[str, WritingCriterionResult]
    task_band: Band | None
    confidence: Confidence | None
    evidence: list[WritingEvidence]
    strengths: list[str]
    priority_improvements: list[str]
    review: WritingReviewSummary
    retrieval_audit: list[dict]
    retrieval_document_ids: list[str]
    retrieval_index_version: str
    analyzer_attempt_count: int = Field(ge=0)
    examiner_attempt_count: int = Field(ge=0)
    reviewer_attempt_count: int = Field(ge=0)
    json_repaired: bool
    rejection_reason: str | None = None
    score_status: Literal["PROVISIONAL", "FINAL"] = "FINAL"
    timings_ms: dict[str, float] = Field(default_factory=dict)

    @model_validator(mode="after")
    def validate_status_payload(self) -> "WritingPipelineResult":
        if self.status == "COMPLETED" and (
            self.task_band is None or len(self.criteria) != 4
        ):
            raise ValueError("COMPLETED result requires task band and four criteria")
        if self.status == "REJECTED" and not self.rejection_reason:
            raise ValueError("REJECTED result requires rejection_reason")
        return self
