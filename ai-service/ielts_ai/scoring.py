"""Deterministic validation and IELTS band normalization."""

from __future__ import annotations

from decimal import Decimal, ROUND_HALF_UP
from typing import Any

from .errors import ModelResponseError


SPEAKING_CRITERIA = (
    "fluency_coherence",
    "lexical_resource",
    "grammatical_range_accuracy",
    "pronunciation",
)
WRITING_CRITERIA = (
    "task_achievement",
    "coherence_cohesion",
    "lexical_resource",
    "grammatical_range_accuracy",
)


def round_half(value: Any) -> float:
    try:
        number = float(value)
    except (TypeError, ValueError) as exc:
        raise ModelResponseError(f"Invalid band value: {value!r}") from exc
    if not 0.0 <= number <= 9.0:
        raise ModelResponseError(f"Band value outside 0-9: {number}")
    return float(
        (Decimal(str(number)) * 2).quantize(Decimal("1"), rounding=ROUND_HALF_UP)
        / 2
    )


def normalize_evaluation(evaluation: dict, criteria_names: tuple[str, ...]) -> dict:
    criteria = evaluation.get("criteria_scores")
    if not isinstance(criteria, dict):
        raise ModelResponseError("Missing criteria_scores object")
    missing = [name for name in criteria_names if criteria.get(name) is None]
    if missing:
        raise ModelResponseError(f"Missing criterion scores: {', '.join(missing)}")
    normalized = {name: round_half(criteria[name]) for name in criteria_names}
    evaluation["criteria_scores"] = normalized
    evaluation["overall_band"] = round_half(
        sum(normalized.values()) / len(normalized)
    )
    if "detailed_feedback" in evaluation and not isinstance(
        evaluation["detailed_feedback"], (str, dict)
    ):
        evaluation["detailed_feedback"] = str(evaluation["detailed_feedback"])
    return evaluation
