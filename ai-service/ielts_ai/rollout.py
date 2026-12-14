"""Deterministic shadow/canary routing and lightweight operational metrics."""

from __future__ import annotations

import hashlib
import math
import threading
from collections import Counter
from dataclasses import dataclass
from statistics import mean


@dataclass(frozen=True)
class RolloutDecision:
    serve: str
    run_new_pipeline: bool
    shadow_only: bool


class RolloutPolicy:
    VALID_MODES = {"legacy", "shadow", "canary", "new"}

    def __init__(self, mode: str, canary_percentage: int) -> None:
        if mode not in self.VALID_MODES:
            raise ValueError(f"Invalid rollout mode: {mode}")
        if not 0 <= canary_percentage <= 100:
            raise ValueError("canary_percentage must be between 0 and 100")
        self.mode = mode
        self.canary_percentage = canary_percentage

    def decide(self, stable_key: str) -> RolloutDecision:
        if self.mode == "legacy":
            return RolloutDecision("legacy", False, False)
        if self.mode == "shadow":
            return RolloutDecision("legacy", True, True)
        if self.mode == "new":
            return RolloutDecision("new", True, False)
        bucket = int(hashlib.sha256(stable_key.encode("utf-8")).hexdigest()[:8], 16) % 100
        use_new = bucket < self.canary_percentage
        return RolloutDecision("new" if use_new else "legacy", use_new, False)


class OperationalMetrics:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._latencies: list[float] = []
        self._score_deltas: list[float] = []
        self._counters: Counter[str] = Counter()

    def record(
        self,
        *,
        latency_ms: float,
        success: bool,
        reviewer_performed: bool = False,
        legacy_band: float | None = None,
        new_band: float | None = None,
    ) -> None:
        with self._lock:
            self._latencies.append(max(0.0, latency_ms))
            self._counters["total"] += 1
            self._counters["success" if success else "error"] += 1
            if reviewer_performed:
                self._counters["reviewer"] += 1
            if legacy_band is not None and new_band is not None:
                self._score_deltas.append(abs(new_band - legacy_band))

    def snapshot(self) -> dict:
        with self._lock:
            total = self._counters["total"]
            latencies = sorted(self._latencies)
            return {
                "submissionCount": total,
                "errorRate": self._counters["error"] / total if total else 0.0,
                "reviewerRate": self._counters["reviewer"] / total if total else 0.0,
                "latencyP50Ms": _percentile(latencies, 0.50),
                "latencyP95Ms": _percentile(latencies, 0.95),
                "meanAbsoluteScoreDelta": mean(self._score_deltas) if self._score_deltas else None,
                "scoreDeltaSampleCount": len(self._score_deltas),
            }

    def alerts(self) -> list[str]:
        snapshot = self.snapshot()
        alerts = []
        if snapshot["submissionCount"] >= 20 and snapshot["errorRate"] >= 0.01:
            alerts.append("HIGH_ERROR_RATE")
        if snapshot["submissionCount"] >= 20 and snapshot["reviewerRate"] > 0.30:
            alerts.append("HIGH_REVIEWER_RATE")
        if snapshot["latencyP95Ms"] > 120_000:
            alerts.append("HIGH_LATENCY")
        if (
            snapshot["scoreDeltaSampleCount"] >= 20
            and snapshot["meanAbsoluteScoreDelta"] is not None
            and snapshot["meanAbsoluteScoreDelta"] > 1.0
        ):
            alerts.append("SCORE_DRIFT")
        return alerts


def _percentile(values: list[float], probability: float) -> float:
    if not values:
        return 0.0
    index = max(0, math.ceil(probability * len(values)) - 1)
    return values[index]
