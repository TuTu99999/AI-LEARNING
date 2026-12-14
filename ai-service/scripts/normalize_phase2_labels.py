#!/usr/bin/env python3
"""Normalize evaluation-set overall bands and recompute adjudication."""

from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.curation.models import LabelledCase  # noqa: E402
from ielts_ai.scoring import round_half  # noqa: E402


def normalized_overall(label: dict) -> float:
    scores = list(label["criterion_scores"].values())
    return round_half(sum(scores) / len(scores))


def normalize_case(value: dict) -> LabelledCase:
    for label in value["labels"]:
        label["overall_band"] = normalized_overall(label)
    first, second = value["labels"]
    if first["overall_band"] == second["overall_band"]:
        value["adjudication"] = None
    else:
        criteria = {
            criterion: round_half(
                (first["criterion_scores"][criterion]
                 + second["criterion_scores"][criterion]) / 2
            )
            for criterion in first["criterion_scores"]
        }
        value["adjudication"] = {
            "adjudicator_id": "owner-approved-midpoint-rule",
            "adjudicator_type": "rule",
            "model_version": "midpoint-half-band-v1",
            "criterion_scores": criteria,
            "overall_band": round_half(sum(criteria.values()) / len(criteria)),
            "rationale": (
                "Deterministic owner-approved reconciliation after criterion-average "
                f"normalization: examiner bands {first['overall_band']:.1f} and "
                f"{second['overall_band']:.1f}."
            ),
            "adjudicated_at": datetime.now(timezone.utc).isoformat(),
        }
    return LabelledCase.model_validate(value)


def main() -> int:
    total = 0
    adjudicated = 0
    for skill in ("writing", "speaking"):
        path = PROJECT_ROOT / "data" / "golden" / f"{skill}.jsonl"
        cases = [
            normalize_case(json.loads(line))
            for line in path.read_text(encoding="utf-8-sig").splitlines()
            if line.strip()
        ]
        with path.open("w", encoding="utf-8", newline="\n") as handle:
            for case in cases:
                handle.write(case.model_dump_json() + "\n")
        total += len(cases)
        adjudicated += sum(case.adjudication is not None for case in cases)
    print(f"Normalized {total} cases; adjudication required for {adjudicated}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
