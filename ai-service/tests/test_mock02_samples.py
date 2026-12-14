import unittest

from evals.run_mock01_target_evaluation import PROJECT_ROOT, parse_cases


MOCK02_DATASET = (
    PROJECT_ROOT / "data" / "test_cases" / "writing_mock_02_samples.md"
)


class Mock02SampleTests(unittest.TestCase):
    def test_dataset_has_both_tasks_and_all_target_bands(self):
        cases = parse_cases(MOCK02_DATASET)

        self.assertEqual(10, len(cases))
        self.assertEqual({"task1", "task2"}, {case["task"] for case in cases})
        self.assertEqual(
            {5.0, 6.0, 7.0, 7.5, 8.0},
            {case["expected_band"] for case in cases},
        )
        self.assertTrue(all(case["case_id"].startswith("mock02-") for case in cases))

    def test_every_response_meets_the_task_minimum_word_count(self):
        cases = parse_cases(MOCK02_DATASET)

        for case in cases:
            minimum = 150 if case["task"] == "task1" else 250
            with self.subTest(case_id=case["case_id"]):
                self.assertGreaterEqual(len(case["response"].split()), minimum)

    def test_prompts_match_mock02_topics(self):
        cases = parse_cases(MOCK02_DATASET)
        prompts = {case["task"]: case["question"] for case in cases}

        self.assertIn("Iceland", prompts["task1"])
        self.assertIn("Finland", prompts["task1"])
        self.assertIn("public transport free", prompts["task2"])
        self.assertIn("heavy fee", prompts["task2"])


if __name__ == "__main__":
    unittest.main()
