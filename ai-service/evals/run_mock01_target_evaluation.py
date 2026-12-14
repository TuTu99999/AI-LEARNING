#!/usr/bin/env python3
"""Evaluate a band-targeted Writing mock dataset through the live API."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean

import requests

PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.curation.agreement import quadratic_weighted_kappa
from ielts_ai.prompts import PROMPT_VERSION
from ielts_ai.writing.calibration import CALIBRATION_VERSION


DEFAULT_DATASET = PROJECT_ROOT / "data" / "test_cases" / "writing_mock_01_samples.md"
DEFAULT_REPORT = PROJECT_ROOT / "evals" / "reports" / "mock01-writing-targets.json"
TASK_HEADING = re.compile(r"^## Task ([12]) prompt$", re.MULTILINE)
BAND_HEADING = re.compile(r"^### Target band (\d+(?:\.\d+)?)$", re.MULTILINE)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset", type=Path, default=DEFAULT_DATASET)
    parser.add_argument("--output", type=Path, default=DEFAULT_REPORT)
    parser.add_argument("--base-url", default="http://localhost:5000")
    parser.add_argument("--min-band", type=float, default=5.0)
    parser.add_argument("--max-band", type=float, default=7.5)
    parser.add_argument("--workers", type=int, default=2)
    parser.add_argument("--task", choices=("task1", "task2"))
    parser.add_argument(
        "--wait-for-final",
        action="store_true",
        help="Use the production job API and wait for any background Reviewer.",
    )
    parser.add_argument("--poll-timeout-seconds", type=float, default=240.0)
    args = parser.parse_args()
    dataset_path = args.dataset.resolve()

    cases = [
        case
        for case in parse_cases(dataset_path)
        if args.min_band <= case["expected_band"] <= args.max_band
        and (args.task is None or case["task"] == args.task)
    ]
    if not cases:
        parser.error("No samples matched the requested band range")

    started = time.perf_counter()
    rows: list[dict] = []
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as executor:
        futures = {
            executor.submit(
                evaluate_case,
                args.base_url,
                case,
                wait_for_final=args.wait_for_final,
                poll_timeout_seconds=args.poll_timeout_seconds,
            ): case["case_id"]
            for case in cases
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
            print(
                f"[{completed}/{len(cases)}] {case_id}: "
                f"{row.get('predicted_band', row['status'])}",
                flush=True,
            )

    rows.sort(key=lambda row: (row.get("task", ""), row.get("expected_band", 0)))
    successful = [row for row in rows if row["status"] == "COMPLETED"]
    metrics = summarize(successful, len(rows), time.perf_counter() - started)
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "dataset": dataset_display_path(dataset_path),
        "band_range": [args.min_band, args.max_band],
        "acceptance_tolerance": 0.5,
        "evaluation_mode": "async-final" if args.wait_for_final else "fast-score",
        "prompt_version": PROMPT_VERSION,
        "calibration_version": CALIBRATION_VERSION,
        "metrics": metrics,
        "cases": rows,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(metrics, ensure_ascii=False, indent=2))
    return 0 if metrics["failed_count"] == 0 else 1


def dataset_display_path(path: Path) -> str:
    """Return a stable project-relative path when the dataset is inside the repo."""
    try:
        return str(path.relative_to(PROJECT_ROOT))
    except ValueError:
        return str(path)


def parse_cases(path: Path) -> list[dict]:
    text = path.read_text(encoding="utf-8-sig")
    mock_match = re.search(r"writing_mock_(\d+)_samples", path.stem, re.IGNORECASE)
    mock_id = f"mock{mock_match.group(1)}" if mock_match else path.stem
    task_matches = list(TASK_HEADING.finditer(text))
    cases: list[dict] = []
    for task_index, task_match in enumerate(task_matches):
        task = f"task{task_match.group(1)}"
        task_end = (
            task_matches[task_index + 1].start()
            if task_index + 1 < len(task_matches)
            else len(text)
        )
        task_block = text[task_match.end() : task_end]
        band_matches = list(BAND_HEADING.finditer(task_block))
        prompt = task_block[: band_matches[0].start()].strip()
        for band_index, band_match in enumerate(band_matches):
            response_end = (
                band_matches[band_index + 1].start()
                if band_index + 1 < len(band_matches)
                else len(task_block)
            )
            expected = float(band_match.group(1))
            response = task_block[band_match.end() : response_end].strip()
            cases.append(
                {
                    "case_id": f"{mock_id}-{task}-band-{expected:.1f}",
                    "task": task,
                    "question": prompt,
                    "response": response,
                    "expected_band": expected,
                }
            )
    return cases


def evaluate_case(
    base_url: str,
    case: dict,
    *,
    wait_for_final: bool = False,
    poll_timeout_seconds: float = 240.0,
) -> dict:
    started = time.perf_counter()
    submission = {
        "task": case["task"],
        "question": case["question"],
        "text": case["response"],
        "word_count": len(case["response"].split()),
    }
    if wait_for_final:
        payload = evaluate_final_job(
            base_url,
            case,
            submission,
            timeout_seconds=poll_timeout_seconds,
        )
    else:
        response = requests.post(
            f"{base_url.rstrip('/')}/api/writing/evaluate",
            json=submission,
            timeout=180,
        )
        response.raise_for_status()
        payload = response.json()
    predicted = float(payload["overall_band"])
    signed_error = predicted - case["expected_band"]
    return {
        "case_id": case["case_id"],
        "task": case["task"],
        "status": payload.get("status", "COMPLETED"),
        "expected_band": case["expected_band"],
        "predicted_band": predicted,
        "signed_error": signed_error,
        "absolute_error": abs(signed_error),
        "within_tolerance": abs(signed_error) <= 0.5,
        "criteria": payload.get("criteria_scores", {}),
        "confidence": payload.get("confidence"),
        "score_status": payload.get("score_status"),
        "review": payload.get("review", {}),
        "retrieval_document_ids": payload.get("retrieval_document_ids", []),
        "timings_ms": payload.get("timings_ms", {}),
        "latency_seconds": round(time.perf_counter() - started, 3),
    }


def evaluate_final_job(
    base_url: str,
    case: dict,
    submission: dict,
    *,
    timeout_seconds: float,
) -> dict:
    """Submit through the production orchestrator and wait for a final score."""
    versioned_input = json.dumps(
        {
            "case": case["case_id"],
            "submission": submission,
            "prompt": PROMPT_VERSION,
            "calibration": CALIBRATION_VERSION,
        },
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
    )
    digest = hashlib.sha256(versioned_input.encode("utf-8")).hexdigest()[:24]
    idempotency_key = f"writing-eval:{case['case_id']}:{digest}"
    response = requests.post(
        f"{base_url.rstrip('/')}/api/evaluations/writing",
        json={
            **submission,
            "requestId": idempotency_key,
            "idempotencyKey": idempotency_key,
        },
        timeout=30,
    )
    response.raise_for_status()
    job = response.json()
    deadline = time.monotonic() + timeout_seconds
    while time.monotonic() < deadline:
        status = job.get("status")
        result = job.get("result") or {}
        if status in {"FAILED", "REJECTED", "CANCELLED"}:
            raise RuntimeError(
                f"Evaluation job {status}: "
                f"{job.get('errorCode') or result.get('rejection_reason') or 'unknown'}"
            )
        if status == "COMPLETED" and result.get("score_status") == "FINAL":
            return result
        time.sleep(0.5)
        poll = requests.get(
            f"{base_url.rstrip('/')}/api/evaluations/{job['jobId']}",
            timeout=30,
        )
        poll.raise_for_status()
        job = poll.json()
    raise TimeoutError(
        f"Evaluation job did not reach FINAL within {timeout_seconds:.0f}s"
    )


def summarize(rows: list[dict], total: int, wall_time_seconds: float) -> dict:
    absolute_errors = [row["absolute_error"] for row in rows]
    signed_errors = [row["signed_error"] for row in rows]
    by_task = {}
    for task in ("task1", "task2"):
        selected = [row for row in rows if row["task"] == task]
        by_task[task] = {
            "count": len(selected),
            "mae": round(mean(row["absolute_error"] for row in selected), 4)
            if selected
            else None,
            "mean_signed_error": round(mean(row["signed_error"] for row in selected), 4)
            if selected
            else None,
            "within_half_band_rate": round(
                sum(row["within_tolerance"] for row in selected) / len(selected), 4
            )
            if selected
            else None,
        }
    return {
        "case_count": total,
        "completed_count": len(rows),
        "failed_count": total - len(rows),
        "mae": round(mean(absolute_errors), 4) if rows else None,
        "mean_signed_error": round(mean(signed_errors), 4) if rows else None,
        "max_absolute_error": max(absolute_errors, default=None),
        "within_half_band_rate": round(
            sum(row["within_tolerance"] for row in rows) / len(rows), 4
        )
        if rows
        else None,
        "qwk": quadratic_weighted_kappa(
            [(row["expected_band"], row["predicted_band"]) for row in rows]
        )
        if rows
        else None,
        "by_task": by_task,
        "mean_latency_seconds": round(mean(row["latency_seconds"] for row in rows), 3)
        if rows
        else None,
        "wall_time_seconds": round(wall_time_seconds, 3),
    }


if __name__ == "__main__":
    raise SystemExit(main())
