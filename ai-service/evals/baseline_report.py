"""Pure report aggregation for Phase 0 baseline runs."""

from __future__ import annotations

from collections import Counter
from statistics import mean
from typing import Any


def percentile(values: list[float], percentile_value: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * percentile_value
    lower = int(position)
    upper = min(lower + 1, len(ordered) - 1)
    fraction = position - lower
    return round(
        ordered[lower] + (ordered[upper] - ordered[lower]) * fraction,
        2,
    )


def latency_summary(records: list[dict[str, Any]]) -> dict[str, float | None]:
    values = [float(record["latency_ms"]) for record in records]
    if not values:
        return {"min_ms": None, "mean_ms": None, "p50_ms": None, "p95_ms": None, "max_ms": None}
    return {
        "min_ms": round(min(values), 2),
        "mean_ms": round(mean(values), 2),
        "p50_ms": percentile(values, 0.50),
        "p95_ms": percentile(values, 0.95),
        "max_ms": round(max(values), 2),
    }


def score_distribution(records: list[dict[str, Any]]) -> dict[str, dict[str, int]]:
    grouped: dict[str, Counter] = {}
    for record in records:
        band = record.get("overall_band")
        if band is None:
            continue
        skill = record["skill"]
        grouped.setdefault(skill, Counter())[f"{float(band):.1f}"] += 1
    return {
        skill: dict(sorted(counts.items(), key=lambda item: float(item[0])))
        for skill, counts in sorted(grouped.items())
    }


def repeatability_summary(records: list[dict[str, Any]]) -> dict[str, Any]:
    grouped: dict[str, list[float]] = {}
    for record in records:
        band = record.get("overall_band")
        if band is not None:
            grouped.setdefault(record["case_id"], []).append(float(band))

    cases = []
    for case_id, bands in sorted(grouped.items()):
        spread = round(max(bands) - min(bands), 2) if len(bands) > 1 else 0.0
        cases.append(
            {
                "case_id": case_id,
                "bands": bands,
                "spread": spread,
                "stable_within_half_band": spread <= 0.5,
            }
        )
    repeated = [case for case in cases if len(case["bands"]) > 1]
    stable = sum(case["stable_within_half_band"] for case in repeated)
    return {
        "case_count": len(cases),
        "repeated_case_count": len(repeated),
        "stable_within_half_band_count": stable,
        "stable_within_half_band_rate": (
            round(stable / len(repeated), 4) if repeated else None
        ),
        "cases": cases,
    }


def build_summary(records: list[dict[str, Any]]) -> dict[str, Any]:
    total = len(records)
    passed = sum(bool(record["passed"]) for record in records)
    json_failures = sum(not record["raw_json_valid"] for record in records)
    http_failures = sum(int(record["http_status"]) >= 400 for record in records)
    return {
        "total_executions": total,
        "passed": passed,
        "failed": total - passed,
        "pass_rate": round(passed / total, 4) if total else 0.0,
        "http_failure_count": http_failures,
        "json_failure_count": json_failures,
        "json_failure_rate": round(json_failures / total, 4) if total else 0.0,
        "latency": latency_summary(records),
        "score_distribution": score_distribution(records),
        "repeatability": repeatability_summary(records),
    }


def build_quality_assessment(summary: dict[str, Any]) -> dict[str, Any]:
    repeatability = summary["repeatability"]
    cases = repeatability["cases"]
    maximum_spread = max((case["spread"] for case in cases), default=None)
    stable_rate = repeatability["stable_within_half_band_rate"]
    consistency_passed = (
        stable_rate is not None
        and stable_rate >= 0.95
        and maximum_spread is not None
        and maximum_spread <= 1.0
    )
    return {
        "scope": "baseline_diagnostics_only",
        "execution_reliability": {
            "status": "PASS" if summary["failed"] == 0 else "FAIL",
            "passed": summary["passed"],
            "failed": summary["failed"],
        },
        "first_attempt_json_target": {
            "target": ">= 0.99",
            "observed": round(1.0 - summary["json_failure_rate"], 4),
            "status": "PASS" if summary["json_failure_rate"] <= 0.01 else "FAIL",
        },
        "repeatability_target": {
            "target_stable_rate": ">= 0.95",
            "target_maximum_spread": "<= 1.0",
            "observed_stable_rate": stable_rate,
            "observed_maximum_spread": maximum_spread,
            "status": "PASS" if consistency_passed else "FAIL",
        },
        "release_decision": "BLOCKED",
        "release_blockers": [
            "Dataset is an unlabeled seed, not a human-labeled golden set.",
            "Scoring accuracy cannot be calculated in Phase 0.",
            "Speaking audio/pronunciation quality is not evaluated by transcript-only cases.",
        ],
    }
