import tempfile
import unittest
import wave
from pathlib import Path
from unittest.mock import patch

import numpy as np

from ielts_ai.speaking.audio_features import SAMPLE_RATE, extract_audio_features


class AudioFeatureTests(unittest.TestCase):
    def test_silence_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "silence.wav"
            self._write_wave(path, np.zeros(SAMPLE_RATE * 3, dtype=np.float32))
            features = extract_audio_features(
                path,
                transcript="",
                segments=[],
                asr_confidence=0.0,
            )
        self.assertEqual(features.quality.status, "REJECT")
        self.assertIn("NO_SPEECH_DETECTED", features.quality.reason_codes)

    def test_speech_and_pause_metrics_match_synthetic_annotation(self):
        tone = self._tone(1.0)
        silence = np.zeros(int(SAMPLE_RATE * 0.9), dtype=np.float32)
        samples = np.concatenate([tone, silence, tone])
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "speech.wav"
            self._write_wave(path, samples)
            with patch(
                "ielts_ai.speaking.pronunciation.analyze_pronunciation",
                return_value={"status": "EXPERIMENTAL"},
            ):
                features = extract_audio_features(
                    path,
                    transcript="I enjoy reading books and I read every day",
                    segments=[
                        {"start": 0.0, "end": 1.0, "text": "I enjoy reading books"},
                        {"start": 1.9, "end": 2.9, "text": "and I read every day"},
                    ],
                    asr_confidence=0.9,
                )
        self.assertEqual(features.quality.status, "PASS")
        self.assertEqual(features.long_pause_count, 1)
        self.assertAlmostEqual(features.audio_duration_seconds, 2.9, places=1)
        self.assertAlmostEqual(features.pause_ratio, 0.31, delta=0.08)
        self.assertEqual(features.sample_rate, SAMPLE_RATE)
        self.assertAlmostEqual(features.intelligibility_proxy, 0.9)

    @staticmethod
    def _tone(seconds: float) -> np.ndarray:
        timeline = np.arange(int(SAMPLE_RATE * seconds)) / SAMPLE_RATE
        return (0.15 * np.sin(2 * np.pi * 220 * timeline)).astype(np.float32)

    @staticmethod
    def _write_wave(path: Path, samples: np.ndarray) -> None:
        pcm = (np.clip(samples, -1, 1) * 32767).astype("<i2")
        with wave.open(str(path), "wb") as handle:
            handle.setnchannels(1)
            handle.setsampwidth(2)
            handle.setframerate(SAMPLE_RATE)
            handle.writeframes(pcm.tobytes())


if __name__ == "__main__":
    unittest.main()
