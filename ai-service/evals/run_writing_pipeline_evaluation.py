#!/usr/bin/env python3
"""Run the Phase 4 Writing pipeline on the held-out development split."""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import replace
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.curation.agreement import quadratic_weighted_kappa  # noqa: E402
from ielts_ai.runtime import Runtime  # noqa: E402
from ielts_ai.validation.evidence import evidence_validation_failures  # noqa: E402
from ielts_ai.writing.pipeline import WritingPipeline  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--dataset",
        type=Path,
        default=PROJECT_ROOT / "data" / "development" / "writing.jsonl",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=PROJECT_ROOT / "evals" / "reports" / "phase4-writing.json",
    )
    parser.add_argument("--workers", type=int, default=4)
    parser.add_argument("--limit", type=int)
    parser.add_argument(
        "--case-ids",
        nargs="*",
        help="Optional exact case IDs for a stratified model comparison.",
    )
    parser.add_argument(
        "--model",
        help="Override the configured model for this evaluation only.",
    )
    args = parser.parse_args()
    cases = _read_jsonl(args.dataset)
    if args.case_ids:
        selected_ids = set(args.case_ids)
        cases = [case for case in cases if case["case_id"] in selected_ids]
        missing = selected_ids - {case["case_id"] for case in cases}
        if missing:
            parser.error(f"Unknown case IDs: {sorted(missing)}")
    if args.limit:
        cases = cases[: args.limit]

    settings = Settings()
    if args.model:
        settings = replace(settings, llm_model=args.model)
    runtime = Runtime(settings)
    runtime.initialize()
    started = time.perf_counter()
    results = []
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as executor:
        futures = {
            executor.submit(_evaluate_case, runtime, case): case["case_id"]
            for case in cases
        }
        for completed, future in enumerate(as_completed(futures), 1):
            case_id = futures[future]
            try:
                row = future.result()
            except Exception as exc:  # report failures instead of hiding them
                row = {
                    "case_id": case_id,
                    "status": "FAILED",
                    "error_type": type(exc).__name__,
                    "error": str(exc),
                }
            results.append(row)
            print(f"[{completed}/{len(cases)}] {case_id}: {row['status']}", flush=True)

    results.sort(key=lambda value: value["case_id"])
    successful = [value for value in results if value["status"] == "COMPLETED"]
    differences = [
        abs(value["predicted_band"] - value["expected_band"])
        for value in successful
    ]
    reviewer_count = sum(value["review_performed"] for value in successful)
    reviewer_rate = reviewer_count / len(successful) if successful else 0.0
    evidence_total = sum(value["evidence_count"] for value in successful)
    evidence_valid = sum(value["valid_evidence_count"] for value in successful)
    criterion_differences = [
        difference
        for value in successful
        for difference in value["criterion_absolute_differences"].values()
    ]
    metrics = {
        "case_count": len(results),
        "completed_count": len(successful),
        "failed_count": len(results) - len(successful),
        "overall_mae": round(mean(differences), 4) if differences else None,
        "criterion_mae": (
            round(mean(criterion_differences), 4) if criterion_differences else None
        ),
        "within_half_band_rate": (
            round(sum(value <= 0.5 for value in differences) / len(differences), 4)
            if differences
            else None
        ),
        "within_one_band_rate": (
            round(sum(value <= 1.0 for value in differences) / len(differences), 4)
            if differences
            else None
        ),
        "qwk": quadratic_weighted_kappa(
            [
                (value["expected_band"], value["predicted_band"])
                for value in successful
            ]
        ),
        "reviewer_count": reviewer_count,
        "reviewer_rate": round(reviewer_rate, 4),
        "reviewer_adjustment_count": sum(
            value["review_decision"] == "ADJUST" for value in successful
        ),
        "evidence_quote_valid_rate": (
            round(evidence_valid / evidence_total, 4) if evidence_total else None
        ),
        "mean_latency_seconds": (
            round(mean(value["latency_seconds"] for value in successful), 3)
            if successful
            else None
        ),
        "wall_time_seconds": round(time.perf_counter() - started, 3),
    }
    scoring_pass = bool(
        successful
        and metrics["overall_mae"] <= 0.5
        and metrics["criterion_mae"] <= 0.6
        and metrics["within_half_band_rate"] >= 0.8
        and metrics["within_one_band_rate"] >= 0.95
        and metrics["qwk"] is not None
        and metrics["qwk"] >= 0.75
    )
    gates = {
        "all_cases_completed": len(successful) == len(results),
        "task1_and_task2_covered": {value["task"] for value in successful}
        == {"task1", "task2"},
        "evidence_quotes_100_percent_valid": metrics["evidence_quote_valid_rate"] == 1.0,
        "reviewer_rate_10_to_30_percent": 0.1 <= reviewer_rate <= 0.3,
        "writing_scoring_targets": scoring_pass,
        "gap_report_present_when_scoring_blocked": not scoring_pass,
    }
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "dataset": str(args.dataset.relative_to(PROJECT_ROOT)),
        "dataset_sha256": hashlib.sha256(args.dataset.read_bytes()).hexdigest(),
        "label_tier": "ai_silver",
        "model": runtime.settings.llm_model,
        "prompt_version": __import__("ielts_ai.prompts", fromlist=["PROMPT_VERSION"]).PROMPT_VERSION,
        "rubric_version": runtime.settings.rubric_version,
        "retrieval_index_version": runtime.writing_retriever.index_version,
        "metrics": metrics,
        "gates": gates,
        "release_decision": _release_decision(gates),
        "known_limitations": [
            "Development labels are AI-silver, not human examiner ground truth.",
            "Scoring gate failure is allowed only as an explicit Phase 4 gap report.",
            "Token/cost data is unavailable from the current OpenAI-compatible proxy response.",
        ],
        "cases": results,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"release_decision": report["release_decision"], **metrics}, indent=2))
    return 0 if report["release_decision"].startswith("PASS_DEMO") else 1


