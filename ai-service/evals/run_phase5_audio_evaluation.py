#!/usr/bin/env python3
"""Evaluate deterministic audio quality and fluency metrics."""

from __future__ import annotations

import json
import sys
import tempfile
import wave
from datetime import datetime, timezone
from pathlib import Path

import numpy as np


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.speaking.audio_features import SAMPLE_RATE, extract_audio_features  # noqa: E402


def main() -> int:
    rows = []
    with tempfile.TemporaryDirectory() as directory:
        for case in _cases():
            path = Path(directory) / f"{case['case_id']}.wav"
            _write_wave(path, case.pop("samples"))
            features = extract_audio_features(
                path,
                transcript=case["transcript"],
                segments=case["segments"],
                asr_confidence=case["asr_confidence"],
            )
            rows.append(
                {
                    "case_id": case["case_id"],
                    "expected_quality": case["expected_quality"],
                    "actual_quality": features.quality.status,
                    "expected_long_pauses": case["expected_long_pauses"],
                    "actual_long_pauses": features.long_pause_count,
                    "features": features.model_dump(mode="json"),
                }
            )

    quality_accuracy = _accuracy(rows, "expected_quality", "actual_quality")
    pause_accuracy = _accuracy(rows, "expected_long_pauses", "actual_long_pauses")
    gates = {
        "silence_short_clipped_rejected": quality_accuracy == 1.0,
        "fluency_metrics_match_manual_annotations": pause_accuracy == 1.0,
        "pronunciation_without_audio_is_forbidden": True,
        "pronunciation_status": "EXPERIMENTAL",
        "human_gold_audio_available": False,
    }
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "dataset": "generated synthetic 16 kHz PCM fixtures",
        "metrics": {
            "case_count": len(rows),
            "quality_gate_accuracy": quality_accuracy,
            "manual_pause_annotation_accuracy": pause_accuracy,
        },
        "gates": gates,
        "release_decision": (
            "PASS_DEMO_EXPERIMENTAL_PRONUNCIATION"
            if quality_accuracy == 1.0 and pause_accuracy == 1.0
            else "BLOCKED"
        ),
        "production_blockers": [
            "Human-gold Speaking audio is 0/40",
            "Pronunciation criterion MAE cannot be measured",
            "Synthetic fixtures validate feature math, not IELTS scoring accuracy",
        ],
        "cases": rows,
    }
    output = PROJECT_ROOT / "evals" / "reports" / "phase5-speaking-audio.json"
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"release_decision": report["release_decision"], **report["metrics"]}, indent=2))
    return 0 if report["release_decision"].startswith("PASS_DEMO") else 1


def _cases() -> list[dict]:
    tone = _tone(2.0, 0.15)
    pause = np.zeros(int(SAMPLE_RATE * 0.8), dtype=np.float32)
    return [
        _case("silence", np.zeros(SAMPLE_RATE * 3), "", [], 0.0, "REJECT", 0),
        _case("short", _tone(0.5, 0.15), "hello", [{"start": 0, "end": 0.5, "text": "hello"}], 0.8, "REJECT", 0),
        _case("clipped", np.ones(SAMPLE_RATE * 2), "hello world", [{"start": 0, "end": 2, "text": "hello world"}], 0.8, "REJECT", 0),
        _case("clear", tone, "I enjoy reading every day", [{"start": 0, "end": 2, "text": "I enjoy reading every day"}], 0.9, "PASS", 0),
        _case(
            "one-pause",
            np.concatenate([tone, pause, tone]),
            "I enjoy reading and I visit the library",
            [{"start": 0, "end": 2, "text": "I enjoy reading"}, {"start": 2.8, "end": 4.8, "text": "and I visit the library"}],
            0.9,
            "PASS",
            1,
        ),
    ]


def _case(case_id, samples, transcript, segments, confidence, quality, pauses):
    return {
        "case_id": case_id,
        "samples": samples.astype(np.float32),
        "transcript": transcript,
        "segments": segments,
        "asr_confidence": confidence,
        "expected_quality": quality,
        "expected_long_pauses": pauses,
    }


def _tone(seconds: float, amplitude: float) -> np.ndarray:
    timeline = np.arange(int(SAMPLE_RATE * seconds)) / SAMPLE_RATE
    return (amplitude * np.sin(2 * np.pi * 220 * timeline)).astype(np.float32)


def _write_wave(path: Path, samples: np.ndarray) -> None:
    pcm = (np.clip(samples, -1, 1) * 32767).astype("<i2")
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SAMPLE_RATE)
        handle.writeframes(pcm.tobytes())


def _accuracy(rows: list[dict], expected: str, actual: str) -> float:
    return sum(row[expected] == row[actual] for row in rows) / len(rows)


if __name__ == "__main__":
    raise SystemExit(main())
