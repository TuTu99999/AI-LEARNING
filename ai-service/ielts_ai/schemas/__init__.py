"""Validated API and model-output contracts."""

from .legacy import SpeakingLlmEvaluation, WritingLlmEvaluation
from .v2 import (
    EvaluationResultV2,
    SpeakingEvaluationRequestV2,
    WritingEvaluationRequestV2,
)

__all__ = [
    "EvaluationResultV2",
    "SpeakingEvaluationRequestV2",
    "SpeakingLlmEvaluation",
    "WritingEvaluationRequestV2",
    "WritingLlmEvaluation",
]
