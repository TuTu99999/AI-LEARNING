"""Persistent SQLite job repository with retry-safe state transitions."""

from __future__ import annotations

import json
import sqlite3
import threading
import uuid
from contextlib import contextmanager
from dataclasses import dataclass
from datetime import datetime, timezone
from datetime import timedelta
from pathlib import Path
from typing import Callable


TERMINAL_STATUSES = {"COMPLETED", "REJECTED", "FAILED", "CANCELLED"}
TRANSITIONS = {
    "PENDING": {"PREPROCESSING", "CANCELLED", "FAILED"},
    "PREPROCESSING": {"ANALYZING", "CANCELLED", "FAILED"},
    "ANALYZING": {"RETRIEVING", "CANCELLED", "FAILED"},
    "RETRIEVING": {"SCORING", "CANCELLED", "FAILED"},
    "SCORING": {"REVIEWING", "COMPLETED", "REJECTED", "CANCELLED", "FAILED"},
    "REVIEWING": {"COMPLETED", "REJECTED", "CANCELLED", "FAILED"},
}


class InvalidJobTransition(ValueError):
    pass


@dataclass(frozen=True)
class EvaluationJob:
    job_id: str
    request_id: str
    idempotency_key: str
    skill: str
    status: str
    attempt_count: int
    progress: int
    input_payload: dict | None
    result: dict | None
    error_code: str | None
    error_message: str | None
    created_at: str
    updated_at: str

    def public_dict(self) -> dict:
        return {
            "jobId": self.job_id,
            "requestId": self.request_id,
            "idempotencyKey": self.idempotency_key,
            "skill": self.skill,
            "status": self.status,
            "attemptCount": self.attempt_count,
            "progress": self.progress,
            "result": self.result,
            "errorCode": self.error_code,
            "errorMessage": self.error_message,
            "createdAt": self.created_at,
            "updatedAt": self.updated_at,
        }


