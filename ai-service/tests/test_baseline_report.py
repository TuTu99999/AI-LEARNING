import json
import tempfile
import unittest
from pathlib import Path

from evals.baseline_report import build_quality_assessment, build_summary, percentile
from evals.baseline_runner import load_cases


def record(case_id, skill, band, latency, passed=True, raw_json_valid=True):
    return {
        "case_id": case_id,
        "skill": skill,
        "overall_band": band,
        "latency_ms": latency,
        "passed": passed,
        "raw_json_valid": raw_json_valid,
        "http_status": 200,
    }


class BaselineReportTests(unittest.TestCase):
    def test_percentile_interpolates(self):
        self.assertEqual(percentile([100, 200, 300], 0.5), 200.0)
        self.assertEqual(percentile([], 0.95), None)

    def test_summary_contains_failures_distribution_and_repeatability(self):
        summary = build_summary(
            [
                record("w1", "writing", 6.0, 100),
                record("w1", "writing", 6.5, 200),
                record(
                    "s1",
                    "speaking",
                    None,
                    300,
                    passed=False,
                    raw_json_valid=False,
                ),
            ]
        )
        self.assertEqual(summary["passed"], 2)
        self.assertEqual(summary["json_failure_count"], 1)
        self.assertEqual(summary["score_distribution"]["writing"], {"6.0": 1, "6.5": 1})
        case = summary["repeatability"]["cases"][0]
        self.assertEqual(case["spread"], 0.5)
        self.assertTrue(case["stable_within_half_band"])

    def test_dataset_rejects_golden_label(self):
        value = {
            "case_id": "invalid",
            "skill": "writing",
            "label_status": "golden",
            "request": {"task": "task2", "text": "test"},
        }
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "cases.jsonl"
            path.write_text(json.dumps(value), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "unlabeled_seed"):
                load_cases(path)

    def test_quality_assessment_does_not_treat_seed_as_release_ready(self):
        summary = build_summary(
            [
                record("w1", "writing", 8.0, 100),
                record("w1", "writing", 9.0, 100),
                record("s1", "speaking", 6.5, 100),
                record("s1", "speaking", 6.5, 100),
            ]
        )
        assessment = build_quality_assessment(summary)
        self.assertEqual(assessment["repeatability_target"]["status"], "FAIL")
        self.assertEqual(assessment["release_decision"], "BLOCKED")


if __name__ == "__main__":
    unittest.main()
