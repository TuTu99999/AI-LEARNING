from types import SimpleNamespace
import unittest

from ielts_ai.agents.feedback import FeedbackAgent, FeedbackResult, SpeakingPartFeedback, SPEAKING_CRITERIA
from tests.test_pronunciation_feedback import PronunciationFeedbackTests


class SpeakingPartFeedbackTests(unittest.TestCase):
    def run_feedback(self, parts, responses=None):
        result = FeedbackResult(
            criterion_feedback={key: "Nhận xét chung" for key in SPEAKING_CRITERIA},
            strengths=[], priority_improvements=[], next_actions=[], part_feedback=parts)
        llm = SimpleNamespace(complete_structured=lambda *a, **kw: SimpleNamespace(value=result))
        return FeedbackAgent(llm).run(skill="speaking", payload={"responses": responses or [
            {"part": part, "text": "I enjoy reading."} for part in ("part1", "part2", "part3")
        ]}, score={"criteria_scores": {"pronunciation": 6.5}})

    def parts(self):
        return [SpeakingPartFeedback(part=part, criterion_feedback={
            key: f"{part}: nhận xét riêng" for key in SPEAKING_CRITERIA
        }) for part in ("part3", "part1", "part2")]

    def test_each_part_has_its_own_feedback_in_order_without_new_scores(self):
        result = self.run_feedback(self.parts())
        self.assertEqual([item.part for item in result.part_feedback], ["part1", "part2", "part3"])
        for item in result.part_feedback:
            self.assertTrue(all(item.part in value for value in item.criterion_feedback.values()))
            self.assertNotIn("band", item.model_dump())

    def test_missing_duplicate_and_wrong_criterion_are_rejected(self):
        for parts in (self.parts()[:2], [self.parts()[0]] * 3,
                      [item.model_copy(update={"criterion_feedback": {"task_response": "Wrong"}}) for item in self.parts()]):
            with self.assertRaises(ValueError):
                self.run_feedback(parts)

    def test_measured_pronunciation_stays_with_its_part_without_session_band(self):
        responses = [{"part": "part1"}, PronunciationFeedbackTests._response(), {"part": "part3"}]
        result = self.run_feedback(self.parts(), responses)
        first, second, third = result.part_feedback
        self.assertNotIn("200.00 Hz", first.criterion_feedback["pronunciation"])
        self.assertIn("200.00 Hz", second.criterion_feedback["pronunciation"])
        self.assertNotIn("Pronunciation:", second.criterion_feedback["pronunciation"])
        self.assertNotIn("200.00 Hz", third.criterion_feedback["pronunciation"])
