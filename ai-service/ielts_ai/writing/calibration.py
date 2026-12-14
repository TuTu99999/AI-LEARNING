"""Versioned, task-level calibration for raw Writing criterion bands."""

from __future__ import annotations

from collections.abc import Mapping

from ielts_ai.scoring import round_half

from .schemas import WritingCriterionResult, WritingTask


CALIBRATION_VERSION = "writing-task-offsets-2026-10-06.1"


def calibrate_criteria(
    task: WritingTask,
    criteria: Mapping[str, WritingCriterionResult],
    *,
    task1_offset: float,
    task2_offset: float,
) -> dict[str, WritingCriterionResult]:
    """Apply one transparent offset to every criterion for the selected task.

    Offsets are intentionally coarse and configurable. They correct measured
    model bias without using response text, case IDs or expected labels at
    runtime, and therefore cannot special-case a regression fixture.
    """
    offset = task1_offset if task == "task1" else task2_offset
    if offset == 0:
        return dict(criteria)
    return {
        name: value.model_copy(
            update={
                "band": round_half(min(9.0, max(0.0, value.band + offset)))
            }
        )
        for name, value in criteria.items()
    }
