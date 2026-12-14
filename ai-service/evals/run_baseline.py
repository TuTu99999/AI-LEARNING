#!/usr/bin/env python3
"""Run the Phase 0 Writing/Speaking baseline with one command."""

from __future__ import annotations

import argparse
import json
import sys
from datetime import date
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from evals.baseline_runner import BaselineRunner, load_cases, sha256_bytes  # noqa: E402
from ielts_ai.config import Settings  # noqa: E402


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Run the current IELTS AI baseline and write a JSON report."
    )
    parser.add_argument(
        "--dataset",
        type=Path,
        default=PROJECT_ROOT / "evals" / "datasets" / "baseline_cases.jsonl",
    )
    parser.add_argument(
        "--report-dir",
        type=Path,
        default=PROJECT_ROOT / "evals" / "reports",
    )
    parser.add_argument("--repeats", type=int, default=5)
    parser.add_argument(
        "--phase",
        type=int,
        choices=(0, 1),
        default=0,
        help="Use 1 to create the structured-output reliability report.",
    )
    parser.add_argument(
        "--report-name",
        default=f"baseline-{date.today().isoformat()}.json",
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    dataset_path = args.dataset.resolve()
    dataset_bytes = dataset_path.read_bytes()
    cases = load_cases(dataset_path)
    runner = BaselineRunner(Settings(), cases)
    try:
        report_dataset_path = dataset_path.relative_to(PROJECT_ROOT)
    except ValueError:
        report_dataset_path = dataset_path
    report = runner.run(
        repeats=args.repeats,
        dataset_path=report_dataset_path,
        dataset_hash=sha256_bytes(dataset_bytes),
        phase=args.phase,
    )

    args.report_dir.mkdir(parents=True, exist_ok=True)
    report_path = args.report_dir / args.report_name
    report_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    summary = report["summary"]
    print(f"Report: {report_path.resolve()}")
    print(
        "Result: "
        f"{report['run_status']} | "
        f"pass={summary['passed']}/{summary['total_executions']} | "
        f"json_failure_rate={summary['json_failure_rate']:.2%} | "
        f"p95={summary['latency']['p95_ms']} ms"
    )
    return 0 if report["run_status"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
