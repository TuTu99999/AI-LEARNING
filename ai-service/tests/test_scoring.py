import unittest

from ielts_ai.errors import ModelResponseError
from ielts_ai.scoring import SPEAKING_CRITERIA, normalize_evaluation, round_half


class ScoringTests(unittest.TestCase):
    def test_rounds_to_half_band(self):
        self.assertEqual(round_half(6.26), 6.5)
        self.assertEqual(round_half(6.24), 6.0)
        self.assertEqual(round_half(6.25), 6.5)
        self.assertEqual(round_half(6.75), 7.0)

    def test_overall_is_equal_average_of_four_criteria(self):
        result = normalize_evaluation(
            {
                "overall_band": 9,
                "criteria_scores": {
                    "fluency_coherence": 7,
                    "lexical_resource": 6.5,
                    "grammatical_range_accuracy": 6,
                    "pronunciation": 7.5,
                },
            },
            SPEAKING_CRITERIA,
        )
        self.assertEqual(result["overall_band"], 7.0)

    def test_rejects_missing_criterion(self):
        with self.assertRaises(ModelResponseError):
            normalize_evaluation({"criteria_scores": {}}, SPEAKING_CRITERIA)


if __name__ == "__main__":
    unittest.main()
