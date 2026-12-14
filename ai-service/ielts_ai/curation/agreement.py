"""Inter-rater agreement metrics for human-gold and AI-silver sets."""

from __future__ import annotations

from collections import defaultdict
from statistics import mean
from typing import Iterable

from .models import LabelledCase


def quadratic_weighted_kappa(pairs: list[tuple[float, float]]) -> float | None:
    if not pairs:
        return None
    categories = [index / 2 for index in range(19)]
    positions = {value: index for index, value in enumerate(categories)}
    size = len(categories)
    observed = [[0 for _ in range(size)] for _ in range(size)]
    first_histogram = [0 for _ in range(size)]
    second_histogram = [0 for _ in range(size)]
    for first, second in pairs:
        left, right = positions[first], positions[second]
        observed[left][right] += 1
        first_histogram[left] += 1
        second_histogram[right] += 1
    denominator = float((size - 1) ** 2)
    observed_disagreement = 0.0
    expected_disagreement = 0.0
    total = len(pairs)
    for left in range(size):
        for right in range(size):
            weight = ((left - right) ** 2) / denominator
            observed_disagreement += weight * observed[left][right] / total
            expected_disagreement += (
                weight
                * first_histogram[left]
                * second_histogram[right]
                / (total * total)
            )
    if expected_disagreement == 0:
        return 1.0 if observed_disagreement == 0 else None
    return round(1.0 - observed_disagreement / expected_disagreement, 4)


def build_agreement_report(cases: Iterable[LabelledCase]) -> dict:
    values = list(cases)
    by_skill: dict[str, list[LabelledCase]] = defaultdict(list)
    for case in values:
        by_skill[case.skill].append(case)

    def summarize(group: list[LabelledCase]) -> dict:
        if not group:
            return {
                "case_count": 0,
                "mean_absolute_band_difference": None,
                "within_half_band_rate": None,
                "exact_agreement_rate": None,
                "quadratic_weighted_kappa": None,
                "adjudication_count": 0,
            }
        differences = [
            abs(case.labels[0].overall_band - case.labels[1].overall_band)
            for case in group
        ]
        band_pairs = [
            (case.labels[0].overall_band, case.labels[1].overall_band)
            for case in group
        ]
        return {
            "case_count": len(group),
            "mean_absolute_band_difference": round(mean(differences), 4),
            "within_half_band_rate": round(
                sum(value <= 0.5 for value in differences) / len(group), 4
            ),
            "exact_agreement_rate": round(
                sum(value == 0 for value in differences) / len(group), 4
            ),
            "quadratic_weighted_kappa": quadratic_weighted_kappa(band_pairs),
            "adjudication_count": sum(case.adjudication is not None for case in group),
        }

    return {
        "status": "READY" if values else "AWAITING_LABELS",
        "method": "two independent raters; adjudication required on overall-band disagreement",
        "label_tiers": {
            "human_gold": sum(case.label_tier == "human_gold" for case in values),
            "ai_silver": sum(case.label_tier == "ai_silver" for case in values),
        },
        "overall": summarize(values),
        "by_skill": {
            "writing": summarize(by_skill["writing"]),
            "speaking": summarize(by_skill["speaking"]),
        },
    }
