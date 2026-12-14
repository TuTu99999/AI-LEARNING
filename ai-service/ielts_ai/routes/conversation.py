"""Loopback-only voice conversation API. Auth and ownership remain in Java."""
import os
import tempfile
from pathlib import Path
from time import perf_counter

import numpy as np
from flask import Blueprint, jsonify, request, Response
from ..conversation.speech import speech, SpeechUnavailable
from pydantic import ValidationError as SchemaError
from ..conversation.catalog import SCENARIOS, LEVELS, VERSION
from ..conversation.service import evaluate
from ..errors import ValidationError, ModelResponseError
from ..speaking.audio_features import SAMPLE_RATE, AudioDecodeError
from .common import runtime

blueprint = Blueprint("conversation", __name__, url_prefix="/internal/conversation")


def decode_clip(path):
    """Stop decoding at the time limit, including compressed clips with misleading metadata."""
    import av
    from av.audio.resampler import AudioResampler
    pieces = []
    count = 0
    try:
        with av.open(path) as container:
            streams = [stream for stream in container.streams if stream.type == "audio"]
            if not streams:
                raise AudioDecodeError("No audio stream")
            resampler = AudioResampler(format="s16", layout="mono", rate=SAMPLE_RATE)
            for frame in container.decode(streams[0]):
                for output in resampler.resample(frame):
                    chunk = output.to_ndarray().reshape(-1).astype(np.float32) / 32768.0
                    count += chunk.size
                    if count > 60 * SAMPLE_RATE:
                        raise AudioDecodeError("Audio exceeds 60 seconds")
                    pieces.append(chunk)
    except Exception as error:
        raise AudioDecodeError("Invalid or oversized audio") from error
    if not pieces:
        raise AudioDecodeError("No decoded samples")
    return np.concatenate(pieces)


@blueprint.before_request
def protect():
    if request.remote_addr not in {"127.0.0.1", "::1"}:
        return jsonify(error="Internal API"), 403
    if request.content_length and request.content_length > 10 * 1024 * 1024:
        return jsonify(error="Audio or payload too large"), 413


@blueprint.get("/catalog")
def catalog():
    return jsonify(scenarios=SCENARIOS, levels=list(LEVELS), version=VERSION)


@blueprint.post("/respond")
def respond():
    start = perf_counter()
    try:
        if len(request.get_data()) > 50000:
            raise ValidationError("Conversation context too large")
        value = evaluate(getattr(runtime(), "conversation_llm", runtime().llm), request.get_json() or {})
        return jsonify(**value, timings_ms={"llm": round((perf_counter() - start) * 1000, 2)})
    except (ValidationError, SchemaError) as error:
        return jsonify(error=str(error)), 400
    except Exception:
        return jsonify(error="AI response unavailable. Please retry this turn."), 502


@blueprint.post("/speech")
def create_speech():
    if request.content_length and request.content_length > 4096:
        return jsonify(error="Speech payload too large"), 413
    try:
        value = request.get_json(silent=True) or {}
        if not isinstance(value, dict):
            return jsonify(error="Invalid speech request"), 400
        audio = speech.synthesize(value.get("text"))
        return Response(audio, mimetype="audio/wav", headers={"Cache-Control": "no-store"})
    except ValueError:
        return jsonify(error="Invalid speech text"), 400
    except SpeechUnavailable:
        return jsonify(error="Speech unavailable; use device voice"), 503


@blueprint.post("/transcribe")
def transcribe():
    audio = request.files.get("audio")
    if audio is None:
        return jsonify(error="Missing audio"), 400
    path = None
    started = perf_counter()
    try:
        with tempfile.NamedTemporaryFile(suffix=Path(audio.filename or "clip.m4a").suffix[:8], delete=False) as handle:
            path = handle.name
            # Bound the actual stream too, independent of Content-Length.
            chunk = audio.stream.read(8 * 1024 * 1024 + 1)
            if len(chunk) > 8 * 1024 * 1024:
                return jsonify(error="Audio too large"), 413
            handle.write(chunk)
        samples = decode_clip(path)
        duration = samples.size / SAMPLE_RATE
        if not .5 <= duration <= 60:
            return jsonify(error="Please record between 0.5 and 60 seconds."), 422
        if float(np.sqrt(np.mean(samples ** 2))) < .003:
            return jsonify(error="No audible speech. Please record again."), 422
        result = runtime().transcriber.transcribe(path)
        if not result["text"].strip() or result["asr_confidence"] < .15:
            return jsonify(error="Speech was not clear enough. Please try again."), 422
        return jsonify(text=result["text"], duration=duration, asr_confidence=result["asr_confidence"],
                       timings_ms={"asr": round((perf_counter() - started) * 1000, 2)})
    except (AudioDecodeError, ValueError):
        return jsonify(error="Audio cannot be decoded. Please record again."), 422
    except Exception:
        return jsonify(error="Speech recognition unavailable. Please retry."), 502
    finally:
        if path:
            os.unlink(path)
