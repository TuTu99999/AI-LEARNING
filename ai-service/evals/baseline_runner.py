"""In-process batch runner that captures the current grading baseline."""

from __future__ import annotations

import hashlib
import json
import platform
import sys
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from ielts_ai.app import create_app
from ielts_ai.config import Settings
from ielts_ai.llm import LlmClient, parse_json_response
from ielts_ai.prompts import PROMPT_VERSION
from ielts_ai.runtime import Runtime

from .baseline_report import build_quality_assessment, build_summary


BASELINE_REPORT_SCHEMA = "phase0-baseline-v1"
BASELINE_ARCHITECTURE_VERSION = "vector-rag-single-examiner-v1"
PHASE1_REPORT_SCHEMA = "phase1-reliability-v1"
PHASE1_ARCHITECTURE_VERSION = "vector-rag-structured-single-examiner-v2"
EXPECTED_CRITERIA = {
    "writing": {
        "task_achievement",
        "coherence_cohesion",
        "lexical_resource",
        "grammatical_range_accuracy",
    },
    "speaking": {
        "fluency_coherence",
        "lexical_resource",
        "grammatical_range_accuracy",
        "pronunciation",
    },
}


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


def sha256_bytes(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest()


@dataclass(frozen=True)
class BaselineCase:
    case_id: str
    skill: str
    request: dict[str, Any]
    label_status: str
    tags: list[str]
    expected_http_status: int = 200

    @property
    def endpoint(self) -> str:
        return f"/api/{self.skill}/evaluate"

    @classmethod
    def from_dict(cls, value: dict[str, Any], line_number: int) -> "BaselineCase":
        required = {"case_id", "skill", "request", "label_status"}
        missing = required - value.keys()
        if missing:
            raise ValueError(
                f"Baseline dataset line {line_number} missing: {sorted(missing)}"
            )
        skill = str(value["skill"]).lower()
        if skill not in EXPECTED_CRITERIA:
            raise ValueError(f"Unsupported skill at line {line_number}: {skill}")
        if value["label_status"] != "unlabeled_seed":
            raise ValueError(
                f"Phase 0 cases must be unlabeled_seed, line {line_number}"
            )
        if not isinstance(value["request"], dict):
            raise ValueError(f"request must be an object at line {line_number}")
        return cls(
            case_id=str(value["case_id"]),
            skill=skill,
            request=value["request"],
            label_status=value["label_status"],
            tags=list(value.get("tags", [])),
            expected_http_status=int(value.get("expected_http_status", 200)),
        )


class RecordingLlmClient(LlmClient):
    """Capture provider output without changing the production LLM client."""

    def __init__(self, settings: Settings) -> None:
        super().__init__(settings)
        self.last_raw_output: str | None = None
        self.last_error: str | None = None

    def reset(self) -> None:
        self.last_raw_output = None
        self.last_error = None

    def complete(
        self,
        system_prompt: str,
        user_prompt: str,
        temperature: float = 0.1,
    ) -> str:
        try:
            output = super().complete(system_prompt, user_prompt, temperature)
            self.last_raw_output = output
            return output
        except Exception as exc:
            self.last_error = f"{exc.__class__.__name__}: {exc}"
            raise


def load_cases(path: Path) -> list[BaselineCase]:
    cases = []
    seen_ids = set()
    with path.open("r", encoding="utf-8-sig") as handle:
        for line_number, line in enumerate(handle, 1):
            if not line.strip():
                continue
            try:
                value = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(
                    f"Invalid JSONL at line {line_number}: {exc.msg}"
                ) from exc
            case = BaselineCase.from_dict(value, line_number)
            if case.case_id in seen_ids:
                raise ValueError(f"Duplicate baseline case_id: {case.case_id}")
            seen_ids.add(case.case_id)
            cases.append(case)
    if not cases:
        raise ValueError("Baseline dataset is empty")
    return cases


class BaselineRunner:
    def __init__(self, settings: Settings, cases: list[BaselineCase]) -> None:
        self.settings = settings
        self.cases = cases
        self.runtime = Runtime(settings)
        self.runtime.initialize()
        self.recorder = RecordingLlmClient(settings)
        self.runtime.llm = self.recorder
        self.app = create_app(
            settings=settings,
            runtime=self.runtime,
            initialize=False,
        )
        self.app.testing = True

    def version_snapshot(self) -> dict[str, Any]:
        return {
            "architecture": BASELINE_ARCHITECTURE_VERSION,
            "model": self.settings.llm_model,
            "model_base_url": self.settings.llm_base_url,
            "prompt": PROMPT_VERSION,
            "embedding_backend": self.settings.embedding_backend,
            "embedding_model": self.settings.embedding_model,
            "speaking_index": self.runtime.speaking_store.corpus_version,
            "writing_index": self.runtime.writing_store.corpus_version,
            "speaking_question_index": self.runtime.question_store.corpus_version,
        }

    def run(
        self,
        repeats: int,
        dataset_path: Path,
        dataset_hash: str,
        phase: int = 0,
    ) -> dict[str, Any]:
        if repeats < 1:
            raise ValueError("repeats must be at least 1")
        started_at = utc_now()
        locked_versions = self.version_snapshot()
        if phase == 1:
            locked_versions["architecture"] = PHASE1_ARCHITECTURE_VERSION
        records = []
        with self.app.test_client() as client:
            for case in self.cases:
                for repeat in range(1, repeats + 1):
                    print(
                        f"Running {case.case_id} "
                        f"({case.skill}) repeat {repeat}/{repeats}"
                    )
                    records.append(self._execute(client, case, repeat))

        final_versions = self.version_snapshot()
        if phase == 1:
            final_versions["architecture"] = PHASE1_ARCHITECTURE_VERSION
        configuration_drift = final_versions != locked_versions
        summary = build_summary(records)
        quality_assessment = build_quality_assessment(summary)
        if phase == 1:
            first_attempt_successes = sum(
                record.get("llm_attempt_count") == 1 for record in records
            )
            quality_assessment.pop("first_attempt_json_target", None)
            quality_assessment["structured_json_after_retry_target"] = {
                "target": ">= 0.999",
                "observed": round(1.0 - summary["json_failure_rate"], 4),
                "status": (
                    "PASS" if summary["json_failure_rate"] <= 0.001 else "FAIL"
                ),
            }
            quality_assessment["first_attempt_observation"] = {
                "success_count": first_attempt_successes,
                "total": len(records),
                "rate": round(first_attempt_successes / len(records), 4),
            }
        if configuration_drift:
            summary["configuration_drift"] = True
            summary["run_failure_reason"] = "configuration_drift"
        report = {
            "schema_version": (
                PHASE1_REPORT_SCHEMA if phase == 1 else BASELINE_REPORT_SCHEMA
            ),
            "phase": phase,
            "label_status": "unlabeled_seed_not_golden",
            "started_at": started_at,
            "finished_at": utc_now(),
            "run_status": (
                "PASS"
                if summary["failed"] == 0 and not configuration_drift
                else "FAIL"
            ),
            "configuration_drift": configuration_drift,
            "versions": locked_versions,
            "version_lock_hash": sha256_bytes(
                json.dumps(locked_versions, sort_keys=True).encode("utf-8")
            ),
            "dataset": {
                "path": dataset_path.as_posix(),
                "sha256": dataset_hash,
                "case_count": len(self.cases),
                "repeats": repeats,
                "execution_count": len(records),
            },
            "environment": {
                "python": sys.version.split()[0],
                "platform": platform.platform(),
            },
            "summary": summary,
            "quality_assessment": quality_assessment,
            "executions": records,
            "known_limitations": [
                "Seed cases are not human-labeled and must not be called golden.",
                (
                    "Speaking baseline grades supplied transcripts; "
                    "audio scoring is not measured here."
                ),
                "This phase records current behavior and does not prove IELTS scoring accuracy.",
                (
                    "The observed JSON success rate is a finite-sample check, "
                    "not statistical proof of a production SLO."
                ),
            ],
        }
        return report

    def _execute(self, client, case: BaselineCase, repeat: int) -> dict[str, Any]:
        self.recorder.reset()
        started = time.perf_counter()
        response = client.post(case.endpoint, json=case.request)
        latency_ms = round((time.perf_counter() - started) * 1000, 2)
        parsed_output = response.get_json(silent=True)
        raw_output = self.recorder.last_raw_output
        raw_json_valid = False
        raw_parse_error = None
        if raw_output is not None:
            try:
                parse_json_response(raw_output)
                raw_json_valid = True
            except Exception as exc:
                raw_parse_error = f"{exc.__class__.__name__}: {exc}"

        validation_errors = self._validate_response(case, response.status_code, parsed_output)
        if raw_output is None:
            validation_errors.append("LLM raw output was not captured")
        if raw_output is not None and not raw_json_valid:
            validation_errors.append("LLM raw output is not valid JSON")
        overall_band = (
            parsed_output.get("overall_band")
            if isinstance(parsed_output, dict)
            else None
        )
        return {
            "case_id": case.case_id,
            "skill": case.skill,
            "tags": case.tags,
            "repeat": repeat,
            "endpoint": case.endpoint,
            "request": case.request,
            "http_status": response.status_code,
            "passed": not validation_errors,
            "validation_errors": validation_errors,
            "latency_ms": latency_ms,
            "overall_band": overall_band,
            "raw_json_valid": raw_json_valid,
            "raw_parse_error": raw_parse_error,
            "llm_error": self.recorder.last_error,
            "raw_output": raw_output,
            "raw_output_sha256": (
                sha256_bytes(raw_output.encode("utf-8")) if raw_output else None
            ),
            "parsed_output": parsed_output,
            "llm_attempt_count": (
                parsed_output.get("llm_attempt_count")
                if isinstance(parsed_output, dict)
                else None
            ),
            "json_repaired": (
                parsed_output.get("json_repaired")
                if isinstance(parsed_output, dict)
                else None
            ),
        }

    @staticmethod
    def _validate_response(
        case: BaselineCase,
        status_code: int,
        payload: Any,
    ) -> list[str]:
        errors = []
        if status_code != case.expected_http_status:
            errors.append(
                f"Expected HTTP {case.expected_http_status}, received {status_code}"
            )
        if not isinstance(payload, dict):
            errors.append("Response body is not a JSON object")
            return errors
        if status_code >= 400:
            return errors
        if payload.get("overall_band") is None:
            errors.append("Missing overall_band")
        criteria = payload.get("criteria_scores")
        if not isinstance(criteria, dict):
            errors.append("Missing criteria_scores object")
        else:
            missing = EXPECTED_CRITERIA[case.skill] - criteria.keys()
            if missing:
                errors.append(f"Missing criteria: {sorted(missing)}")
        return errors
