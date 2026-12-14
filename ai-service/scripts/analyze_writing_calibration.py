#!/usr/bin/env python3
"""Analyze two-rater Writing disagreements without tuning on golden labels."""

from __future__ import annotations

import json
import sys
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean

PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.curation.agreement import quadratic_weighted_kappa  # noqa: E402
from ielts_ai.curation.models import LabelledCase  # noqa: E402


INPUT_PATH = PROJECT_ROOT / "data" / "golden" / "writing.jsonl"
OUTPUT_PATH = PROJECT_ROOT / "data" / "reports" / "phase2.1-writing-calibration.json"


def main() -> int:
    cases = [
        LabelledCase.model_validate_json(line)
        for line in INPUT_PATH.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]
    differences = [
        abs(case.labels[0].overall_band - case.labels[1].overall_band)
        for case in cases
    ]
    priority = [
        _case_summary(case)
        for case, difference in zip(cases, differences)
        if difference > 0.5
    ]
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "status": "ANALYZED_NOT_HUMAN_CALIBRATED",
        "scope": "AI-silver diagnostic; not human examiner accuracy",
        "case_count": len(cases),
        "agreement": {
            "exact": sum(value == 0 for value in differences),
            "difference_0_5": sum(value == 0.5 for value in differences),
            "difference_gt_0_5": sum(value > 0.5 for value in differences),
            "difference_gt_1_0": sum(value > 1.0 for value in differences),
            "mae": round(mean(differences), 4),
            "within_half_band_rate": round(
                sum(value <= 0.5 for value in differences) / len(differences), 4
            ),
            "qwk": quadratic_weighted_kappa(
                [
                    (case.labels[0].overall_band, case.labels[1].overall_band)
                    for case in cases
                ]
            ),
        },
        "by_task": _group_summary(cases, lambda case: case.task_or_part),
        "by_criterion": _criterion_summary(cases),
        "priority_case_count": len(priority),
        "priority_cases": priority,
        "policy": {
            "exact": "accept without adjudication",
            "difference_0_5": "deterministic reconciliation when evidence is complete",
            "difference_gt_0_5": "review or re-label; never silently average",
        },
        "phase4_internal_targets": {
            "mae_lte": 0.5,
            "within_half_band_gte": 0.85,
            "qwk_gte": 0.8,
            "reviewer_rate_between": [0.1, 0.3],
            "unresolved_difference_gt_1_0": 0,
        },
        "leakage_policy": (
            "Golden cases are diagnostic only. Prompt and threshold tuning must use "
            "data/development/writing.jsonl."
        ),
    }
    OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT_PATH.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(report["agreement"], ensure_ascii=False, indent=2))
    print(f"Priority cases: {len(priority)}; report={OUTPUT_PATH.relative_to(PROJECT_ROOT)}")
    return 0


def _group_summary(cases, key_function) -> dict:
    groups = defaultdict(list)
    for case in cases:
        groups[key_function(case)].append(case)
    result = {}
    for key, values in sorted(groups.items()):
        differences = [
            abs(case.labels[0].overall_band - case.labels[1].overall_band)
            for case in values
        ]
        result[key] = {
            "count": len(values),
            "mae": round(mean(differences), 4),
            "within_half_band_rate": round(
                sum(value <= 0.5 for value in differences) / len(values), 4
            ),
            "difference_gt_0_5": sum(value > 0.5 for value in differences),
        }
    return result


def _criterion_summary(cases) -> dict:
    values = defaultdict(list)
    for case in cases:
        left, right = case.labels
        for criterion in left.criterion_scores:
            values[criterion].append(
                abs(left.criterion_scores[criterion] - right.criterion_scores[criterion])
            )
    return {
        criterion: {
            "count": len(differences),
            "mae": round(mean(differences), 4),
            "difference_gt_0_5": sum(value > 0.5 for value in differences),
        }
        for criterion, differences in sorted(values.items())
    }


def _case_summary(case: LabelledCase) -> dict:
    left, right = case.labels
    return {
        "case_id": case.case_id,
        "task": case.task_or_part,
        "rater_a_band": left.overall_band,
        "rater_b_band": right.overall_band,
        "absolute_difference": abs(left.overall_band - right.overall_band),
        "criterion_differences": {
            criterion: abs(
                left.criterion_scores[criterion] - right.criterion_scores[criterion]
            )
            for criterion in left.criterion_scores
        },
        "adjudicated_band": (
            case.adjudication.overall_band if case.adjudication else left.overall_band
        ),
    }


if __name__ == "__main__":
    raise SystemExit(main())
