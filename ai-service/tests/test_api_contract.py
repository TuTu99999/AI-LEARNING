import json
import unittest
from dataclasses import replace

from ielts_ai.app import create_app
from ielts_ai.config import Settings
from ielts_ai.llm import StructuredLlmResult
from ielts_ai.grading import GradingService
from ielts_ai.prompts import PROMPT_VERSION
from ielts_ai.routes.speaking import _normalize_responses
from ielts_ai.retrieval.models import (
    RetrievalBundle,
    RetrievalDocument,
    RetrievalHit,
)


WRITING_ESSAY = "This is a valid essay sentence. " * 50


class FakeStore:
    def __init__(self, results=None, corpus_version="test-index-v1"):
        self.results = results or []
        self.corpus_version = corpus_version
        self.examples = [item.get("example") for item in self.results]
        self.metadata = [item.get("metadata", {}) for item in self.results]
        self.texts = [item.get("text", "") for item in self.results]

    def search(self, *_args, **_kwargs):
        return self.results

    def add(self, text, example, metadata):
        self.texts.append(text)
        self.examples.append(example)
        self.metadata.append(metadata)


class FakeLlm:
    def __init__(self, response):
        self.responses = response

    def complete(self, *_args, **_kwargs):
        return json.dumps(self.responses)

    def complete_structured(self, *args, **kwargs):
        schema = kwargs.get("schema") or args[2]
        response = (
            self.responses[schema.__name__]
            if schema.__name__ in self.responses
            else self.responses
        )
        raw = json.dumps(response)
        value = schema.model_validate_json(raw)
        return StructuredLlmResult(value, raw, 1, False)


class FakeWritingRetriever:
    def __init__(self):
        self.index_version = "test-index-v1"

    def retrieve(self, query):
        criteria = (
            "task_achievement" if query.task_or_part == "task1" else "task_response",
            "coherence_cohesion",
            "lexical_resource",
            "grammatical_range_accuracy",
        )
        hits = []
        for rank, criterion in enumerate(criteria, 1):
            document = RetrievalDocument(
                document_id=f"rubric-{criterion}",
                document_type="rubric_descriptor",
                text=f"Rubric for {criterion}",
                metadata={
                    "skill": "writing",
                    "task_or_part": query.task_or_part if rank == 1 else "all",
                    "criterion": criterion,
                    "rubric_version": query.rubric_version,
                    "workflow_status": "APPROVED",
                },
            )
            hits.append(RetrievalHit(document, rank, 0.03, 0.9, 1.2, rank, rank))
        return RetrievalBundle(tuple(hits), "rubric context", 10, self.index_version)


class FakeRuntime:
    def __init__(self):
        self.settings = replace(
            Settings(),
            writing_task1_band_offset=0.0,
            writing_task2_band_offset=0.0,
        )
        anchor = {
            "text": "anchor",
            "example": {"overall_band": 6.5},
            "metadata": {"type": "writing", "band": 6.5},
            "score": 0.9,
            "distance": 0.1,
        }
        question = {
            "text": "question embedding text",
            "example": {"id": "spk-home-part1-01", "question": "Where do you live?"},
            "metadata": {"part": "part1", "topic_id": "home", "topic": "Home"},
            "score": 0.95,
            "distance": 0.05,
        }
        self.speaking_store = FakeStore([anchor])
        self.writing_store = FakeStore([anchor])
        self.question_store = FakeStore([question])
        self.writing_retriever = FakeWritingRetriever()
        self.question_bank_version = "test-v1"
        self.transcriber = None
        self.llm = None

    def reload(self):
        return None


