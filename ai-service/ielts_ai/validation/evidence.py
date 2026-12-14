"""Validate that evidence IDs and quoted offsets are grounded in the input."""

from __future__ import annotations

from ielts_ai.writing.schemas import WritingEvidence


def align_evidence_offsets(
    source_text: str,
    evidence: list[WritingEvidence],
) -> list[WritingEvidence]:
    """Correct offset-only model mistakes when the exact quote exists.

    The quote itself is never rewritten. If it does not occur verbatim in the
    source, validation still fails and the Reviewer path is triggered.
    """
    aligned = []
    for item in evidence:
        occurrences = _occurrences(source_text, item.quote)
        if not occurrences:
            aligned.append(item)
            continue
        start = min(occurrences, key=lambda value: abs(value - item.start))
        aligned.append(
            item.model_copy(update={"start": start, "end": start + len(item.quote)})
        )
    return aligned


def evidence_validation_failures(
    source_text: str,
    evidence: list[WritingEvidence],
) -> list[str]:
    failures: list[str] = []
    identifiers: set[str] = set()
    for item in evidence:
        if item.evidence_id in identifiers:
            failures.append(f"DUPLICATE_EVIDENCE_ID:{item.evidence_id}")
        identifiers.add(item.evidence_id)
        if item.end > len(source_text):
            failures.append(f"EVIDENCE_RANGE_OUTSIDE_INPUT:{item.evidence_id}")
            continue
        if source_text[item.start : item.end] != item.quote:
            failures.append(f"EVIDENCE_QUOTE_MISMATCH:{item.evidence_id}")
    return failures


def referenced_evidence_failures(
    valid_ids: set[str],
    criterion_ids: dict[str, list[str]],
) -> list[str]:
    failures = []
    for criterion, identifiers in criterion_ids.items():
        for identifier in identifiers:
            if identifier not in valid_ids:
                failures.append(f"UNKNOWN_EVIDENCE_ID:{criterion}:{identifier}")
    return failures


def _occurrences(text: str, quote: str) -> list[int]:
    values = []
    start = 0
    while True:
        index = text.find(quote, start)
        if index < 0:
            return values
        values.append(index)
        start = index + 1
