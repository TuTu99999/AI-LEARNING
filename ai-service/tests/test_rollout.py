import unittest

from ielts_ai.rollout import OperationalMetrics, RolloutPolicy


class RolloutTests(unittest.TestCase):
    def test_shadow_runs_new_but_serves_legacy(self):
        decision = RolloutPolicy("shadow", 0).decide("user-1")
        self.assertEqual(decision.serve, "legacy")
        self.assertTrue(decision.run_new_pipeline)
        self.assertTrue(decision.shadow_only)

    def test_canary_assignment_is_stable(self):
        policy = RolloutPolicy("canary", 25)
        self.assertEqual(policy.decide("attempt-42"), policy.decide("attempt-42"))

    def test_monitoring_emits_drift_and_error_alerts(self):
        metrics = OperationalMetrics()
        for _ in range(20):
            metrics.record(
                latency_ms=1_000,
                success=False,
                reviewer_performed=True,
                legacy_band=5.0,
                new_band=7.0,
            )
        self.assertIn("HIGH_ERROR_RATE", metrics.alerts())
        self.assertIn("HIGH_REVIEWER_RATE", metrics.alerts())
        self.assertIn("SCORE_DRIFT", metrics.alerts())


if __name__ == "__main__":
    unittest.main()
