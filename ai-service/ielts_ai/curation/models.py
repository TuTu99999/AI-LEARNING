"""Strict schemas for retrieval documents and human-labelled evaluations."""

from __future__ import annotations

from datetime import datetime
from decimal import Decimal, ROUND_HALF_UP
from typing import Literal

from pydantic import Field, field_validator, model_validator

from ielts_ai.schemas.common import Band, BandModel, StrictModel

from .text import normalized_hash


Skill = Literal["writing", "speaking"]
Split = Literal[
    "anchor_candidate",
    "anchor",
    "development",
    "golden",
    "question_bank",
    "rubric",
]


def _criterion_average(scores: dict[str, float]) -> float:
    average = sum(Decimal(str(score)) for score in scores.values()) / Decimal(
        len(scores)
    )
    return float(
        (average * 2).quantize(Decimal("1"), rounding=ROUND_HALF_UP) / 2
    )


class CorpusDocument(StrictModel):
    document_id: str = Field(min_length=1)
    document_type: Literal[
        "anchor_response", "rubric_descriptor", "error_guidance", "speaking_question"
    ]
    content: str = Field(min_length=1)
    embedding_text: str = Field(min_length=1)
    skill: Skill
    task_or_part: str = Field(min_length=1)
    criterion: str = Field(min_length=1)
    band: Band | None = None
    topic: str = Field(min_length=1)
    rubric_version: str = Field(min_length=1)
    label_status: Literal[
        "unverified_legacy",
        "project_authored",
        "ai_silver",
        "human_verified",
        "adjudicated",
    ]
    workflow_status: Literal["DRAFT", "APPROVED", "REJECTED"]
    split: Split
    source_id: str = Field(min_length=1)
    source_license: str = Field(min_length=1)
    source_url: str | None = None
    normalized_hash: str = Field(pattern=r"^[0-9a-f]{64}$")


class HumanLabel(BandModel):
    rater_id: str = Field(min_length=1)
    rater_type: Literal["human", "ai"] = "human"
    model_version: str | None = None
    criterion_scores: dict[str, Band]
    overall_band: Band
    notes: str = ""
    labelled_at: datetime

    @field_validator("criterion_scores")
    @classmethod
    def require_criteria(cls, value: dict[str, float]) -> dict[str, float]:
        if not value:
            raise ValueError("criterion_scores must not be empty")
        if any(
            abs(score * 2 - round(score * 2)) > 1e-9
            for score in value.values()
        ):
            raise ValueError("criterion scores must use 0.5 increments")
        return value

    @model_validator(mode="after")
    def require_consistent_overall(self) -> "HumanLabel":
        expected = _criterion_average(self.criterion_scores)
        if self.overall_band != expected:
            raise ValueError(
                f"overall_band must equal criterion average {expected:.1f}"
            )
        return self


class Adjudication(BandModel):
    adjudicator_id: str = Field(min_length=1)
    adjudicator_type: Literal["human", "ai", "rule"] = "human"
    model_version: str | None = None
    criterion_scores: dict[str, Band]
    overall_band: Band
    rationale: str = Field(min_length=1)
    adjudicated_at: datetime

    @field_validator("criterion_scores")
    @classmethod
    def require_half_band_criteria(
        cls, value: dict[str, float]
    ) -> dict[str, float]:
        if not value:
            raise ValueError("criterion_scores must not be empty")
        if any(
            abs(score * 2 - round(score * 2)) > 1e-9
            for score in value.values()
        ):
            raise ValueError("criterion scores must use 0.5 increments")
        return value

    @model_validator(mode="after")
    def require_consistent_overall(self) -> "Adjudication":
        expected = _criterion_average(self.criterion_scores)
        if self.overall_band != expected:
            raise ValueError(
                f"overall_band must equal criterion average {expected:.1f}"
            )
        return self


class LabelledCase(StrictModel):
    case_id: str = Field(min_length=1)
    skill: Skill
    task_or_part: str = Field(min_length=1)
    prompt: str = Field(min_length=1)
    response: str = Field(min_length=1)
    source_id: str = Field(min_length=1)
    source_license: str = Field(min_length=1)
    split: Literal["development", "golden"]
    label_tier: Literal["human_gold", "ai_silver"] = "human_gold"
    audio_reference: str | None = None
    normalized_hash: str = Field(pattern=r"^[0-9a-f]{64}$")
    labels: list[HumanLabel]
    adjudication: Adjudication | None = None

    @model_validator(mode="after")
    def require_two_independent_raters(self) -> "LabelledCase":
        if self.normalized_hash != normalized_hash(self.response):
            raise ValueError("normalized_hash does not match response")
        expected_criteria = self._expected_criteria()
        for label in self.labels:
            if set(label.criterion_scores) != expected_criteria:
                raise ValueError(
                    f"{label.rater_id} criteria must be {sorted(expected_criteria)}"
                )
        if self.adjudication is not None and (
            set(self.adjudication.criterion_scores) != expected_criteria
        ):
            raise ValueError(
                f"adjudication criteria must be {sorted(expected_criteria)}"
            )
        rater_ids = {label.rater_id for label in self.labels}
        if len(self.labels) != 2 or len(rater_ids) != 2:
            raise ValueError("exactly two distinct raters are required")
        if self.label_tier == "human_gold" and any(
            label.rater_type != "human" for label in self.labels
        ):
            raise ValueError("human_gold requires two human raters")
        if self.labels[0].overall_band != self.labels[1].overall_band:
            if self.adjudication is None:
                raise ValueError("disagreement requires adjudication")
            if (
                self.label_tier == "human_gold"
                and self.adjudication.adjudicator_type != "human"
            ):
                raise ValueError("human_gold disagreement requires human adjudication")
        return self

    def _expected_criteria(self) -> set[str]:
        shared = {
            "lexical_resource",
            "grammatical_range_accuracy",
        }
        if self.skill == "speaking":
            return shared | {"fluency_coherence", "pronunciation"}
        task_criterion = (
            "task_achievement" if self.task_or_part == "task1" else "task_response"
        )
        return shared | {task_criterion, "coherence_cohesion"}
