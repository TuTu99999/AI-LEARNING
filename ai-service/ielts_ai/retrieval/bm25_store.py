"""Small dependency-free BM25 index with filtering before ranking."""

from __future__ import annotations

import math
import re
from collections import Counter
from typing import Callable, Iterable

from .models import RetrievalDocument


TOKEN_PATTERN = re.compile(r"[a-z0-9]+(?:_[a-z0-9]+)?", re.IGNORECASE)


def tokenize(text: str) -> list[str]:
    return [token.lower() for token in TOKEN_PATTERN.findall(text)]


class Bm25Store:
    """In-memory BM25 index suitable for the current small curated corpus."""

    def __init__(
        self,
        documents: Iterable[RetrievalDocument],
        *,
        k1: float = 1.5,
        b: float = 0.75,
    ) -> None:
        self.documents = list(documents)
        self.k1 = k1
        self.b = b
        self._term_frequencies = [
            Counter(tokenize(document.search_text)) for document in self.documents
        ]
        self._lengths = [sum(frequencies.values()) for frequencies in self._term_frequencies]
        self._average_length = (
            sum(self._lengths) / len(self._lengths) if self._lengths else 0.0
        )
        document_frequencies: Counter[str] = Counter()
        for frequencies in self._term_frequencies:
            document_frequencies.update(frequencies.keys())
        total = len(self.documents)
        self._idf = {
            term: math.log(1.0 + (total - frequency + 0.5) / (frequency + 0.5))
            for term, frequency in document_frequencies.items()
        }

    def search(
        self,
        query: str,
        *,
        k: int,
        predicate: Callable[[RetrievalDocument], bool] | None = None,
    ) -> list[tuple[RetrievalDocument, float]]:
        query_terms = tokenize(query)
        if not query_terms or not self.documents:
            return []
        scores: list[tuple[RetrievalDocument, float]] = []
        for index, document in enumerate(self.documents):
            if predicate is not None and not predicate(document):
                continue
            score = self._score(index, query_terms)
            if score > 0:
                scores.append((document, score))
        scores.sort(key=lambda item: (-item[1], item[0].document_id))
        return scores[: max(1, k)]

    def _score(self, index: int, query_terms: list[str]) -> float:
        frequencies = self._term_frequencies[index]
        document_length = self._lengths[index]
        if not frequencies or self._average_length <= 0:
            return 0.0
        score = 0.0
        for term in query_terms:
            frequency = frequencies.get(term, 0)
            if frequency == 0:
                continue
            denominator = frequency + self.k1 * (
                1.0 - self.b + self.b * document_length / self._average_length
            )
            score += self._idf.get(term, 0.0) * (
                frequency * (self.k1 + 1.0) / denominator
            )
        return score
