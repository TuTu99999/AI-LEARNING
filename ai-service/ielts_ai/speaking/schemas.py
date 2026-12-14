"""Strict schemas for the audio-aware Speaking pipeline."""

from __future__ import annotations

from typing import Literal

from pydantic import Field, field_validator, model_validator

from ielts_ai.schemas.common import Band, Confidence, StrictModel


SpeakingPart = Literal["part1", "part2", "part3"]
SPEAKING_CRITERIA = (
    "fluency_coherence",
    "lexical_resource",
    "grammatical_range_accuracy",
    "pronunciation",
)


class AudioQuality(StrictModel):
    status: Literal["PASS", "WARN", "REJECT"]
    reason_codes: list[str]


class AudioFeatures(StrictModel):
    sample_rate: int = 16_000
    audio_duration_seconds: float = Field(ge=0)
    speech_duration_seconds: float = Field(ge=0)
    words_per_minute: float = Field(ge=0)
    articulation_rate: float = Field(ge=0)
    pause_ratio: float = Field(ge=0, le=1)
    long_pause_count: int = Field(ge=0)
    filled_pause_count: int = Field(ge=0)
    repetition_count: int = Field(ge=0)
    self_correction_count: int = Field(ge=0)
    mean_run_length_words: float = Field(ge=0)
    asr_confidence: Confidence
    intelligibility_proxy: Confidence
    rms_level: float = Field(ge=0)
    clipping_ratio: float = Field(ge=0, le=1)
    snr_proxy_db: float
    quality: AudioQuality
    pronunciation_analysis: dict | None = None


class SpeakingResponseInput(StrictModel):
    part: SpeakingPart
    question: str = Field(min_length=1)
    text: str = Field(min_length=1)
    duration: float = Field(default=0, ge=0)
    audio_features: AudioFeatures | None = None


class SpeakingEvidence(StrictModel):
    evidence_id: str = Field(min_length=1, max_length=64)
    source_type: Literal["transcript", "audio_feature"]
    part: SpeakingPart
    criterion: str
    quote: str | None = None
    feature_name: str | None = None
    feature_value: float | int | str | None = None
    reason: str = Field(min_length=1)


class SpeakingAnalyzerResult(StrictModel):
    covered_parts: list[SpeakingPart]
    missing_parts: list[SpeakingPart]
    evidence: list[SpeakingEvidence] = Field(min_length=1, max_length=60)
    provisional_band_range: tuple[Band, Band]
    audio_quality_warnings: list[str]


class SpeakingCriterionResult(StrictModel):
    band: Band | None
    confidence: Confidence
    evidence_ids: list[str]
    feedback: str = Field(default="", max_length=2_000)

    @field_validator("band")
    @classmethod
    def require_half_band(cls, value: float | None) -> float | None:
        if value is not None and abs(value * 2 - round(value * 2)) > 1e-9:
            raise ValueError("IELTS bands must use 0.5 increments")
        return value


class SpeakingScoreCriterion(StrictModel):
    band: Band | None
    confidence: Confidence
    evidence_ids: list[str]

    @field_validator("band")
    @classmethod
    def require_half_band(cls, value: float | None) -> float | None:
        if value is not None and abs(value * 2 - round(value * 2)) > 1e-9:
            raise ValueError("IELTS bands must use 0.5 increments")
        return value


class SpeakingScoreResult(StrictModel):
    schema_version: Literal["2.0"]
    skill: Literal["speaking"]
    criteria: dict[str, SpeakingScoreCriterion]
    retrieval_document_ids: list[str]
    model_confidence: Confidence
    pronunciation_status: Literal["AVAILABLE", "EXPERIMENTAL", "INSUFFICIENT_AUDIO_EVIDENCE"]

    @model_validator(mode="after")
    def validate_criteria(self):
        if set(self.criteria) != set(SPEAKING_CRITERIA):
            raise ValueError("Speaking scorer must return exactly four criteria")
        return self


class SpeakingAudioScoreCriterion(SpeakingScoreCriterion):
    """Valid audio requests require a numeric, experimental estimate."""

    band: Band


class SpeakingAudioScoreResult(SpeakingScoreResult):
    criteria: dict[str, SpeakingAudioScoreCriterion]
    pronunciation_status: Literal["EXPERIMENTAL"]


class SpeakingExaminerResult(StrictModel):
    schema_version: Literal["2.0"]
    skill: Literal["speaking"]
    criteria: dict[str, SpeakingCriterionResult]
    strengths: list[str] = Field(default_factory=list, max_length=3)
    priority_improvements: list[str] = Field(default_factory=list, max_length=3)
    retrieval_document_ids: list[str]
    model_confidence: Confidence
    pronunciation_status: Literal["AVAILABLE", "EXPERIMENTAL", "INSUFFICIENT_AUDIO_EVIDENCE"]

    @model_validator(mode="after")
    def validate_criteria(self) -> "SpeakingExaminerResult":
        if set(self.criteria) != set(SPEAKING_CRITERIA):
            raise ValueError("Speaking examiner must return exactly four criteria")
        pronunciation = self.criteria["pronunciation"].band
        if self.pronunciation_status == "INSUFFICIENT_AUDIO_EVIDENCE" and pronunciation is not None:
            raise ValueError("Pronunciation band requires audio evidence")
        return self


class SpeakingReviewerResult(StrictModel):
    decision: Literal["CONFIRM", "ADJUST", "REJECT"]
    criteria: dict[str, SpeakingCriterionResult] | None = None
    pronunciation_status: Literal["AVAILABLE", "EXPERIMENTAL", "INSUFFICIENT_AUDIO_EVIDENCE"]
    rationale: str = Field(min_length=1, max_length=2_000)


class SpeakingAudioCriterionResult(SpeakingCriterionResult):
    band: Band


class SpeakingAudioReviewerResult(SpeakingReviewerResult):
    criteria: dict[str, SpeakingAudioCriterionResult] | None = None
    pronunciation_status: Literal["EXPERIMENTAL"]

    @model_validator(mode="after")
    def require_complete_adjustment(self):
        if self.decision == "ADJUST" and (
            self.criteria is None or set(self.criteria) != set(SPEAKING_CRITERIA)
        ):
            raise ValueError("Audio reviewer adjustments require all four numeric criteria")
        return self


class SpeakingReviewSummary(StrictModel):
    required: bool
    performed: bool
    decision: Literal["PENDING", "NOT_REQUIRED", "CONFIRM", "ADJUST", "REJECT"]
    reason_codes: list[str]
    rationale: str | None = None


class SpeakingPipelineResult(StrictModel):
    status: Literal["COMPLETED", "REJECTED"]
    criteria: dict[str, SpeakingCriterionResult]
    overall_band: Band | None
    confidence: Confidence | None
    pronunciation_status: Literal["AVAILABLE", "EXPERIMENTAL", "INSUFFICIENT_AUDIO_EVIDENCE"]
    covered_parts: list[SpeakingPart]
    evidence: list[SpeakingEvidence]
    strengths: list[str]
    priority_improvements: list[str]
    review: SpeakingReviewSummary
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
