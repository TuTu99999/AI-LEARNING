import unittest
from pathlib import Path

from evals.run_mock01_target_evaluation import (
    DEFAULT_DATASET,
    PROJECT_ROOT,
    dataset_display_path,
    parse_cases,
)


class Mock01EvaluationTests(unittest.TestCase):
    def test_parser_loads_both_tasks_and_all_target_bands(self):
        cases = parse_cases(DEFAULT_DATASET)

        self.assertEqual(10, len(cases))
        self.assertEqual({"task1", "task2"}, {case["task"] for case in cases})
        self.assertEqual(
            {5.0, 6.0, 7.0, 7.5, 8.0},
            {case["expected_band"] for case in cases},
        )

    def test_requested_range_contains_eight_non_empty_cases(self):
        cases = [
            case
            for case in parse_cases(DEFAULT_DATASET)
            if 5.0 <= case["expected_band"] <= 7.5
        ]

        self.assertEqual(8, len(cases))
        self.assertTrue(all(case["question"] for case in cases))
        self.assertTrue(all(case["response"] for case in cases))

    def test_dataset_display_path_accepts_relative_cli_input_after_resolution(self):
        absolute = (PROJECT_ROOT / "data" / "test_cases" / "sample.md").resolve()

        self.assertEqual(
            str(Path("data") / "test_cases" / "sample.md"),
            dataset_display_path(absolute),
        )


if __name__ == "__main__":
    unittest.main()
