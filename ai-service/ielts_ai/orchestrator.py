"""Deterministic, bounded and persistent evaluation-job orchestration."""

from __future__ import annotations

import threading
import time
import hashlib
import json
from concurrent.futures import ThreadPoolExecutor
from typing import Callable

from .grading import GradingService
from .jobs import SqliteJobStore, TERMINAL_STATUSES
from .prompts import PROMPT_VERSION
from .writing.calibration import CALIBRATION_VERSION
from .guardrails import POLICY_VERSION


Evaluator = Callable[[str, dict], dict]
Reviewer = Callable[[str, dict, dict], dict]
FeedbackGenerator = Callable[[str, dict, dict], dict]


class QueueCapacityError(RuntimeError):
    pass


class EvaluationOrchestrator:
    def __init__(
        self,
        runtime,
        evaluator: Evaluator | None = None,
        reviewer: Reviewer | None = None,
        feedback_generator: FeedbackGenerator | None = None,
    ) -> None:
        settings = runtime.settings
        self.runtime = runtime
        self.store = SqliteJobStore(settings.job_store_path)
        self.executor = ThreadPoolExecutor(
            max_workers=settings.job_workers,
            thread_name_prefix="ielts-evaluation",
        )
        self.background_executor = ThreadPoolExecutor(
            max_workers=max(1, settings.job_workers // 2),
            thread_name_prefix="ielts-background",
        )
        self.capacity = threading.BoundedSemaphore(settings.job_queue_capacity)
        self.timeout_seconds = settings.job_timeout_seconds
        self.evaluator = evaluator or self._evaluate
        self.reviewer = reviewer or self._review
        self.feedback_generator = feedback_generator or self._feedback
        self.cache_ttl_hours = getattr(settings, "cache_ttl_hours", 24)
        self.input_retention_hours = getattr(settings, "audio_retention_hours", 24)

    def submit(
        self,
        *,
        skill: str,
        request_id: str,
        idempotency_key: str,
        payload: dict,
    ) -> tuple[dict, bool]:
        if skill not in {"writing", "speaking"}:
            raise ValueError("skill must be writing or speaking")
        self.store.purge_expired_inputs(self.input_retention_hours)
        job, created = self.store.create_or_get(
            request_id=request_id,
            idempotency_key=idempotency_key,
            skill=skill,
            payload=payload,
        )
        if not created or job.status in TERMINAL_STATUSES:
            return job.public_dict(), False
        cache_key = self._cache_key(skill, payload)
        cached = self.store.get_cached(cache_key, self.cache_ttl_hours)
        if cached is not None:
            cached = {**cached, "cache_hit": True}
            self.store.transition(job.job_id, "PREPROCESSING", progress=25)
            self.store.transition(job.job_id, "ANALYZING", progress=50)
            self.store.transition(job.job_id, "RETRIEVING", progress=75)
            self.store.transition(job.job_id, "SCORING", progress=90)
            job = self.store.transition(
                job.job_id,
                "COMPLETED",
                progress=100,
                result=cached,
                purge_input=False,
            )
            return job.public_dict(), True
        if not self.capacity.acquire(blocking=False):
            self.store.transition(
                job.job_id,
                "FAILED",
                progress=0,
                error_code="QUEUE_FULL",
                error_message="Evaluation queue capacity reached",
                purge_input=True,
            )
            raise QueueCapacityError("Evaluation queue capacity reached")
        self.executor.submit(self._run, job.job_id)
        return job.public_dict(), True

    def _run(self, job_id: str) -> None:
        started = time.monotonic()
        try:
            job = self.store.transition(
                job_id, "PREPROCESSING", progress=10, increment_attempt=True
            )
            if job.status == "CANCELLED":
                return
            self.store.transition(job_id, "ANALYZING", progress=30)
            self.store.transition(job_id, "RETRIEVING", progress=50)
            self.store.transition(job_id, "SCORING", progress=70)
            result = self.evaluator(job.skill, job.input_payload or {})
            result.setdefault("feedback_status", "NOT_REQUESTED")
            if time.monotonic() - started > self.timeout_seconds:
                self.store.transition(
                    job_id,
                    "FAILED",
                    progress=100,
                    error_code="TIMEOUT",
                    error_message="Evaluation exceeded configured timeout",
                    purge_input=True,
                )
                return
            current = self.store.get(job_id)
            if current.status == "CANCELLED":
                return
            review = result.get("review") or {}
            if review.get("performed"):
                self.store.transition(job_id, "REVIEWING", progress=90)
            status = "REJECTED" if result.get("status") == "REJECTED" else "COMPLETED"
            needs_review = bool(review.get("required")) and not review.get("performed")
            # Publish the cache before clients can observe COMPLETED and retry.
            if status == "COMPLETED" and not needs_review and result.get("score_status") == "FINAL":
                self.store.put_cached(
                    self._cache_key(job.skill, job.input_payload or {}),
                    self._cacheable_result(result),
                )
            self.store.transition(
                job_id,
                status,
                progress=100,
                result=result,
                purge_input=False,
            )
            if status == "COMPLETED" and needs_review:
                self.background_executor.submit(
                    self._run_review, job_id, job.skill, job.input_payload or {}, result
                )
        except Exception as exc:
            try:
                current = self.store.get(job_id)
                if current.status not in TERMINAL_STATUSES:
                    self.store.transition(
                        job_id,
                        "FAILED",
                        progress=100,
                        error_code=exc.__class__.__name__,
                        error_message=str(exc)[:1_000],
                        purge_input=True,
                    )
            finally:
                pass
        finally:
            self.capacity.release()

    def _evaluate(self, skill: str, payload: dict) -> dict:
        service = GradingService(self.runtime)
        if skill == "writing":
            result = service.evaluate_writing(
                payload["task"], payload["question"], payload["text"]
            )
        else:
            result = service.evaluate_speaking(
                payload["responses"],
                payload.get("evaluate_type", "full"),
                payload.get("part"),
            )
        if result.pipeline_output is None:
            return result.evaluation
        return {**result.pipeline_output, **result.evaluation}

    def _review(self, skill: str, payload: dict, result: dict) -> dict:
        return GradingService(self.runtime).review(skill, payload, result)

    def _feedback(self, skill: str, payload: dict, result: dict) -> dict:
        return GradingService(self.runtime).feedback(skill, payload, result)

    def _run_review(self, job_id: str, skill: str, payload: dict, result: dict) -> None:
        try:
            reviewed = self.reviewer(skill, payload, result)
            updated = self.store.update_terminal_result(
                job_id,
                lambda current: {**reviewed, "feedback_status": current.get("feedback_status", "NOT_REQUESTED")},
                purge_input=False,
            )
            feedback_status = updated.result.get("feedback_status", "NOT_REQUESTED")
            if reviewed.get("status") == "COMPLETED" and reviewed.get("score_status") == "FINAL":
                self.store.put_cached(
                    self._cache_key(skill, payload), self._cacheable_result(reviewed)
                )
            if feedback_status == "QUEUED":
                self.background_executor.submit(
                    self._run_feedback, job_id, skill, payload
                )
        except Exception as exc:
            error = {"code": exc.__class__.__name__, "message": str(exc)[:500]}
            updated = self.store.update_terminal_result(
                job_id, lambda current: {**current, "review_error": error}, purge_input=False
            )
            failed_review = updated.result
            if failed_review.get("feedback_status") == "QUEUED":
                self.background_executor.submit(self._run_feedback, job_id, skill, payload)

    def request_feedback(self, job_id: str) -> dict:
        job = self.store.get(job_id)
        if job.status not in {"COMPLETED", "REJECTED"} or not job.result:
            raise ValueError("Score is not available yet")
        if job.status == "REJECTED" or job.result.get("status") == "REJECTED":
            raise ValueError("Feedback is unavailable for a rejected submission")
        requested = False
        def queue(current):
            nonlocal requested
            if current.get("feedback_status") in {"QUEUED", "GENERATING", "COMPLETED"}:
                return current
            if job.input_payload is None:
                raise ValueError("Submission expired; submit it again for feedback")
            requested = True
            return {**current, "feedback_status": "QUEUED"}

        job = self.store.update_terminal_result(job_id, queue, purge_input=False)
        if not requested:
            return job.public_dict()
        queued = job.result
        if queued.get("score_status") == "FINAL" or queued.get("review_error"):
            self.background_executor.submit(
                self._run_feedback, job_id, job.skill, job.input_payload
            )
        return job.public_dict()

    def _run_feedback(self, job_id: str, skill: str, payload: dict) -> None:
        claimed = False
        def start(current):
            nonlocal claimed
            if current.get("feedback_status") != "QUEUED":
                return current
            claimed = True
            return {**current, "feedback_status": "GENERATING"}

        current = self.store.update_terminal_result(job_id, start, purge_input=False)
        if not claimed:
            return
        generating = current.result
        try:
            feedback = self.feedback_generator(skill, payload, generating)
            completed = {
                **generating,
                "feedback_status": "COMPLETED",
                "feedback": feedback,
            }
            self.store.update_terminal_result(job_id, completed, purge_input=True)
        except Exception as exc:
            failed = {
                **generating,
                "feedback_status": "FAILED",
                "feedback_error": {
                    "code": exc.__class__.__name__,
                    "message": str(exc)[:500],
                },
            }
            self.store.update_terminal_result(job_id, failed, purge_input=False)

    def _cache_key(self, skill: str, payload: dict) -> str:
        source = {
            "skill": skill,
            "payload": payload,
            "model": getattr(self.runtime.settings, "llm_model", "test-model"),
            "rubric": getattr(self.runtime.settings, "rubric_version", "test-rubric"),
            "prompt": PROMPT_VERSION,
            "guardrails": POLICY_VERSION,
            "calibration": CALIBRATION_VERSION,
            "writing_offsets": [
                getattr(self.runtime.settings, "writing_task1_band_offset", 0.0),
                getattr(self.runtime.settings, "writing_task2_band_offset", 0.0),
            ],
        }
        raw = json.dumps(source, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
        return hashlib.sha256(raw.encode("utf-8")).hexdigest()

    @staticmethod
    def _cacheable_result(result: dict) -> dict:
        value = dict(result)
        value.pop("feedback", None)
        value.pop("feedback_error", None)
        value["feedback_status"] = "NOT_REQUESTED"
        return value
