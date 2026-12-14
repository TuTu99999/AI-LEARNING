"""Bounded, private TTS for server-selected bot replies. Keys never reach Android."""
import base64
import io
import json
import os
import threading
import time
import wave
from collections import OrderedDict

import requests


class SpeechUnavailable(RuntimeError):
    pass


class ConversationSpeech:
    def __init__(self):
        self._cache = OrderedDict()
        self._lock = threading.Lock()
        self._slots = threading.BoundedSemaphore(2)
        self._size = 0

    def synthesize(self, text):
        if not isinstance(text, str) or not text.strip() or len(text) > 700:
            raise ValueError("Speech text must contain 1 to 700 characters")
        provider = os.getenv("CONVERSATION_TTS_PROVIDER", "gemini")
        model = os.getenv("CONVERSATION_TTS_MODEL", "gemini-2.5-flash-preview-tts" if provider == "gemini" else "gpt-4o-mini-tts")
        voice = os.getenv("CONVERSATION_TTS_VOICE", "Aoede" if provider == "gemini" else "shimmer")
        key = (provider, model, voice, text)
        now = time.monotonic()
        with self._lock:
            cached = self._cache.get(key)
            if cached and now - cached[0] < 1800:
                self._cache.move_to_end(key)
                return cached[1]
        if not self._slots.acquire(blocking=False):
            raise SpeechUnavailable("Speech service busy")
        try:
            audio = self._generate(provider, model, voice, text)
            if not audio.startswith(b"RIFF") or len(audio) > 2 * 1024 * 1024:
                raise SpeechUnavailable("Invalid speech audio")
            audio = normalize_wav(audio)
            with self._lock:
                previous = self._cache.pop(key, None)
                self._size -= len(previous[1]) if previous else 0
                self._cache[key] = (now, audio)
                self._size += len(audio)
                while self._size > 8 * 1024 * 1024:
                    _, removed = self._cache.popitem(last=False)
                    self._size -= len(removed[1])
            return audio
        except (requests.RequestException, KeyError, TypeError, IndexError, ValueError) as error:
            raise SpeechUnavailable("Speech provider unavailable") from error
        finally:
            self._slots.release()

    def _generate(self, provider, model, voice, text):
        style = (
            "A cute, gentle floating mascot who is an encouraging English conversation buddy for adults. "
            "Bright, soft, lightly playful and smiling. A touch of delighted curiosity, gentle natural rises "
            "and falls, relaxed pace. Clear natural American English. No baby talk, squeaky cartoon pitch, "
            "exaggerated acting, breathy whispering, laughter, music or sound effects. Read exactly the transcript."
        )
        if provider == "gemini":
            api_key = os.getenv("GEMINI_TTS_API_KEY") or os.getenv("GEMINI_API_KEY")
            if not api_key:
                raise SpeechUnavailable("Speech key missing")
            response = requests.post(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
                headers={"x-goog-api-key": api_key},
                json={"contents": [{"parts": [{"text": style + "\nTranscript: " + json.dumps(text)}]}],
                      "generationConfig": {"responseModalities": ["AUDIO"],
                          "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": voice}}}}},
                timeout=(3, 12))
            response.raise_for_status()
            parts = response.json()["candidates"][0]["content"]["parts"]
            inline = next((part["inlineData"] for part in parts if "inlineData" in part), None)
            if inline is None:
                raise SpeechUnavailable("No speech audio")
            raw = base64.b64decode(inline["data"], validate=True)
            if raw.startswith(b"RIFF"):
                return raw
            mime = inline.get("mimeType", "")
            if not mime.startswith("audio/L16") and not mime.startswith("audio/l16"):
                raise SpeechUnavailable("Unexpected speech format")
            output = io.BytesIO()
            with wave.open(output, "wb") as handle:
                handle.setnchannels(1)
                handle.setsampwidth(2)
                handle.setframerate(24000)
                handle.writeframes(raw)
            return output.getvalue()
        if provider == "openai":
            api_key = os.getenv("OPENAI_TTS_API_KEY")
            if not api_key:
                raise SpeechUnavailable("Dedicated OpenAI speech key missing")
            response = requests.post(os.getenv("OPENAI_TTS_BASE_URL", "https://api.openai.com/v1").rstrip("/") + "/audio/speech",
                headers={"Authorization": "Bearer " + api_key},
                json={"model": model, "voice": voice, "input": text, "instructions": style, "response_format": "wav"},
                timeout=(3, 12))
            response.raise_for_status()
            return response.content
        raise SpeechUnavailable("Unsupported speech provider")


def normalize_wav(audio):
    """Speech APIs may send streaming WAV sizes; return a finite header for mobile playback."""
    try:
        with wave.open(io.BytesIO(audio), "rb") as source:
            channels, width, rate = source.getnchannels(), source.getsampwidth(), source.getframerate()
            if channels not in (1, 2) or width != 2 or rate not in (16000, 22050, 24000, 44100, 48000):
                raise SpeechUnavailable("Unsupported speech audio format")
            frames = source.readframes(len(audio) // (channels * width))
        if not frames or len(frames) % (channels * width):
            raise SpeechUnavailable("Empty or incomplete speech audio")
        output = io.BytesIO()
        with wave.open(output, "wb") as target:
            target.setnchannels(channels)
            target.setsampwidth(width)
            target.setframerate(rate)
            target.writeframes(frames)
        return output.getvalue()
    except (wave.Error, EOFError) as error:
        raise SpeechUnavailable("Invalid WAV audio") from error


speech = ConversationSpeech()
