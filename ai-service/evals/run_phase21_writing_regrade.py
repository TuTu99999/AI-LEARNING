#!/usr/bin/env python3
"""Regrade the 41 high-disagreement golden cases with the locked Phase 4 pipeline."""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.curation.agreement import quadratic_weighted_kappa  # noqa: E402
from ielts_ai.curation.models import LabelledCase  # noqa: E402
from ielts_ai.prompts import PROMPT_VERSION  # noqa: E402
from ielts_ai.runtime import Runtime  # noqa: E402
from ielts_ai.writing.pipeline import WritingPipeline  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--dataset",
        type=Path,
        default=PROJECT_ROOT / "data" / "golden" / "writing.jsonl",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=PROJECT_ROOT / "evals" / "reports" / "phase2.1-writing-regrade.json",
    )
    parser.add_argument("--workers", type=int, default=6)
    parser.add_argument(
        "--resume",
        action="store_true",
        help="Keep completed rows from the existing output and rerun the rest.",
    )
    args = parser.parse_args()
    all_cases = [
        LabelledCase.model_validate_json(line)
        for line in args.dataset.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]
    selected_cases = [
        case
        for case in all_cases
        if abs(case.labels[0].overall_band - case.labels[1].overall_band) > 0.5
    ]
    previous_rows = []
    if args.resume and args.output.exists():
        previous_report = json.loads(args.output.read_text(encoding="utf-8-sig"))
        previous_rows = [
            row for row in previous_report.get("cases", []) if row.get("status") == "COMPLETED"
        ]
    completed_ids = {row["case_id"] for row in previous_rows}
    cases = [case for case in selected_cases if case.case_id not in completed_ids]
    runtime = Runtime(Settings())
    runtime.initialize()
    rows = list(previous_rows)
    started = time.perf_counter()
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as executor:
        futures = {
            executor.submit(_regrade, runtime, case): case.case_id for case in cases
        }
        for completed, future in enumerate(as_completed(futures), 1):
            case_id = futures[future]
            try:
                row = future.result()
            except Exception as exc:
                row = {
                    "case_id": case_id,
                    "status": "FAILED",
                    "error_type": type(exc).__name__,
                    "error": str(exc),
                }
            rows.append(row)
            print(f"[{completed}/{len(cases)}] {case_id}: {row['status']}", flush=True)
    rows.sort(key=lambda value: value["case_id"])
    completed_rows = [row for row in rows if row["status"] == "COMPLETED"]
    differences = [row["absolute_difference"] for row in completed_rows]
    unresolved = [row for row in completed_rows if row["absolute_difference"] > 0.5]
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "scope": "locked-config audit only; golden labels were not used for tuning",
        "source_dataset_sha256": hashlib.sha256(args.dataset.read_bytes()).hexdigest(),
        "selected_rule": "absolute rater-A/rater-B overall difference > 0.5 band",
        "selected_count": len(selected_cases),
        "completed_count": len(completed_rows),
        "failed_count": len(rows) - len(completed_rows),
        "model": runtime.settings.llm_model,
        "prompt_version": PROMPT_VERSION,
        "rubric_version": runtime.settings.rubric_version,
        "retrieval_index_version": runtime.writing_retriever.index_version,
        "metrics_against_ai_silver_adjudication": {
            "mae": round(mean(differences), 4) if differences else None,
            "within_half_band_rate": (
                round(sum(value <= 0.5 for value in differences) / len(differences), 4)
                if differences
                else None
            ),
            "qwk": quadratic_weighted_kappa(
                [
                    (row["adjudicated_band"], row["pipeline_band"])
                    for row in completed_rows
                ]
            ),
            "pipeline_reviewer_rate": (
                round(
                    sum(row["review_performed"] for row in completed_rows)
                    / len(completed_rows),
                    4,
                )
                if completed_rows
                else None
            ),
            "still_outside_half_band_count": len(unresolved),
        },
        "status": (
            "REGRADING_COMPLETE_WITH_GAPS"
            if len(completed_rows) == len(selected_cases)
            else "REGRADING_INCOMPLETE"
        ),
        "interpretation": (
            "Differences are against AI-silver adjudication, not human IELTS truth. "
            "Cases still outside 0.5 band remain Phase 7 calibration/human-gold gaps; "
            "the runtime Reviewer cannot see expected labels."
        ),
        "wall_time_seconds": round(time.perf_counter() - started, 3),
        "cases": rows,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": report["status"],
                **report["metrics_against_ai_silver_adjudication"],
            },
            indent=2,
        )
    )
    return 0 if len(completed_rows) == len(selected_cases) else 1


def _regrade(runtime: Runtime, case: LabelledCase) -> dict:
    started = time.perf_counter()
    result = WritingPipeline(runtime).evaluate(
        task=case.task_or_part,
        question=case.prompt,
        essay=case.response,
    )
    if result.status != "COMPLETED":
        return {
            "case_id": case.case_id,
            "task": case.task_or_part,
            "status": result.status,
            "rejection_reason": result.rejection_reason,
            "latency_seconds": round(time.perf_counter() - started, 3),
        }
    adjudicated_band = (
        case.adjudication.overall_band
        if case.adjudication is not None
        else case.labels[0].overall_band
    )
    return {
        "case_id": case.case_id,
        "task": case.task_or_part,
        "status": result.status,
        "rater_a_band": case.labels[0].overall_band,
        "rater_b_band": case.labels[1].overall_band,
        "adjudicated_band": adjudicated_band,
        "pipeline_band": result.task_band,
        "absolute_difference": abs(result.task_band - adjudicated_band),
        "review_performed": result.review.performed,
        "review_decision": result.review.decision,
        "review_reason_codes": result.review.reason_codes,
        "confidence": result.confidence,
        "latency_seconds": round(time.perf_counter() - started, 3),
    }


if __name__ == "__main__":
    raise SystemExit(main())
