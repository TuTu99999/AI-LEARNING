#!/usr/bin/env python3
"""Validate two-rater labels and write the agreement report."""

from __future__ import annotations

import json
import sys
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.curation.agreement import build_agreement_report  # noqa: E402
from scripts.prepare_phase2_data import (  # noqa: E402
    DATA_ROOT,
    load_labelled_cases,
    write_json,
)


def main() -> int:
    paths = [
        DATA_ROOT / split / f"{skill}.jsonl"
        for split in ("golden", "development")
        for skill in ("writing", "speaking")
    ]
    cases = load_labelled_cases(paths)
    report = build_agreement_report(cases)
    write_json(DATA_ROOT / "reports" / "inter_rater_agreement.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if cases else 2


if __name__ == "__main__":
    raise SystemExit(main())
