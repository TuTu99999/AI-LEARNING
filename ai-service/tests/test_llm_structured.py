import json
import unittest
from dataclasses import replace
from unittest.mock import Mock

import requests

from ielts_ai.config import Settings
from ielts_ai.errors import ModelResponseError
from ielts_ai.llm import LlmClient
from ielts_ai.schemas.legacy import WritingLlmEvaluation


VALID_WRITING = {
    "overall_band": 6.5,
    "criteria_scores": {
        "task_achievement": 6.5,
        "coherence_cohesion": 6.5,
        "lexical_resource": 6.5,
        "grammatical_range_accuracy": 6.5,
    },
    "detailed_feedback": {
        "task_achievement": "TA",
        "coherence_cohesion": "CC",
        "lexical_resource": "LR",
        "grammatical_range_accuracy": "GRA",
    },
    "examiner_feedback": "Summary",
    "strengths": ["Strength"],
    "areas_for_improvement": ["Improve"],
}


class SequencedClient(LlmClient):
    def __init__(self, outputs):
        super().__init__(Settings())
        self.outputs = iter(outputs)
        self.calls = 0

    def complete(self, *_args, **_kwargs):
        self.calls += 1
        return next(self.outputs)


class StructuredLlmTests(unittest.TestCase):
    def test_transient_primary_failure_uses_gemini_fallback(self):
        settings = replace(
            Settings(),
            llm_api_key="primary-key",
            llm_base_url="http://primary.test/v1",
            llm_model="primary-model",
            llm_fallback_enabled=True,
            llm_fallback_api_key="fallback-key",
            llm_fallback_base_url="https://gemini.test/v1beta/openai",
            llm_fallback_model="gemini-test",
        )
        client = LlmClient(settings)
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "choices": [{"message": {"content": "fallback response"}}]
        }
        client.session.post = Mock(
            side_effect=[requests.ConnectionError("primary down"), response]
        )

        result = client.complete("system", "user", max_tokens=20)

        self.assertEqual(result, "fallback response")
        calls = client.session.post.call_args_list
        self.assertEqual(calls[0].args[0], "http://primary.test/v1/chat/completions")
        self.assertEqual(
            calls[1].args[0],
            "https://gemini.test/v1beta/openai/chat/completions",
        )
        self.assertEqual(calls[1].kwargs["json"]["model"], "gemini-test")
        self.assertNotIn("reasoning_effort", calls[1].kwargs["json"])

    def test_non_transient_primary_error_does_not_switch_provider(self):
        settings = replace(
            Settings(),
            llm_fallback_enabled=True,
            llm_fallback_api_key="fallback-key",
        )
        client = LlmClient(settings)
        response = requests.Response()
        response.status_code = 400
        error = requests.HTTPError(response=response)
        client.session.post = Mock(side_effect=error)

        with self.assertRaises(requests.HTTPError):
            client.complete("system", "user")

        self.assertEqual(client.session.post.call_count, 1)

    def test_valid_first_attempt(self):
        client = SequencedClient([json.dumps(VALID_WRITING)])
        result = client.complete_structured("system", "user", WritingLlmEvaluation)
        self.assertEqual(result.value.overall_band, 6.5)
        self.assertEqual(result.attempt_count, 1)
        self.assertFalse(result.repaired)

    def test_repairs_invalid_json_once(self):
        client = SequencedClient(["not json", json.dumps(VALID_WRITING)])
        result = client.complete_structured("system", "user", WritingLlmEvaluation)
        self.assertEqual(result.attempt_count, 2)
        self.assertTrue(result.repaired)

    def test_retries_grading_after_failed_repair(self):
        client = SequencedClient(
            ["not json", "still not json", json.dumps(VALID_WRITING)]
        )
        result = client.complete_structured("system", "user", WritingLlmEvaluation)
        self.assertEqual(result.attempt_count, 3)
        self.assertFalse(result.repaired)

    def test_never_returns_default_band_after_all_attempts_fail(self):
        client = SequencedClient(["bad", "bad", "bad"])
        with self.assertRaises(ModelResponseError):
            client.complete_structured("system", "user", WritingLlmEvaluation)
        self.assertEqual(client.calls, 3)

    def test_rejects_non_half_band(self):
        invalid = {**VALID_WRITING, "overall_band": 6.3}
        client = SequencedClient(
            [json.dumps(invalid), json.dumps(invalid), json.dumps(invalid)]
        )
        with self.assertRaises(ModelResponseError):
            client.complete_structured("system", "user", WritingLlmEvaluation)


if __name__ == "__main__":
    unittest.main()