class ApiContractTests(unittest.TestCase):
    def setUp(self):
        self.runtime = FakeRuntime()
        app = create_app(runtime=self.runtime, initialize=False)
        app.testing = True
        self.client = app.test_client()

    def test_health_exposes_local_inference_backends(self):
        response = self.client.get("/api/health")
        self.assertEqual(response.status_code, 200)
        payload = response.get_json()
        self.assertEqual(payload["embedding_backend"], "fastembed-onnx")
        self.assertEqual(payload["asr_backend"], "faster-whisper / CTranslate2")

    def test_question_search_contract(self):
        response = self.client.get("/api/speaking/questions/search?q=home&part=part1")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["results"][0]["id"], "spk-home-part1-01")

    def test_writing_contract_and_deterministic_overall(self):
        self.runtime.llm = FakeLlm(self._writing_agent_responses())
        response = self.client.post(
            "/api/writing/evaluate",
            json={"task": "task2", "question": "Discuss both views", "text": WRITING_ESSAY},
        )
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["overall_band"], 6.5)

    def test_speaking_accepts_backend_answer_alias(self):
        self.runtime.llm = FakeLlm(
            {
                "overall_band": 9,
                "criteria_scores": {
                    "fluency_coherence": 6,
                    "lexical_resource": 6,
                    "grammatical_range_accuracy": 6,
                    "pronunciation": 6,
                },
                "detailed_feedback": "Feedback",
                "examiner_feedback": "Summary",
                "strengths": ["Strength"],
                "areas_for_improvement": ["Improve"],
            }
        )
        response = self.client.post(
            "/api/speaking/evaluate",
            json={
                "evaluate_type": "single_part",
                "part": "part1",
                "responses": [{"question": "Where do you live?", "answer": "I live in Hanoi."}],
            },
        )
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["overall_band"], 6.0)

    def test_speaking_normalization_removes_transport_only_fields(self):
        responses = _normalize_responses(
            [
                {
                    "part": "part1",
                    "question": "Where do you live?",
                    "answer": "I live in Hanoi.",
                    "question_index": 0,
                    "asr_confidence": 0.84,
                }
            ]
        )
        self.assertEqual(
            responses,
            [
                {
                    "part": "part1",
                    "question": "Where do you live?",
                    "text": "I live in Hanoi.",
                }
            ],
        )

    def test_single_part_requires_valid_part(self):
        response = self.client.post(
            "/api/speaking/evaluate",
            json={
                "evaluate_type": "single_part",
                "responses": [{"answer": "I live in Hanoi."}],
            },
        )
        self.assertEqual(response.status_code, 400)

    def test_writing_rejects_invalid_word_count(self):
        response = self.client.post(
            "/api/writing/evaluate",
            json={"task": "task2", "text": "Essay", "word_count": "invalid"},
        )
        self.assertEqual(response.status_code, 400)

    def test_internal_v2_models_exposes_locked_versions(self):
        response = self.client.get("/internal/v2/models")
        self.assertEqual(response.status_code, 200)
        payload = response.get_json()
        self.assertEqual(payload["schemaVersion"], "2.0")
        self.assertEqual(payload["promptBundleVersion"], PROMPT_VERSION)
        self.assertEqual(payload["retrievalIndexes"]["writing"], "test-index-v1")

    def test_internal_v2_requires_all_version_fields(self):
        response = self.client.post(
            "/internal/v2/writing/evaluate",
            json={"task": "task2", "question": "Question", "text": "Essay"},
        )
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.get_json()["errorType"], "VALIDATION_ERROR")

    def test_internal_v2_rejects_version_mismatch(self):
        response = self.client.post(
            "/internal/v2/writing/evaluate",
            json=self._writing_v2_request(prompt_version="wrong-version"),
        )
        self.assertEqual(response.status_code, 409)
        self.assertEqual(response.get_json()["errorType"], "VERSION_CONFLICT")

    def test_internal_v2_writing_contract(self):
        self.runtime.llm = FakeLlm(self._writing_agent_responses())
        response = self.client.post(
            "/internal/v2/writing/evaluate",
            json=self._writing_v2_request(),
        )
        self.assertEqual(response.status_code, 200)
        payload = response.get_json()
        self.assertEqual(payload["schemaVersion"], "2.0")
        self.assertEqual(payload["requestId"], "request-1")
        self.assertEqual(payload["taskBand"], 6.5)
        self.assertIsNone(payload["overallBand"])
        self.assertEqual(payload["versions"]["prompts"], PROMPT_VERSION)

    def test_writing_reviewer_finalizes_provisional_score_in_background_contract(self):
        self.runtime.settings = replace(
            self.runtime.settings, reviewer_model_confidence_threshold=0.99
        )
        self.runtime.llm = FakeLlm(self._writing_agent_responses())
        service = GradingService(self.runtime)
        graded = service.evaluate_writing("task2", "Discuss both views", WRITING_ESSAY)
        self.assertEqual(graded.pipeline_output["score_status"], "PROVISIONAL")
        final = service.review(
            "writing",
            {"task": "task2", "question": "Discuss both views", "text": WRITING_ESSAY},
            graded.pipeline_output,
        )
        self.assertEqual(final["score_status"], "FINAL")
        self.assertTrue(final["review"]["performed"])

    def _writing_v2_request(self, prompt_version=PROMPT_VERSION):
        return {
            "requestId": "request-1",
            "idempotencyKey": "submission-1",
            "rubricVersion": self.runtime.settings.rubric_version,
            "promptBundleVersion": prompt_version,
            "retrievalIndexVersion": "test-index-v1",
            "task": "task2",
            "question": "Discuss both views.",
            "text": WRITING_ESSAY,
        }

    @staticmethod
    def _writing_agent_responses():
        quote = "This is a valid essay sentence."
        evidence = {
            "evidence_id": "ev-1",
            "start": 0,
            "end": len(quote),
            "quote": quote,
            "criterion": "task_response",
            "signal": "strength",
            "reason": "The response states a relevant idea.",
        }
        criterion = lambda band: {
            "band": band,
            "confidence": 0.85,
            "evidence_ids": ["ev-1"],
            "feedback": "Evidence-linked feedback",
        }
        return {
            "WritingAnalyzerResult": {
                "task_type": "task2",
                "coverage": {
                    "answered_all_parts": True,
                    "missing_requirements": [],
                },
                "structure": {
                    "has_thesis": True,
                    "has_overview": None,
                    "has_conclusion": True,
                    "paragraph_count": 4,
                },
                "evidence": [evidence],
                "error_candidates": [],
                "provisional_band_range": [6.0, 7.0],
            },
            "WritingExaminerResult": {
                "schema_version": "2.0",
                "skill": "writing",
                "criteria": {
                    "task_response": criterion(6.0),
                    "coherence_cohesion": criterion(6.5),
                    "lexical_resource": criterion(7.0),
                    "grammatical_range_accuracy": criterion(6.5),
                },
                "strengths": ["Clear position"],
                "priority_improvements": ["Develop examples"],
                "retrieval_document_ids": ["rubric-task_response"],
                "model_confidence": 0.85,
            },
            "WritingScoreResult": {
                "schema_version": "2.0",
                "skill": "writing",
                "criteria": {
                    "task_response": {key: value for key, value in criterion(6.0).items() if key != "feedback"},
                    "coherence_cohesion": {key: value for key, value in criterion(6.5).items() if key != "feedback"},
                    "lexical_resource": {key: value for key, value in criterion(7.0).items() if key != "feedback"},
                    "grammatical_range_accuracy": {key: value for key, value in criterion(6.5).items() if key != "feedback"},
                },
                "retrieval_document_ids": ["rubric-task_response"],
                "model_confidence": 0.85,
            },
            "WritingReviewerResult": {
                "decision": "CONFIRM",
                "criteria": None,
                "rationale": "The evidence supports the provisional scores.",
            },
        }


if __name__ == "__main__":
    unittest.main()
