"""Lazy CPU transcription without PyTorch."""

from __future__ import annotations

import threading
import math

from .config import Settings


class Transcriber:
    def __init__(self, settings: Settings) -> None:
        self.settings = settings
        self._model = None
        self._lock = threading.Lock()

    def _get_model(self):
        if self._model is None:
            with self._lock:
                if self._model is None:
                    from faster_whisper import WhisperModel

                    print(
                        "Loading faster-whisper "
                        f"{self.settings.whisper_model} "
                        f"({self.settings.whisper_device}/{self.settings.whisper_compute_type})"
                    )
                    self._model = WhisperModel(
                        self.settings.whisper_model,
                        device=self.settings.whisper_device,
                        compute_type=self.settings.whisper_compute_type,
                        cpu_threads=self.settings.whisper_cpu_threads,
                        download_root=str(self.settings.whisper_cache_path),
                    )
                    print("faster-whisper loaded")
        return self._model

    def transcribe(self, audio_path: str) -> dict:
        segments_iter, info = self._get_model().transcribe(
            audio_path,
            # Greedy decoding is substantially faster on CPU. IELTS responses
            # are scored from broad language evidence, so a five-way beam adds
            # latency without enough benefit to justify blocking each part.
            beam_size=max(1, self.settings.whisper_beam_size),
            vad_filter=True,
            language=self.settings.whisper_language or None,
            word_timestamps=True,
            condition_on_previous_text=False,
        )
        segments = list(segments_iter)
        text = " ".join(segment.text.strip() for segment in segments).strip()
        duration = segments[-1].end if segments else 0.0
        probabilities = [
            math.exp(min(0.0, float(segment.avg_logprob)))
            * (1.0 - float(segment.no_speech_prob or 0.0))
            for segment in segments
        ]
        asr_confidence = sum(probabilities) / len(probabilities) if probabilities else 0.0
        return {
            "text": text,
            "duration": float(duration),
            "language": info.language,
            "language_probability": float(info.language_probability or 0.0),
            "asr_confidence": max(0.0, min(1.0, asr_confidence)),
            "segments": [
                {
                    "start": float(segment.start),
                    "end": float(segment.end),
                    "text": segment.text.strip(),
                    "avg_logprob": float(segment.avg_logprob),
                    "no_speech_probability": float(segment.no_speech_prob or 0.0),
                    "words": [
                        {
                            "start": float(word.start),
                            "end": float(word.end),
                            "word": word.word.strip(),
                            "probability": float(word.probability),
                        }
                        for word in (segment.words or [])
                    ],
                }
                for segment in segments
            ],
        }

    def prewarm(self) -> None:
        """Load the model at service startup instead of delaying the first user."""
        self._get_model()