def _evaluate_case(runtime: Runtime, case: dict) -> dict:
    started = time.perf_counter()
    result = WritingPipeline(runtime).evaluate(
        task=case["task"],
        question=case["question"],
        essay=case["response"],
    )
    if result.status != "COMPLETED":
        return {
            "case_id": case["case_id"],
            "task": case["task"],
            "status": result.status,
            "rejection_reason": result.rejection_reason,
            "latency_seconds": round(time.perf_counter() - started, 3),
        }
    expected = case["expected"]
    criterion_differences = {
        name: abs(value.band - float(expected["criteria"][name]))
        for name, value in result.criteria.items()
    }
    evidence_failures = evidence_validation_failures(case["response"], result.evidence)
    return {
        "case_id": case["case_id"],
        "task": case["task"],
        "status": result.status,
        "expected_band": float(expected["task_band"]),
        "predicted_band": result.task_band,
        "criteria": {
            name: value.model_dump() for name, value in result.criteria.items()
        },
        "criterion_absolute_differences": criterion_differences,
        "confidence": result.confidence,
        "review_required": result.review.required,
        "review_performed": result.review.performed,
        "review_decision": result.review.decision,
        "review_reason_codes": result.review.reason_codes,
        "evidence_count": len(result.evidence),
        "valid_evidence_count": len(result.evidence) - len(evidence_failures),
        "evidence_failures": evidence_failures,
        "retrieval_document_ids": result.retrieval_document_ids,
        "agent_attempts": {
            "analyzer": result.analyzer_attempt_count,
            "examiner": result.examiner_attempt_count,
            "reviewer": result.reviewer_attempt_count,
        },
        "json_repaired": result.json_repaired,
        "timings_ms": result.timings_ms,
        "latency_seconds": round(time.perf_counter() - started, 3),
    }


def _read_jsonl(path: Path) -> list[dict]:
    return [
        json.loads(line)
        for line in path.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]


def _release_decision(gates: dict) -> str:
    operational_gates = (
        gates["all_cases_completed"],
        gates["task1_and_task2_covered"],
        gates["evidence_quotes_100_percent_valid"],
        gates["reviewer_rate_10_to_30_percent"],
    )
    if not all(operational_gates):
        return "BLOCKED"
    return (
        "PASS_DEMO"
        if gates["writing_scoring_targets"]
        else "PASS_DEMO_WITH_SCORING_GAP"
    )


if __name__ == "__main__":
    raise SystemExit(main())
