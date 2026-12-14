#!/usr/bin/env python3
"""Build a development-only ablation, threshold and fairness report."""

from __future__ import annotations

import hashlib
import json
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean


PROJECT_ROOT = Path(__file__).resolve().parents[1]


def main() -> int:
    retrieval = _read("evals/reports/phase3-retrieval.json")
    writing = _read("evals/reports/phase4-writing.json")
    audio = _read("evals/reports/phase5-speaking-audio.json")
    lock_path = PROJECT_ROOT / "config" / "locked_evaluation_v1.json"
    locked = json.loads(lock_path.read_text(encoding="utf-8"))
    completed = [case for case in writing["cases"] if case["status"] == "COMPLETED"]

    threshold_rows = [_threshold_row(completed, value / 100) for value in range(65, 96, 5)]
    eligible = [
        row for row in threshold_rows if 0.10 <= row["trigger_rate"] <= 0.30
    ]
    selected = max(eligible, key=lambda row: row["large_error_capture_rate"], default=None)
    slices = {
        "task": _slice(completed, lambda case: case["task"]),
        "expected_band": _slice(completed, _band_bucket),
    }
    components = [
        {
            "configuration": "vector_only",
            "anchor_ndcg_at_5": retrieval["metrics"]["vector_anchor_ndcg_at_5"],
            "interpretation": "BM25, metadata fusion and band reranking disabled",
        },
        {
            "configuration": "hybrid_retrieval",
            "anchor_ndcg_at_5": retrieval["metrics"]["hybrid_anchor_ndcg_at_5"],
            "interpretation": "Improves nDCG and keeps wrong skill/task at zero",
        },
        {
            "configuration": "multi_agent",
            "overall_mae": writing["metrics"]["overall_mae"],
            "reviewer_rate": writing["metrics"]["reviewer_rate"],
            "interpretation": "Operational gates pass, scoring release targets do not",
        },
        {
            "configuration": "without_anchors",
            "anchor_ndcg_at_5": 0.0,
            "interpretation": "Cannot provide scored-anchor calibration context",
        },
        {
            "configuration": "without_reviewer",
            "measured_counterfactual": False,
            "observed_adjustments": writing["metrics"]["reviewer_adjustment_count"],
            "interpretation": "Retained as a safety control; human-gold counterfactual remains required",
        },
    ]
    gates = {
        "development_only_tuning": writing.get("label_tier") == "ai_silver",
        "configuration_locked_before_future_golden_run": lock_path.exists(),
        "locked_prompt_matches_cached_writing_run": (
            writing.get("prompt_version") == locked.get("prompt_bundle_version")
        ),
        "hybrid_component_benefit_proven": retrieval["metrics"]["hybrid_improvement"] > 0,
        "slice_report_present": bool(slices["task"] and slices["expected_band"]),
        "threshold_sweep_present": selected is not None,
        "writing_release_targets": writing["gates"]["writing_scoring_targets"],
        "speaking_human_gold_audio": audio["gates"]["human_gold_audio_available"],
        "reviewer_ablation_on_human_gold": False,
    }
    production_ready = all(gates.values())
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "development_inputs": {
            "phase3_sha256": _sha("evals/reports/phase3-retrieval.json"),
            "phase4_sha256": _sha("evals/reports/phase4-writing.json"),
            "phase5_sha256": _sha("evals/reports/phase5-speaking-audio.json"),
        },
        "locked_configuration": locked,
        "configuration_comparison": components,
        "review_threshold_sweep": threshold_rows,
        "recommended_confidence_threshold_from_ai_silver": selected,
        "fairness_slices": slices,
        "gates": gates,
        "release_decision": "PASS" if production_ready else "BLOCKED_PRODUCTION_CALIBRATION",
        "known_limitations": [
            "AI-silver development labels are not human IELTS truth",
            "The locked prompt must be rerun on human-gold data before production release",
            "Writing scoring targets remain below release gates",
            "Speaking audio-quality and accent slices require real consented audio",
            "Reviewer counterfactual cannot be claimed from final-only cached outputs",
        ],
    }
    output = PROJECT_ROOT / "evals" / "reports" / "phase7-calibration.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"release_decision": report["release_decision"], "selected_threshold": selected, "gates": gates}, indent=2))
    return 0


def _threshold_row(cases: list[dict], threshold: float) -> dict:
    triggered = [case for case in cases if float(case.get("confidence") or 0) < threshold]
    large_errors = [
        case for case in cases
        if abs(float(case["predicted_band"]) - float(case["expected_band"])) > 0.5
    ]
    captured = [case for case in large_errors if case in triggered]
    return {
        "threshold": threshold,
        "trigger_rate": round(len(triggered) / len(cases), 4) if cases else 0.0,
        "large_error_capture_rate": round(len(captured) / len(large_errors), 4) if large_errors else 1.0,
    }


def _slice(cases: list[dict], key_function) -> dict:
    groups: dict[str, list[float]] = {}
    for case in cases:
        difference = abs(float(case["predicted_band"]) - float(case["expected_band"]))
        groups.setdefault(str(key_function(case)), []).append(difference)
    return {
        key: {"count": len(values), "mae": round(mean(values), 4)}
        for key, values in sorted(groups.items())
    }


def _band_bucket(case: dict) -> str:
    band = float(case["expected_band"])
    if band <= 5.0:
        return "low_0_5"
    if band < 7.0:
        return "mid_5_5_6_5"
    return "high_7_9"


def _read(relative: str) -> dict:
    return json.loads((PROJECT_ROOT / relative).read_text(encoding="utf-8"))


def _sha(relative: str) -> str:
    return hashlib.sha256((PROJECT_ROOT / relative).read_bytes()).hexdigest()


if __name__ == "__main__":
    raise SystemExit(main())
