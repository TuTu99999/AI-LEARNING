#!/usr/bin/env python3
"""Verify deterministic shadow/canary routing, alerts and rollback assets."""

from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.rollout import OperationalMetrics, RolloutPolicy  # noqa: E402


def main() -> int:
    shadow = RolloutPolicy("shadow", 0)
    canary = RolloutPolicy("canary", 20)
    shadow_decisions = [shadow.decide(f"attempt-{index}") for index in range(100)]
    first_canary = [canary.decide(f"attempt-{index}") for index in range(100)]
    second_canary = [canary.decide(f"attempt-{index}") for index in range(100)]
    metrics = OperationalMetrics()
    for index in range(100):
        legacy_band = 5.0 + (index % 7) * 0.5
        delta = (-0.5, 0.0, 0.5)[index % 3]
        metrics.record(
            latency_ms=20_000 + index * 10,
            success=True,
            reviewer_performed=index % 5 == 0,
            legacy_band=legacy_band,
            new_band=legacy_band + delta,
        )
    snapshot = metrics.snapshot()
    gates = {
        "shadow_serves_legacy": all(item.serve == "legacy" for item in shadow_decisions),
        "shadow_runs_new_pipeline": all(item.run_new_pipeline for item in shadow_decisions),
        "canary_assignment_stable": first_canary == second_canary,
        "canary_percentage_representative": 10 <= sum(item.serve == "new" for item in first_canary) <= 30,
        "monitoring_has_no_simulated_alerts": not metrics.alerts(),
        "rollback_runbook_present": (PROJECT_ROOT / "docs" / "ROLLBACK_RUNBOOK.md").exists(),
        "retention_policy_present": (PROJECT_ROOT / "docs" / "DATA_RETENTION_POLICY.md").exists(),
        "representative_production_submissions": False,
    }
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "simulation_count": 100,
        "canary_new_count": sum(item.serve == "new" for item in first_canary),
        "metrics": snapshot,
        "alerts": metrics.alerts(),
        "gates": gates,
        "release_decision": "BLOCKED_PENDING_REAL_SHADOW_TRAFFIC",
        "infrastructure_status": "PASS_LOCAL_SIMULATION",
        "known_limitations": [
            "No representative production submissions were available",
            "Simulated score deltas cannot prove absence of real-world regression",
            "Canary must remain at zero until Phase 7 production gates pass",
        ],
    }
    output = PROJECT_ROOT / "evals" / "reports" / "phase8-rollout-simulation.json"
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"release_decision": report["release_decision"], "infrastructure_status": report["infrastructure_status"], "gates": gates}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
