"""Deterministic audio quality, VAD and fluency feature extraction."""

from __future__ import annotations

import math
import re
import wave
from pathlib import Path
from statistics import mean
from typing import Iterable

import numpy as np

from .schemas import AudioFeatures, AudioQuality


SAMPLE_RATE = 16_000
FRAME_SECONDS = 0.03
LONG_PAUSE_SECONDS = 0.6
FEATURE_VERSION = "2026-10-21.1"


class AudioDecodeError(ValueError):
    """Raised when an uploaded audio file cannot be decoded safely."""


def extract_audio_features(
    audio_path: str | Path,
    *,
    transcript: str,
    segments: Iterable[dict],
    asr_confidence: float,
    pronunciation_max_analysis_seconds: float | None = 32.0,
) -> AudioFeatures:
    samples = decode_mono_pcm(audio_path)
    if samples.size == 0:
        raise AudioDecodeError("Decoded audio contains no samples")

    duration = samples.size / SAMPLE_RATE
    frame_size = max(1, int(SAMPLE_RATE * FRAME_SECONDS))
    frame_rms = _frame_rms(samples, frame_size)
    noise_floor = float(np.percentile(frame_rms, 20)) if frame_rms.size else 0.0
    peak_frame_rms = float(frame_rms.max()) if frame_rms.size else 0.0
    if peak_frame_rms < 0.003:
        speech_mask = np.zeros(frame_rms.shape, dtype=bool)
    else:
        voice_threshold = min(max(0.008, noise_floor * 2.5), peak_frame_rms * 0.5)
        speech_mask = frame_rms >= voice_threshold
    speech_duration = float(speech_mask.sum() * FRAME_SECONDS)
    speech_duration = min(duration, speech_duration)
    silence_ratio = 1.0 - speech_duration / duration if duration else 1.0
    clipping_ratio = float(np.mean(np.abs(samples) >= 0.995))
    rms_level = float(np.sqrt(np.mean(np.square(samples))))
    signal_rms = float(mean(frame_rms[speech_mask])) if speech_mask.any() else 0.0
    noise_rms = max(noise_floor, 1e-6)
    snr_proxy = 20.0 * math.log10(max(signal_rms, noise_rms) / noise_rms)

    quality = _quality_gate(
        duration=duration,
        speech_duration=speech_duration,
        silence_ratio=silence_ratio,
        clipping_ratio=clipping_ratio,
        rms_level=rms_level,
    )
    words = re.findall(r"[A-Za-z]+(?:'[A-Za-z]+)?", transcript.lower())
    segment_values = list(segments)
    long_pauses = _long_pause_count(segment_values)
    runs = _speech_run_word_counts(segment_values)
    filled_pauses = len(re.findall(r"\b(?:um+|uh+|erm+|hmm+)\b", transcript.lower()))
    repetitions = sum(left == right for left, right in zip(words, words[1:]))
    self_corrections = len(
        re.findall(r"\b(?:i mean|sorry|rather|let me rephrase)\b", transcript.lower())
    )
    speech_minutes = speech_duration / 60.0
    audio_minutes = duration / 60.0
    pronunciation_analysis = None
    if quality.status != "REJECT":
        from .pronunciation import analyze_pronunciation
        pronunciation_analysis = analyze_pronunciation(
            samples,
            SAMPLE_RATE,
            segment_values,
            max_phoneme_seconds=pronunciation_max_analysis_seconds,
        )
    return AudioFeatures(
        sample_rate=SAMPLE_RATE,
        audio_duration_seconds=round(duration, 3),
        speech_duration_seconds=round(speech_duration, 3),
        words_per_minute=round(len(words) / audio_minutes, 3) if audio_minutes else 0.0,
        articulation_rate=round(len(words) / speech_minutes, 3) if speech_minutes else 0.0,
        pause_ratio=round(max(0.0, min(1.0, silence_ratio)), 4),
        long_pause_count=long_pauses,
        filled_pause_count=filled_pauses,
        repetition_count=repetitions,
        self_correction_count=self_corrections,
        mean_run_length_words=round(mean(runs), 3) if runs else 0.0,
        asr_confidence=max(0.0, min(1.0, asr_confidence)),
        # Legacy field: transcription confidence only, NOT a pronunciation score.
        # Pauses belong to fluency; multiplying by silence penalizes them twice.
        intelligibility_proxy=max(0.0, min(1.0, asr_confidence)),
        rms_level=round(rms_level, 6),
        clipping_ratio=round(clipping_ratio, 6),
        snr_proxy_db=round(snr_proxy, 3),
        quality=quality,
        pronunciation_analysis=pronunciation_analysis,
    )