class SqliteJobStore:
    def __init__(self, path: Path) -> None:
        self.path = path
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.RLock()
        self._initialize()

    def create_or_get(
        self,
        *,
        request_id: str,
        idempotency_key: str,
        skill: str,
        payload: dict,
    ) -> tuple[EvaluationJob, bool]:
        now = _now()
        created_job_id: str | None = None
        with self._lock, self._connect() as connection:
            existing = connection.execute(
                "SELECT * FROM evaluation_jobs WHERE idempotency_key = ?",
                (idempotency_key,),
            ).fetchone()
            if existing:
                return self._row(existing), False
            job_id = uuid.uuid4().hex
            connection.execute(
                """INSERT INTO evaluation_jobs (
                    job_id, request_id, idempotency_key, skill, status,
                    attempt_count, progress, input_json, created_at, updated_at
                ) VALUES (?, ?, ?, ?, 'PENDING', 0, 0, ?, ?, ?)""",
                (
                    job_id,
                    request_id,
                    idempotency_key,
                    skill,
                    json.dumps(payload, ensure_ascii=False),
                    now,
                    now,
                ),
            )
            created_job_id = job_id
        return self.get(created_job_id), True

    def get(self, job_id: str) -> EvaluationJob:
        with self._connect() as connection:
            row = connection.execute(
                "SELECT * FROM evaluation_jobs WHERE job_id = ?", (job_id,)
            ).fetchone()
        if row is None:
            raise KeyError(job_id)
        return self._row(row)

    def transition(
        self,
        job_id: str,
        status: str,
        *,
        progress: int,
        result: dict | None = None,
        error_code: str | None = None,
        error_message: str | None = None,
        purge_input: bool = False,
        increment_attempt: bool = False,
    ) -> EvaluationJob:
        with self._lock, self._connect() as connection:
            row = connection.execute(
                "SELECT * FROM evaluation_jobs WHERE job_id = ?", (job_id,)
            ).fetchone()
            if row is None:
                raise KeyError(job_id)
            current = str(row["status"])
            if status != current and status not in TRANSITIONS.get(current, set()):
                raise InvalidJobTransition(f"{current} -> {status} is not allowed")
            connection.execute(
                """UPDATE evaluation_jobs SET status = ?, progress = ?,
                    result_json = ?, error_code = ?, error_message = ?,
                    input_json = CASE WHEN ? THEN NULL ELSE input_json END,
                    attempt_count = attempt_count + ?, updated_at = ?
                    WHERE job_id = ?""",
                (
                    status,
                    max(0, min(100, progress)),
                    json.dumps(result, ensure_ascii=False) if result is not None else row["result_json"],
                    error_code,
                    error_message,
                    1 if purge_input else 0,
                    1 if increment_attempt else 0,
                    _now(),
                    job_id,
                ),
            )
        return self.get(job_id)

    def cancel(self, job_id: str) -> EvaluationJob:
        job = self.get(job_id)
        if job.status in TERMINAL_STATUSES:
            return job
        return self.transition(job_id, "CANCELLED", progress=job.progress, purge_input=True)

    def update_terminal_result(
        self, job_id: str, result: dict | Callable[[dict], dict], *, purge_input: bool = True
    ) -> EvaluationJob:
        """Replace a completed provisional result with its background final result."""
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            row = connection.execute(
                "SELECT * FROM evaluation_jobs WHERE job_id = ?", (job_id,)
            ).fetchone()
            if row is None:
                raise KeyError(job_id)
            if row["status"] not in {"COMPLETED", "REJECTED"}:
                raise InvalidJobTransition("Only terminal score results can be updated")
            if callable(result):
                current = json.loads(row["result_json"] or "{}")
                result = result(current)
                if result == current and not purge_input:
                    return self._row(row)
            status = "REJECTED" if result.get("status") == "REJECTED" else "COMPLETED"
            connection.execute(
                """UPDATE evaluation_jobs SET status = ?, result_json = ?,
                    input_json = CASE WHEN ? THEN NULL ELSE input_json END,
                    updated_at = ? WHERE job_id = ?""",
                (
                    status,
                    json.dumps(result, ensure_ascii=False),
                    1 if purge_input else 0,
                    _now(),
                    job_id,
                ),
            )
        return self.get(job_id)

    def get_cached(self, cache_key: str, ttl_hours: int) -> dict | None:
        cutoff = (datetime.now(timezone.utc) - timedelta(hours=ttl_hours)).isoformat()
        with self._connect() as connection:
            row = connection.execute(
                "SELECT result_json FROM evaluation_cache WHERE cache_key = ? AND created_at >= ?",
                (cache_key, cutoff),
            ).fetchone()
        return json.loads(row["result_json"]) if row else None

    def put_cached(self, cache_key: str, result: dict) -> None:
        with self._lock, self._connect() as connection:
            connection.execute(
                """INSERT INTO evaluation_cache(cache_key, result_json, created_at)
                   VALUES (?, ?, ?)
                   ON CONFLICT(cache_key) DO UPDATE SET
                   result_json = excluded.result_json, created_at = excluded.created_at""",
                (cache_key, json.dumps(result, ensure_ascii=False), _now()),
            )

    def purge_expired_inputs(self, retention_hours: int) -> int:
        cutoff = (
            datetime.now(timezone.utc) - timedelta(hours=retention_hours)
        ).isoformat()
        with self._lock, self._connect() as connection:
            cursor = connection.execute(
                """UPDATE evaluation_jobs SET input_json = NULL
                   WHERE input_json IS NOT NULL AND updated_at < ?""",
                (cutoff,),
            )
            return cursor.rowcount

    def _initialize(self) -> None:
        with self._connect() as connection:
            connection.execute(
                """CREATE TABLE IF NOT EXISTS evaluation_jobs (
                    job_id TEXT PRIMARY KEY,
                    request_id TEXT NOT NULL,
                    idempotency_key TEXT NOT NULL UNIQUE,
                    skill TEXT NOT NULL,
                    status TEXT NOT NULL,
                    attempt_count INTEGER NOT NULL,
                    progress INTEGER NOT NULL,
                    input_json TEXT,
                    result_json TEXT,
                    error_code TEXT,
                    error_message TEXT,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )"""
            )
            connection.execute(
                """CREATE TABLE IF NOT EXISTS evaluation_cache (
                    cache_key TEXT PRIMARY KEY,
                    result_json TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )"""
            )

    @contextmanager
    def _connect(self):
        connection = sqlite3.connect(self.path, timeout=10)
        connection.row_factory = sqlite3.Row
        try:
            yield connection
            connection.commit()
        except Exception:
            connection.rollback()
            raise
        finally:
            connection.close()

    @staticmethod
    def _row(row: sqlite3.Row) -> EvaluationJob:
        return EvaluationJob(
            job_id=row["job_id"],
            request_id=row["request_id"],
            idempotency_key=row["idempotency_key"],
            skill=row["skill"],
            status=row["status"],
            attempt_count=int(row["attempt_count"]),
            progress=int(row["progress"]),
            input_payload=json.loads(row["input_json"]) if row["input_json"] else None,
            result=json.loads(row["result_json"]) if row["result_json"] else None,
            error_code=row["error_code"],
            error_message=row["error_message"],
            created_at=row["created_at"],
            updated_at=row["updated_at"],
        )


def _now() -> str:
    return datetime.now(timezone.utc).isoformat()
