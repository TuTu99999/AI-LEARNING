"""Rank-fusion and retrieval metric helpers."""

from __future__ import annotations

import math
from collections.abc import Sequence
from typing import Any


def reciprocal_rank_fusion(
    ranked_lists: Sequence[Sequence[str]],
    *,
    rank_constant: int = 60,
    weights: Sequence[float] | None = None,
) -> dict[str, float]:
    if rank_constant <= 0:
        raise ValueError("rank_constant must be positive")
    resolved_weights = list(weights or [1.0] * len(ranked_lists))
    if len(resolved_weights) != len(ranked_lists):
        raise ValueError("weights must match ranked_lists length")
    scores: dict[str, float] = {}
    for ranked, weight in zip(ranked_lists, resolved_weights):
        for rank, document_id in enumerate(ranked, 1):
            scores[document_id] = scores.get(document_id, 0.0) + weight / (
                rank_constant + rank
            )
    return scores


def ndcg_at_k(relevances: Sequence[float], *, k: int) -> float:
    values = list(relevances[:k])
    if not values:
        return 0.0

    def dcg(items: Sequence[float]) -> float:
        return sum(
            (2.0**relevance - 1.0) / math.log2(rank + 1.0)
            for rank, relevance in enumerate(items, 1)
        )

    ideal = dcg(sorted(values, reverse=True))
    return dcg(values) / ideal if ideal else 0.0


def stable_rank_key(item: tuple[str, float], documents: dict[str, Any]) -> tuple:
    document_id, score = item
    document = documents[document_id]
    return (-score, document.document_type, document_id)
