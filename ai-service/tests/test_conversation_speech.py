import base64
import io
import wave
from unittest.mock import Mock
import pytest
import requests

from ielts_ai.conversation.speech import ConversationSpeech, SpeechUnavailable, normalize_wav


def configure(monkeypatch):
    monkeypatch.setenv("CONVERSATION_TTS_PROVIDER", "gemini")
    monkeypatch.setenv("GEMINI_API_KEY", "test-not-a-real-key")
    monkeypatch.delenv("CONVERSATION_TTS_MODEL", raising=False)
    monkeypatch.delenv("CONVERSATION_TTS_VOICE", raising=False)


def test_gemini_audio_is_wrapped_as_wav_and_cached(monkeypatch):
    configure(monkeypatch)
    response = Mock()
    response.json.return_value = {"candidates": [{"content": {"parts": [{"inlineData": {
        "data": base64.b64encode(b"\x00\x00" * 2400).decode(), "mimeType": "audio/L16;codec=pcm;rate=24000"
    }}]}}]}
    post = Mock(return_value=response)
    monkeypatch.setattr("ielts_ai.conversation.speech.requests.post", post)
    service = ConversationSpeech()
    audio = service.synthesize("Hello, ready to practise?")
    assert audio.startswith(b"RIFF")
    with wave.open(io.BytesIO(audio)) as wav:
        assert wav.getframerate() == 24000
        assert wav.getnframes() == 2400
    assert service.synthesize("Hello, ready to practise?") == audio
    assert post.call_count == 1


@pytest.mark.parametrize("value", [None, "", " ", 42, "a" * 701])
def test_invalid_input_never_calls_provider(monkeypatch, value):
    post = Mock()
    monkeypatch.setattr("ielts_ai.conversation.speech.requests.post", post)
    with pytest.raises(ValueError):
        ConversationSpeech().synthesize(value)
    post.assert_not_called()


def test_busy_speech_fails_fast(monkeypatch):
    service = ConversationSpeech()
    service._slots.acquire()
    service._slots.acquire()
    try:
        with pytest.raises(SpeechUnavailable, match="busy"):
            service.synthesize("Hello.")
    finally:
        service._slots.release()
        service._slots.release()


def test_provider_failure_releases_slot_for_retry(monkeypatch):
    configure(monkeypatch)
    post = Mock(side_effect=requests.Timeout())
    monkeypatch.setattr("ielts_ai.conversation.speech.requests.post", post)
    service = ConversationSpeech()
    with pytest.raises(SpeechUnavailable):
        service.synthesize("Hello.")
    assert service._slots.acquire(blocking=False)
    service._slots.release()


def test_openai_requires_dedicated_tts_key_not_chatgpt_gateway_key(monkeypatch):
    monkeypatch.setenv("CONVERSATION_TTS_PROVIDER", "openai")
    monkeypatch.setenv("OPENAI_API_KEY", "gateway-only")
    monkeypatch.delenv("OPENAI_TTS_API_KEY", raising=False)
    with pytest.raises(SpeechUnavailable, match="key missing"):
        ConversationSpeech().synthesize("Hello.")


def test_wrong_audio_content_is_not_cached(monkeypatch):
    configure(monkeypatch)
    response = Mock()
    response.json.return_value = {"candidates": [{"content": {"parts": [{"inlineData": {
        "data": base64.b64encode(b"not audio").decode(), "mimeType": "text/plain"
    }}]}}]}
    monkeypatch.setattr("ielts_ai.conversation.speech.requests.post", Mock(return_value=response))
    service = ConversationSpeech()
    with pytest.raises(SpeechUnavailable):
        service.synthesize("Hello.")
    assert not service._cache


def test_openai_uses_only_dedicated_key_and_requested_shimmer_voice(monkeypatch):
    monkeypatch.setenv("CONVERSATION_TTS_PROVIDER", "openai")
    monkeypatch.setenv("CONVERSATION_TTS_MODEL", "gpt-4o-mini-tts")
    monkeypatch.setenv("CONVERSATION_TTS_VOICE", "shimmer")
    monkeypatch.setenv("OPENAI_TTS_API_KEY", "dedicated-speech")
    monkeypatch.setenv("OPENAI_API_KEY", "router-chat-key")
    monkeypatch.setenv("OPENAI_TTS_BASE_URL", "https://api.openai.com/v1")
    output = io.BytesIO()
    with wave.open(output, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(24000)
        wav.writeframes(b"\x00\x00" * 2400)
    response = Mock(content=output.getvalue())
    post = Mock(return_value=response)
    monkeypatch.setattr("ielts_ai.conversation.speech.requests.post", post)
    assert ConversationSpeech().synthesize("Hello.").startswith(b"RIFF")
    args, kwargs = post.call_args
    assert args[0] == "https://api.openai.com/v1/audio/speech"
    assert kwargs["headers"]["Authorization"] == "Bearer dedicated-speech"
    assert kwargs["json"]["voice"] == "shimmer"
    assert kwargs["json"]["model"] == "gpt-4o-mini-tts"
    assert "router-chat-key" not in str(kwargs)


def test_streaming_wav_header_is_normalized_without_large_allocation():
    output = io.BytesIO()
    with wave.open(output, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(24000)
        wav.writeframes(b"\x01\x00" * 2400)
    streaming = bytearray(output.getvalue())
    streaming[4:8] = (0xFFFFFFFF).to_bytes(4, "little")
    streaming[40:44] = (0xFFFFFFFF).to_bytes(4, "little")
    normalized = normalize_wav(bytes(streaming))
    with wave.open(io.BytesIO(normalized)) as wav:
        assert wav.getnframes() == 2400
        assert len(wav.readframes(2400)) == 4800
