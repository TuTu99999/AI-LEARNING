"""Internal API v2 request and response contracts."""

from __future__ import annotations

from typing import Literal

from pydantic import Field, model_validator

from .common import ApiModel, Band, Confidence


class VersionedRequestV2(ApiModel):
    request_id: str = Field(alias="requestId", min_length=1, max_length=128)
    idempotency_key: str = Field(
        alias="idempotencyKey", min_length=1, max_length=256
    )
    rubric_version: str = Field(alias="rubricVersion", min_length=1)
    prompt_bundle_version: str = Field(alias="promptBundleVersion", min_length=1)
    retrieval_index_version: str = Field(
        alias="retrievalIndexVersion", min_length=1
    )


class WritingEvaluationRequestV2(VersionedRequestV2):
    task: Literal["task1", "task2"]
    question: str = Field(min_length=1, max_length=20_000)
    text: str = Field(min_length=1, max_length=50_000)
    word_count: int | None = Field(default=None, alias="wordCount", ge=0)


class SpeakingResponseV2(ApiModel):
    part: Literal["part1", "part2", "part3"]
    question: str = Field(min_length=1, max_length=20_000)
    text: str = Field(min_length=1, max_length=50_000)
    duration: float = Field(default=0.0, ge=0.0)
    audio_features: dict | None = Field(default=None, alias="audioFeatures")


class SpeakingEvaluationRequestV2(VersionedRequestV2):
    evaluate_type: Literal["full", "single_part"] = Field(alias="evaluateType")
    part: Literal["part1", "part2", "part3"] | None = None
    responses: list[SpeakingResponseV2] = Field(min_length=1, max_length=50)
    audio_reference: str | None = Field(
        default=None,
        alias="audioReference",
        max_length=2_000,
    )

    @model_validator(mode="after")
    def validate_part_coverage(self):
        if self.evaluate_type == "single_part" and self.part is None:
            raise ValueError("part is required for single_part evaluation")
        if self.part and any(response.part != self.part for response in self.responses):
            raise ValueError("all responses must match the requested part")
        return self


class CriterionResultV2(ApiModel):
    band: Band | None
    confidence: Confidence | None
    evidence_ids: list[str] = Field(alias="evidenceIds")
    feedback: str


class ReviewResultV2(ApiModel):
    required: bool
    performed: bool
    reason_codes: list[str] = Field(alias="reasonCodes")


class VersionSnapshotV2(ApiModel):
    model: str
    rubric: str
    prompts: str
    retrieval_index: str = Field(alias="retrievalIndex")


class EvaluationResultV2(ApiModel):
    schema_version: Literal["2.0"] = Field(alias="schemaVersion")
    status: Literal["COMPLETED", "REJECTED", "FAILED"]
    request_id: str = Field(alias="requestId")
    idempotency_key: str = Field(alias="idempotencyKey")
    skill: Literal["writing", "speaking"]
    task: Literal["task1", "task2"] | None
    criteria: dict[str, CriterionResultV2]
    task_band: Band | None = Field(alias="taskBand")
    overall_band: Band | None = Field(alias="overallBand")
    confidence: Confidence | None
    review: ReviewResultV2
    strengths: list[str]
    priority_improvements: list[str] = Field(alias="priorityImprovements")
    evidence: list[dict]
    pronunciation_status: str | None = Field(default=None, alias="pronunciationStatus")
    versions: VersionSnapshotV2
