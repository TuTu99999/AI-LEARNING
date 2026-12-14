"""Catch decoder dependency incompatibilities before accepting audio uploads."""
import wave

import numpy as np

from faster_whisper.audio import decode_audio


def test_whisper_decodes_uploaded_wav(tmp_path):
    audio = tmp_path / "recording.wav"
    samples = (np.sin(np.arange(1600) * 2 * np.pi * 440 / 16000) * 1000).astype("<i2")
    with wave.open(str(audio), "wb") as stream:
        stream.setnchannels(1)
        stream.setsampwidth(2)
        stream.setframerate(16000)
        stream.writeframes(samples.tobytes())
    decoded = decode_audio(str(audio), sampling_rate=16000)
    assert decoded.shape == (1600,)
    assert np.isfinite(decoded).all()
    assert np.max(np.abs(decoded)) > 0
