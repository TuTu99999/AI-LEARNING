"""Fast deterministic evidence extraction for IELTS Writing.

The analyzer intentionally does not assign criterion bands.  It produces
auditable spans and structural signals that the single scoring LLM can use.
"""

from __future__ import annotations

import re

from ielts_ai.validation.review_rules import expected_writing_criteria

from .schemas import (
    AnalyzerCoverage,
    AnalyzerStructure,
    ErrorCandidate,
    WritingAnalyzerResult,
    WritingEvidence,
    WritingFeatures,
    WritingTask,
)


SENTENCE_PATTERN = re.compile(r"[^.!?]+(?:[.!?]+|$)")
AGREEMENT_PATTERN = re.compile(
    r"\b(?:graph|chart|table|figure|percentage|region|europe|asia|it)\s+"
    r"(?:give|show|rise|grow|begin)\b|"
    r"\b(?:regions|places|figures|percentages)\s+(?:was|has)\b",
    re.IGNORECASE,
)
VERB_FORM_PATTERN = re.compile(
    r"\b(?:it|this|that|europe|asia|america)\s+(?:rise|grow|begin)\b",
    re.IGNORECASE,
)


class DeterministicWritingAnalyzer:
    """Extract stable features and exact evidence offsets in a few milliseconds."""

    def analyze(
        self,
        *,
        task: WritingTask,
        question: str,
        essay: str,
        features: WritingFeatures,
    ) -> WritingAnalyzerResult:
        del question  # Prompt coverage is already represented in ``features``.
        criteria = expected_writing_criteria(task)
        spans = self._sentence_spans(essay)
        if not spans:
            spans = [(0, len(essay), essay)]

        evidence: list[WritingEvidence] = []
        evidence_by_criterion: dict[str, WritingEvidence] = {}
        for index, criterion in enumerate(criteria):
            start, end, quote = self._select_span(
                criterion=criterion,
                spans=spans,
                fallback_index=index,
            )
            grammar_errors = self._grammar_signal_count(quote)
            signal = (
                "error"
                if criterion == "grammatical_range_accuracy" and grammar_errors
                else "weakness" if features.too_short else "strength"
            )
            reason = self._evidence_reason(criterion, features)
            if criterion == "grammatical_range_accuracy" and grammar_errors:
                reason = f"Detected {grammar_errors} recurring agreement/verb-form signal(s)"
            evidence.append(
                WritingEvidence(
                    evidence_id=f"writing-{index + 1}",
                    start=start,
                    end=end,
                    quote=quote,
                    criterion=criterion,
                    signal=signal,
                    reason=reason,
                )
            )
            evidence_by_criterion[criterion] = evidence[-1]

        missing = self._missing_requirements(task, features)
        lexical_evidence = evidence_by_criterion["lexical_resource"]
        errors = [
            ErrorCandidate(
                error_code="REPEATED_TRIGRAM",
                evidence_id=lexical_evidence.evidence_id,
                suggestion=f"Reduce repetition of: {phrase}",
            )
            for phrase in features.repeated_ngrams[:3]
        ]
        grammar_evidence = evidence_by_criterion["grammatical_range_accuracy"]
        if AGREEMENT_PATTERN.search(essay):
            errors.append(
                ErrorCandidate(
                    error_code="SUBJECT_VERB_AGREEMENT_SIGNAL",
                    evidence_id=grammar_evidence.evidence_id,
                    suggestion="Check subject-verb agreement throughout the response.",
                )
            )
        if VERB_FORM_PATTERN.search(essay):
            errors.append(
                ErrorCandidate(
                    error_code="TENSE_OR_VERB_FORM_SIGNAL",
                    evidence_id=grammar_evidence.evidence_id,
                    suggestion="Use the correct tense and third-person verb form.",
                )
            )
        return WritingAnalyzerResult(
            task_type=task,
            coverage=AnalyzerCoverage(
                answered_all_parts=not missing,
                missing_requirements=missing,
            ),
            structure=AnalyzerStructure(
                has_thesis=features.has_thesis_candidate if task == "task2" else None,
                has_overview=features.has_overview_candidate if task == "task1" else None,
                has_conclusion=features.has_conclusion_candidate,
                paragraph_count=features.paragraph_count,
            ),
            evidence=evidence,
            error_candidates=errors,
            provisional_band_range=self._broad_range(features),
        )

    @staticmethod
    def _sentence_spans(text: str) -> list[tuple[int, int, str]]:
        spans: list[tuple[int, int, str]] = []
        for match in SENTENCE_PATTERN.finditer(text):
            raw = match.group(0)
            leading = len(raw) - len(raw.lstrip())
            quote = raw.strip()
            if not quote:
                continue
            start = match.start() + leading
            spans.append((start, start + len(quote), quote[:1_500]))
        return spans

    @classmethod
    def _select_span(
        cls,
        *,
        criterion: str,
        spans: list[tuple[int, int, str]],
        fallback_index: int,
    ) -> tuple[int, int, str]:
        if criterion == "grammatical_range_accuracy":
            return max(spans, key=lambda item: cls._grammar_signal_count(item[2]))
        return spans[min(fallback_index, len(spans) - 1)]

    @staticmethod
    def _grammar_signal_count(text: str) -> int:
        return len(AGREEMENT_PATTERN.findall(text)) + len(VERB_FORM_PATTERN.findall(text))

    @staticmethod
    def _missing_requirements(task: WritingTask, features: WritingFeatures) -> list[str]:
        missing: list[str] = []
        if features.prompt_overlap < 0.08:
            missing.append("LOW_PROMPT_TERM_COVERAGE")
        if task == "task1" and not features.has_overview_candidate:
            missing.append("NO_CLEAR_OVERVIEW_SIGNAL")
        if task == "task2" and not features.has_thesis_candidate:
            missing.append("NO_CLEAR_POSITION_SIGNAL")
        if features.too_short:
            missing.append("BELOW_RECOMMENDED_WORD_COUNT")
        return missing

    @staticmethod
    def _evidence_reason(criterion: str, features: WritingFeatures) -> str:
        if criterion in {"task_achievement", "task_response"}:
            return f"Prompt coverage signal={features.prompt_overlap:.2f}"
        if criterion == "coherence_cohesion":
            return f"Structure contains {features.paragraph_count} paragraphs"
        if criterion == "lexical_resource":
            return f"Detected {len(features.repeated_ngrams)} repeated trigrams"
        return (
            "Sentence length range "
            f"{features.sentence_length_min}-{features.sentence_length_max} words"
        )

    @staticmethod
    def _broad_range(features: WritingFeatures) -> tuple[float, float]:
        if features.too_short:
            return (2.0, 5.5)
        return (3.0, 8.5)
