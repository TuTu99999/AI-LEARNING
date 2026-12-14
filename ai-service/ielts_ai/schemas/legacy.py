"""Strict contracts for the current single-examiner prompt output."""

from __future__ import annotations

from .common import Band, BandModel, StrictModel


class WritingCriteria(BandModel):
    task_achievement: Band
    coherence_cohesion: Band
    lexical_resource: Band
    grammatical_range_accuracy: Band


class SpeakingCriteria(BandModel):
    fluency_coherence: Band
    lexical_resource: Band
    grammatical_range_accuracy: Band
    pronunciation: Band


class WritingFeedback(StrictModel):
    task_achievement: str
    coherence_cohesion: str
    lexical_resource: str
    grammatical_range_accuracy: str


class WritingLlmEvaluation(BandModel):
    overall_band: Band
    criteria_scores: WritingCriteria
    detailed_feedback: WritingFeedback
    examiner_feedback: str
    strengths: list[str]
    areas_for_improvement: list[str]


class SpeakingLlmEvaluation(BandModel):
    overall_band: Band
    criteria_scores: SpeakingCriteria
    detailed_feedback: str
    examiner_feedback: str
    strengths: list[str]
    areas_for_improvement: list[str]
