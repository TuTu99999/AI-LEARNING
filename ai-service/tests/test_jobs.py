import tempfile
import time
import unittest
import threading
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from types import SimpleNamespace

from ielts_ai.jobs import InvalidJobTransition, SqliteJobStore
from ielts_ai.orchestrator import EvaluationOrchestrator


class JobOrchestrationTests(unittest.TestCase):
    def test_concurrent_feedback_requests_generate_once(self):
        with tempfile.TemporaryDirectory() as directory:
            release = threading.Event()
            calls = []
            def feedback(*_args):
                calls.append(1)
                release.wait(5)
                return {"next_actions": ["Practise"]}
            orchestrator = EvaluationOrchestrator(
                self._runtime(Path(directory) / "jobs.sqlite3"),
                evaluator=lambda *_: {"status": "COMPLETED", "score_status": "FINAL", "overall_band": 6.5},
                feedback_generator=feedback,
            )
            try:
                job, _ = orchestrator.submit(skill="writing", request_id="concurrent", idempotency_key="concurrent", payload={"text": "Essay"})
                self._wait(orchestrator, job["jobId"])
                barrier = threading.Barrier(10)
                def request(_):
                    barrier.wait(timeout=5)
                    return orchestrator.request_feedback(job["jobId"])
                with ThreadPoolExecutor(max_workers=10) as pool:
                    list(pool.map(request, range(10)))
            finally:
                release.set()
                orchestrator.executor.shutdown(wait=True)
                orchestrator.background_executor.shutdown(wait=True)
            result = orchestrator.store.get(job["jobId"]).result
            self.assertEqual(len(calls), 1)
            self.assertEqual(result["feedback_status"], "COMPLETED")
            self.assertEqual(result["overall_band"], 6.5)

    def test_duplicate_background_feedback_worker_cannot_regenerate(self):
        with tempfile.TemporaryDirectory() as directory:
            calls = []
            orchestrator = EvaluationOrchestrator(
                self._runtime(Path(directory) / "jobs.sqlite3"),
                evaluator=lambda *_: {"status": "COMPLETED", "score_status": "FINAL"},
                feedback_generator=lambda *_: calls.append(1) or {"next_actions": []},
            )
            job, _ = orchestrator.submit(skill="writing", request_id="duplicate", idempotency_key="duplicate", payload={})
            self._wait(orchestrator, job["jobId"])
            orchestrator.request_feedback(job["jobId"])
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            orchestrator._run_feedback(job["jobId"], "writing", {})
            self.assertEqual(len(calls), 1)

    def test_score_cache_changes_when_calibration_settings_change(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")
            orchestrator = EvaluationOrchestrator(runtime)
            first = orchestrator._cache_key("writing", {"text": "Same essay"})
            runtime.settings.writing_task2_band_offset = -0.5
            self.assertNotEqual(first, orchestrator._cache_key("writing", {"text": "Same essay"}))
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)

    def test_feedback_request_survives_reviewer_connection_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            release = threading.Event()
            def reviewer(*_args):
                release.wait(2)
                raise ConnectionError("Provider connection reset")
            orchestrator = EvaluationOrchestrator(
                self._runtime(Path(directory) / "jobs.sqlite3"),
                evaluator=lambda *_args: {"status": "COMPLETED", "score_status": "PROVISIONAL",
                                         "overall_band": 6.5, "review": {"required": True, "performed": False}},
                reviewer=reviewer,
                feedback_generator=lambda *_args: {"next_actions": ["Practise"]},
            )
            created, _ = orchestrator.submit(skill="speaking", request_id="failed-review", idempotency_key="failed-review", payload={"responses": []})
            self._wait(orchestrator, created["jobId"])
            orchestrator.request_feedback(created["jobId"])
            release.set()
            for _ in range(100):
                result = orchestrator.store.get(created["jobId"]).result or {}
                if result.get("feedback_status") == "COMPLETED":
                    break
                time.sleep(0.01)
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertEqual(result["score_status"], "PROVISIONAL")
            self.assertEqual(result["feedback_status"], "COMPLETED")
            self.assertEqual(result["review_error"]["code"], "ConnectionError")

    def test_feedback_can_be_requested_after_reviewer_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            def reviewer(*_args):
                raise ConnectionError("Provider unavailable")
            orchestrator = EvaluationOrchestrator(
                self._runtime(Path(directory) / "jobs.sqlite3"),
                evaluator=lambda *_args: {"status": "COMPLETED", "score_status": "PROVISIONAL", "review": {"required": True, "performed": False}},
                reviewer=reviewer,
                feedback_generator=lambda *_args: {"next_actions": ["Practise"]},
            )
            created, _ = orchestrator.submit(skill="speaking", request_id="feedback-after-failure", idempotency_key="feedback-after-failure", payload={"responses": []})
            self._wait(orchestrator, created["jobId"])
            orchestrator.executor.shutdown(wait=True)
            # Wait for review (without shutting down its executor, needed by feedback).
            for _ in range(100):
                if (orchestrator.store.get(created["jobId"]).result or {}).get("review_error"):
                    break
                time.sleep(0.01)
            self.assertIsNotNone(orchestrator.store.get(created["jobId"]).input_payload)
            orchestrator.request_feedback(created["jobId"])
            for _ in range(100):
                result = orchestrator.store.get(created["jobId"]).result or {}
                if result.get("feedback_status") == "COMPLETED":
                    break
                time.sleep(0.01)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertEqual(result["feedback_status"], "COMPLETED")

    def test_client_retry_returns_same_job_and_single_execution(self):
        with tempfile.TemporaryDirectory() as directory:
            calls = []
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")

            def evaluator(skill, payload):
                calls.append((skill, payload))
                return {"status": "COMPLETED", "overall_band": 6.5, "review": {}}

            orchestrator = EvaluationOrchestrator(runtime, evaluator=evaluator)
            first, created = orchestrator.submit(
                skill="writing",
                request_id="request-1",
                idempotency_key="submission-1",
                payload={"task": "task2", "question": "Q", "text": "Essay"},
            )
            second, retry_created = orchestrator.submit(
                skill="writing",
                request_id="request-1-retry",
                idempotency_key="submission-1",
                payload={"task": "task2", "question": "Q", "text": "Essay"},
            )
            completed = self._wait(orchestrator, first["jobId"])
            stored = orchestrator.store.get(first["jobId"])
            orchestrator.executor.shutdown(wait=True)

            self.assertTrue(created)
            self.assertFalse(retry_created)
            self.assertEqual(first["jobId"], second["jobId"])
            self.assertEqual(completed["status"], "COMPLETED")
            self.assertEqual(len(calls), 1)
            # Input is retained for the configured short feedback window and
            # purged after feedback or by retention cleanup.
            self.assertIsNotNone(stored.input_payload)

    def test_provisional_score_is_visible_before_background_review(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")
            release_review = __import__("threading").Event()

            def evaluator(_skill, _payload):
                return {
                    "status": "COMPLETED",
                    "score_status": "PROVISIONAL",
                    "review": {"required": True, "performed": False},
                }

            def reviewer(_skill, _payload, result):
                release_review.wait(2)
                return {
                    **result,
                    "score_status": "FINAL",
                    "review": {"required": True, "performed": True},
                }

            orchestrator = EvaluationOrchestrator(
                runtime, evaluator=evaluator, reviewer=reviewer
            )
            created, _ = orchestrator.submit(
                skill="writing",
                request_id="request-fast",
                idempotency_key="submission-fast",
                payload={"task": "task2", "question": "Q", "text": "Essay"},
            )
            visible = self._wait(orchestrator, created["jobId"])
            self.assertEqual(visible["result"]["score_status"], "PROVISIONAL")
            release_review.set()
            for _ in range(100):
                final = orchestrator.store.get(created["jobId"]).public_dict()
                if final["result"].get("score_status") == "FINAL":
                    break
                time.sleep(0.01)
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertEqual(final["result"]["score_status"], "FINAL")

    def test_feedback_is_generated_in_background(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")
            evaluator = lambda _skill, _payload: {
                "status": "COMPLETED",
                "score_status": "FINAL",
                "review": {"required": False, "performed": False},
            }
            feedback = lambda _skill, _payload, _result: {"next_actions": ["Practise"]}
            orchestrator = EvaluationOrchestrator(
                runtime, evaluator=evaluator, feedback_generator=feedback
            )
            created, _ = orchestrator.submit(
                skill="writing",
                request_id="request-feedback",
                idempotency_key="submission-feedback",
                payload={"task": "task2", "question": "Q", "text": "Essay"},
            )
            self._wait(orchestrator, created["jobId"])
            orchestrator.request_feedback(created["jobId"])
            for _ in range(100):
                result = orchestrator.store.get(created["jobId"]).result or {}
                if result.get("feedback_status") == "COMPLETED":
                    break
                time.sleep(0.01)
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertEqual(result["feedback_status"], "COMPLETED")
            self.assertEqual(result["feedback"]["next_actions"], ["Practise"])

    def test_identical_submission_uses_final_score_cache(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")
            calls = 0

            def evaluator(_skill, _payload):
                nonlocal calls
                calls += 1
                return {
                    "status": "COMPLETED",
                    "score_status": "FINAL",
                    "review": {"required": False, "performed": False},
                }

            orchestrator = EvaluationOrchestrator(runtime, evaluator=evaluator)
            payload = {"task": "task2", "question": "Q", "text": "Same essay"}
            first, _ = orchestrator.submit(
                skill="writing", request_id="r1", idempotency_key="k1", payload=payload
            )
            self._wait(orchestrator, first["jobId"])
            second, _ = orchestrator.submit(
                skill="writing", request_id="r2", idempotency_key="k2", payload=payload
            )
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertEqual(calls, 1)
            self.assertTrue(second["result"]["cache_hit"])

    def test_ten_jobs_are_bounded_by_worker_count(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = self._runtime(Path(directory) / "jobs.sqlite3")
            runtime.settings.job_workers = 4
            runtime.settings.job_queue_capacity = 20
            active = 0
            peak = 0
            lock = threading.Lock()
            workers_started = threading.Event()

            def evaluator(_skill, _payload):
                nonlocal active, peak
                with lock:
                    active += 1
                    peak = max(peak, active)
                    if active == 4:
                        workers_started.set()
                # Synchronize the first batch instead of relying on a 30 ms
                # scheduling window, which is flaky under concurrent CPU work.
                workers_started.wait(timeout=5)
                with lock:
                    active -= 1
                return {
                    "status": "COMPLETED",
                    "score_status": "FINAL",
                    "review": {"required": False, "performed": False},
                }

            orchestrator = EvaluationOrchestrator(runtime, evaluator=evaluator)
            identifiers = []
            for index in range(10):
                created, _ = orchestrator.submit(
                    skill="writing",
                    request_id=f"r-{index}",
                    idempotency_key=f"k-{index}",
                    payload={"task": "task2", "question": "Q", "text": f"Essay {index}"},
                )
                identifiers.append(created["jobId"])
            completed = [self._wait(orchestrator, item) for item in identifiers]
            orchestrator.executor.shutdown(wait=True)
            orchestrator.background_executor.shutdown(wait=True)
            self.assertTrue(all(item["status"] == "COMPLETED" for item in completed))
            self.assertGreater(peak, 1)
            self.assertLessEqual(peak, 4)

    def test_invalid_transition_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            store = SqliteJobStore(Path(directory) / "jobs.sqlite3")
            job, _ = store.create_or_get(
                request_id="request", idempotency_key="key", skill="writing", payload={}
            )
            with self.assertRaises(InvalidJobTransition):
                store.transition(job.job_id, "COMPLETED", progress=100)

    @staticmethod
    def _runtime(path: Path):
        settings = SimpleNamespace(
            job_store_path=path,
            job_workers=1,
            job_queue_capacity=2,
            job_timeout_seconds=5,
        )
        return SimpleNamespace(settings=settings)

    @staticmethod
    def _wait(orchestrator, job_id):
        for _ in range(100):
            value = orchestrator.store.get(job_id).public_dict()
            if value["status"] in {"COMPLETED", "REJECTED", "FAILED", "CANCELLED"}:
                return value
            time.sleep(0.01)
        raise AssertionError("job did not finish")


if __name__ == "__main__":
    unittest.main()
