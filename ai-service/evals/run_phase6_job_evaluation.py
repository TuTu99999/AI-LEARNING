#!/usr/bin/env python3
"""Evaluate persistent async jobs and retry-safe transitions."""

from __future__ import annotations

import json
import sys
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from types import SimpleNamespace


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.jobs import SqliteJobStore  # noqa: E402
from ielts_ai.orchestrator import EvaluationOrchestrator  # noqa: E402


def main() -> int:
    with tempfile.TemporaryDirectory() as directory:
        database = Path(directory) / "jobs.sqlite3"
        settings = SimpleNamespace(
            job_store_path=database,
            job_workers=2,
            job_queue_capacity=20,
            job_timeout_seconds=5,
        )
        calls: list[int] = []

        def evaluate(skill, payload):
            calls.append(payload["sequence"])
            if payload.get("fail"):
                raise RuntimeError("simulated provider failure")
            time.sleep(0.01)
            return {"status": "COMPLETED", "skill": skill, "review": {}, "band": 6.5}

        orchestrator = EvaluationOrchestrator(SimpleNamespace(settings=settings), evaluator=evaluate)
        with ThreadPoolExecutor(max_workers=10) as executor:
            futures = [
                executor.submit(
                    orchestrator.submit,
                    skill="writing" if index % 2 == 0 else "speaking",
                    request_id=f"request-{index}",
                    idempotency_key=f"submission-{index}",
                    payload={"sequence": index, "fail": index == 9},
                )
                for index in range(10)
            ]
            submitted = [future.result()[0] for future in futures]
        duplicate, duplicate_created = orchestrator.submit(
            skill="writing",
            request_id="request-retry",
            idempotency_key="submission-0",
            payload={"sequence": 0},
        )
        final = [_wait(orchestrator, job["jobId"]) for job in submitted]
        orchestrator.executor.shutdown(wait=True)
        reopened = SqliteJobStore(database).get(submitted[0]["jobId"])

        gates = {
            "duplicate_jobs_from_retry_zero": (
                not duplicate_created
                and duplicate["jobId"] == submitted[0]["jobId"]
                and calls.count(0) == 1
            ),
            "both_skills_complete": {
                item["skill"] for item in final if item["status"] == "COMPLETED"
            } == {"writing", "speaking"},
            "failure_has_no_result": all(
                item["result"] is None for item in final if item["status"] == "FAILED"
            ),
            "process_recreation_persistence": reopened.status == "COMPLETED",
            "input_purged_after_completion": reopened.input_payload is None,
        }
        report = {
            "schema_version": "1.0",
            "generated_at": datetime.now(timezone.utc).isoformat(),
            "metrics": {
                "submitted": len(submitted),
                "completed": sum(item["status"] == "COMPLETED" for item in final),
                "failed": sum(item["status"] == "FAILED" for item in final),
                "evaluator_calls": len(calls),
                "duplicate_executions": calls.count(0) - 1,
            },
            "gates": gates,
            "release_decision": "PASS_DEMO" if all(gates.values()) else "BLOCKED",
            "known_limitations": [
                "Local MVP uses SQLite and ThreadPoolExecutor, not a distributed queue",
                "A running provider call cannot be force-killed; a late result is not published after timeout",
            ],
            "jobs": final,
        }
    output = PROJECT_ROOT / "evals" / "reports" / "phase6-async-jobs.json"
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"release_decision": report["release_decision"], **report["metrics"]}, indent=2))
    return 0 if report["release_decision"] == "PASS_DEMO" else 1


def _wait(orchestrator, job_id):
    for _ in range(500):
        job = orchestrator.store.get(job_id).public_dict()
        if job["status"] in {"COMPLETED", "REJECTED", "FAILED", "CANCELLED"}:
            return job
        time.sleep(0.01)
    raise RuntimeError("job timeout")


if __name__ == "__main__":
    raise SystemExit(main())
