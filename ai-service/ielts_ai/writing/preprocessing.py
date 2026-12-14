"""Deterministic Writing features; no feature assigns an IELTS band."""

from __future__ import annotations

import re
from collections import Counter

from .schemas import WritingFeatures, WritingTask


WORD_PATTERN = re.compile(r"[A-Za-z]+(?:['’-][A-Za-z]+)?|\d+(?:[.,]\d+)?")
SENTENCE_PATTERN = re.compile(r"[^.!?]+(?:[.!?]+|$)")
CONTROL_PATTERN = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")
STOP_WORDS = {
    "a",
    "an",
    "and",
    "are",
    "as",
    "at",
    "be",
    "by",
    "for",
    "from",
    "in",
    "is",
    "it",
    "of",
    "on",
    "or",
    "that",
    "the",
    "this",
    "to",
    "with",
}


def preprocess_writing(
    task: WritingTask,
    question: str,
    essay: str,
) -> WritingFeatures:
    words = WORD_PATTERN.findall(essay)
    # A single newline is commonly just editor/Markdown word wrapping. IELTS
    # paragraphs are separated by a blank line in the mobile payloads and
    # regression fixtures, so do not inflate the paragraph count for wraps.
    paragraphs = [
        value.strip()
        for value in re.split(r"(?:\r?\n)\s*(?:\r?\n)+", essay.strip())
        if value.strip()
    ]
    sentences = [
        value.strip() for value in SENTENCE_PATTERN.findall(essay) if value.strip()
    ]
    sentence_lengths = [len(WORD_PATTERN.findall(value)) for value in sentences]
    lowered = essay.lower()
    word_count = len(words)
    minimum = 150 if task == "task1" else 250
    return WritingFeatures(
        word_count=word_count,
        paragraph_count=len(paragraphs),
        sentence_count=len(sentences),
        sentence_length_min=min(sentence_lengths, default=0),
        sentence_length_mean=(
            round(sum(sentence_lengths) / len(sentence_lengths), 2)
            if sentence_lengths
            else 0.0
        ),
        sentence_length_max=max(sentence_lengths, default=0),
        repeated_ngrams=_repeated_ngrams(words),
        question_type=_question_type(task, question),
        has_overview_candidate=bool(
            re.search(r"\b(overall|in general|it is clear|it can be seen)\b", lowered)
        ),
        has_thesis_candidate=bool(
            re.search(
                r"\b(i (?:agree|disagree|believe|argue)|this essay|in my (?:view|opinion))\b",
                lowered,
            )
        ),
        has_conclusion_candidate=bool(
            re.search(r"\b(in conclusion|to conclude|to sum up|overall)\b", lowered)
        ),
        prompt_overlap=_prompt_overlap(question, essay),
        control_character_count=len(CONTROL_PATTERN.findall(essay)),
        too_short=word_count < minimum,
        extremely_short=word_count < 20,
    )


def _repeated_ngrams(words: list[str]) -> list[str]:
    lowered = [word.lower() for word in words]
    counts = Counter(
        " ".join(lowered[index : index + 3])
        for index in range(max(0, len(lowered) - 2))
    )
    return [
        f"{phrase} ({count})"
        for phrase, count in sorted(counts.items(), key=lambda item: (-item[1], item[0]))
        if count >= 3
    ][:5]


def _prompt_overlap(question: str, essay: str) -> float:
    prompt_terms = {
        word.lower()
        for word in WORD_PATTERN.findall(question)
        if word.lower() not in STOP_WORDS
    }
    essay_terms = {
        word.lower()
        for word in WORD_PATTERN.findall(essay)
        if word.lower() not in STOP_WORDS
    }
    if not prompt_terms:
        return 0.0
    return round(len(prompt_terms & essay_terms) / len(prompt_terms), 4)


def _question_type(task: WritingTask, question: str) -> str:
    lowered = question.lower()
    if task == "task1":
        for name, terms in (
            ("line", ("line graph", "line chart")),
            ("map", ("map", "plan", "layout")),
            ("table", ("table",)),
            ("pie", ("pie chart",)),
            ("bar", ("bar chart",)),
            ("process", ("process", "stages", "how")),
        ):
            if any(_contains_phrase(lowered, term) for term in terms):
                return name
        return "mixed_or_unknown"
    if _contains_phrase(lowered, "advantages") and _contains_phrase(
        lowered, "disadvantages"
    ):
        return "advantages_disadvantages"
    if _contains_phrase(lowered, "discuss both") or (
        _contains_phrase(lowered, "discuss")
        and len(re.findall(r"\bviews?\b", lowered)) >= 2
    ):
        return "discussion"
    if _contains_phrase(lowered, "problem") and _contains_phrase(lowered, "solution"):
        return "problem_solution"
    if lowered.count("?") >= 2:
        return "two_part"
    if any(term in lowered for term in ("agree or disagree", "to what extent", "your opinion")):
        return "opinion"
    return "essay_unknown"


def _contains_phrase(text: str, phrase: str) -> bool:
    return bool(re.search(rf"\b{re.escape(phrase)}\b", text))