def decode_mono_pcm(audio_path: str | Path) -> np.ndarray:
    path = Path(audio_path)
    if not path.exists() or path.stat().st_size == 0:
        raise AudioDecodeError("Audio file is missing or empty")
    if path.suffix.lower() == ".wav":
        return _decode_wave(path)
    try:
        import av
        from av.audio.resampler import AudioResampler

        chunks: list[np.ndarray] = []
        with av.open(str(path)) as container:
            audio_streams = [stream for stream in container.streams if stream.type == "audio"]
            if not audio_streams:
                raise AudioDecodeError("File does not contain an audio stream")
            resampler = AudioResampler(format="s16", layout="mono", rate=SAMPLE_RATE)
            for frame in container.decode(audio_streams[0]):
                converted = resampler.resample(frame)
                for output in converted if isinstance(converted, list) else [converted]:
                    if output is not None:
                        chunks.append(output.to_ndarray().reshape(-1).astype(np.float32))
        if not chunks:
            raise AudioDecodeError("Audio decoder returned no frames")
        return np.concatenate(chunks) / 32768.0
    except AudioDecodeError:
        raise
    except Exception as exc:
        raise AudioDecodeError(f"Unable to decode audio: {exc}") from exc


def _decode_wave(path: Path) -> np.ndarray:
    try:
        with wave.open(str(path), "rb") as handle:
            channels = handle.getnchannels()
            sample_width = handle.getsampwidth()
            source_rate = handle.getframerate()
            frames = handle.readframes(handle.getnframes())
    except (wave.Error, OSError) as exc:
        raise AudioDecodeError(f"Invalid WAV audio: {exc}") from exc
    if sample_width != 2:
        raise AudioDecodeError("WAV input must use 16-bit PCM")
    samples = np.frombuffer(frames, dtype="<i2").astype(np.float32) / 32768.0
    if channels > 1:
        samples = samples.reshape(-1, channels).mean(axis=1)
    if source_rate != SAMPLE_RATE and samples.size:
        source_positions = np.arange(samples.size)
        target_size = max(1, int(samples.size * SAMPLE_RATE / source_rate))
        target_positions = np.linspace(0, samples.size - 1, target_size)
        samples = np.interp(target_positions, source_positions, samples).astype(np.float32)
    return samples


def _frame_rms(samples: np.ndarray, frame_size: int) -> np.ndarray:
    padding = (-samples.size) % frame_size
    if padding:
        samples = np.pad(samples, (0, padding))
    frames = samples.reshape(-1, frame_size)
    return np.sqrt(np.mean(np.square(frames), axis=1))


def _quality_gate(**values: float) -> AudioQuality:
    reasons: list[str] = []
    if values["duration"] < 1.5:
        reasons.append("AUDIO_TOO_SHORT")
    if values["rms_level"] < 0.003:
        reasons.append("AUDIO_TOO_QUIET")
    if values["speech_duration"] < 1.0 or values["silence_ratio"] > 0.95:
        reasons.append("NO_SPEECH_DETECTED")
    if values["clipping_ratio"] > 0.10:
        reasons.append("SEVERE_CLIPPING")
    return AudioQuality(
        status="REJECT" if reasons else "PASS",
        reason_codes=reasons,
    )


def _long_pause_count(segments: list[dict]) -> int:
    ordered = sorted(segments, key=lambda item: float(item.get("start") or 0.0))
    return sum(
        float(current.get("start") or 0.0) - float(previous.get("end") or 0.0)
        >= LONG_PAUSE_SECONDS
        for previous, current in zip(ordered, ordered[1:])
    )


def _speech_run_word_counts(segments: list[dict]) -> list[int]:
    return [
        len(re.findall(r"[A-Za-z]+(?:'[A-Za-z]+)?", str(item.get("text") or "")))
        for item in segments
        if str(item.get("text") or "").strip()
    ]
