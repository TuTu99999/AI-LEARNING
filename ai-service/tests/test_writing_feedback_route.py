import unittest
from unittest.mock import patch

from flask import Flask

from ielts_ai.routes.writing import blueprint


class FakeRuntime:
    settings = type(
        "Settings",
        (),
        {
            "rollout_mode": "legacy",
            "canary_percentage": 0,
        },
    )()


class WritingFeedbackRouteTests(unittest.TestCase):
    def setUp(self):
        self.app = Flask(__name__)
        self.app.extensions["ielts_runtime"] = FakeRuntime()
        self.app.register_blueprint(blueprint)
        self.client = self.app.test_client()

    def test_rejects_empty_submissions_without_calling_llm(self):
        response = self.client.post(
            "/api/writing/feedback",
            json={"submissions": [], "score": {}},
        )

        self.assertEqual(400, response.status_code)
        self.assertIn("submissions", response.get_json()["error"])

    @patch("ielts_ai.routes.writing.GradingService.feedback")
    def test_returns_on_demand_feedback(self, feedback):
        feedback.return_value = {
            "criterion_feedback": {"task1_task_achievement": "Nhận xét"},
            "strengths": ["Overview rõ"],
            "priority_improvements": ["So sánh trực tiếp hơn"],
            "next_actions": ["Viết lại overview"],
        }

        response = self.client.post(
            "/api/writing/feedback",
            json={
                "submissions": [{"task": "task1", "text": "Essay"}],
                "score": {"overall_band": 5.5},
            },
        )

        self.assertEqual(200, response.status_code)
        self.assertEqual("Nhận xét", response.get_json()["criterion_feedback"]["task1_task_achievement"])
        feedback.assert_called_once()


if __name__ == "__main__":
    unittest.main()
