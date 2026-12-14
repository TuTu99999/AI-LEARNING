"""Speaking transcription, question retrieval and grading routes."""

from __future__ import annotations

import os
import tempfile
from datetime import datetime
from pathlib import Path
from time import perf_counter

from flask import Blueprint, jsonify, request

from ..errors import ValidationError
from ..grading import GradingService
from ..speaking.audio_features import AudioDecodeError, FEATURE_VERSION, extract_audio_features
from .common import error_payload, runtime


blueprint = Blueprint("speaking", __name__)


def _normalize_responses(values) -> list[dict]:
    if not isinstance(values, list) or not values:
        raise ValidationError("responses must be a non-empty array")
    normalized = []
    for value in values:
        if not isinstance(value, dict):
            raise ValidationError("Each responses item must be an object")
        item = dict(value or {})
        text = str(item.get("text") or "").strip()
        if not text:
            for alias in ("transcript", "content", "answer", "message"):
                if str(item.get(alias) or "").strip():
                    text = str(item[alias]).strip()
                    break
            nested = item.get("data") if isinstance(item.get("data"), dict) else {}
            if not text:
                for alias in ("text", "transcript", "content"):
                    if str(nested.get(alias) or "").strip():
                        text = str(nested[alias]).strip()
                        break
        # The public route accepts legacy aliases and transcription payloads,
        # but the pipeline schema is intentionally strict. Normalize at this
        # boundary instead of leaking aliases/transport metadata downstream.
        canonical = {
            key: item[key]
            for key in ("part", "question", "duration", "audio_features")
            if key in item
        }
        canonical["text"] = text
        normalized.append(canonical)
    if not any(str(item.get("text") or "").strip() for item in normalized):
        raise ValidationError(
            "No valid response text; use responses[].text or answer/transcript alias"
        )
    return normalized


@blueprint.get("/api/speaking/questions/search")
def search_questions():
    query = (request.args.get("q") or "").strip()
    if not query:
        return jsonify({"success": False, "error": "Missing required query parameter 'q'"}), 400
    part = (request.args.get("part") or "").strip().lower() or None
    topic = (request.args.get("topic") or "").strip().lower() or None
    if part and part not in {"part1", "part2", "part3"}:
        return jsonify({"success": False, "error": "Invalid Speaking part"}), 400
    try:
        k = int(request.args.get("k", 10))
    except ValueError:
        return jsonify({"success": False, "error": "k must be an integer"}), 400

    filters = {key: value for key, value in {"part": part, "topic_id": topic}.items() if value}
    matches = runtime().question_store.search(query, k=k, filters=filters or None)
    results = [
        {
            "id": match["example"]["id"],
            "question": match["example"]["question"],
            "metadata": match["metadata"],
            "similarity": match["score"],
        }
        for match in matches
    ]
    return jsonify(
        {
            "success": True,
            "query": query,
            "filters": {"part": part, "topic": topic},
            "count": len(results),
            "bank_version": runtime().question_bank_version,
            "results": results,
        }
    )


@blueprint.post("/api/speaking/transcribe")
def transcribe_audio():
    request_started = perf_counter()
    audio = request.files.get("audio")
    if audio is None:
        return jsonify({"error": "No audio file"}), 400
    suffix = Path(audio.filename or "audio.webm").suffix or ".webm"
    temp_path = None
    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as handle:
            audio.save(handle.name)
            temp_path = handle.name
        transcription_started = perf_counter()
        result = runtime().transcriber.transcribe(temp_path)
        transcribed_at = perf_counter()
        features = extract_audio_features(
            temp_path,
            transcript=result["text"],
            segments=result["segments"],
            asr_confidence=result["asr_confidence"],
            pronunciation_max_analysis_seconds=(
                runtime().settings.pronunciation_max_analysis_seconds
            ),
        )
        analyzed_at = perf_counter()
        try:
            question_index = int(request.form.get("question_index", 0))
        except ValueError as exc:
            raise ValidationError("question_index must be an integer") from exc
        payload = {
            **result,
            "part": request.form.get("part", "part1"),
            "question_index": question_index,
            "word_count": len(result["text"].split()),
            "audio_features": features.model_dump(mode="json"),
            "audio_feature_version": FEATURE_VERSION,
            "timings_ms": {
                "transcription": round((transcribed_at - transcription_started) * 1_000, 2),
                "audio_analysis": round((analyzed_at - transcribed_at) * 1_000, 2),
                "request_total": round((analyzed_at - request_started) * 1_000, 2),
            },
        }
        if features.quality.status == "REJECT":
            return jsonify(payload), 422
        return jsonify(payload)
    except (ValidationError, AudioDecodeError) as exc:
        return jsonify({"error": str(exc)}), 400
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status
    finally:
        if temp_path and os.path.exists(temp_path):
            os.unlink(temp_path)


@blueprint.post("/api/speaking/evaluate")
def evaluate_speaking():
    try:
        payload = request.get_json(silent=True) or {}
        responses = _normalize_responses(payload.get("responses"))
        evaluate_type = payload.get("evaluate_type", "full")
        part = payload.get("part")
        if evaluate_type not in {"full", "single_part"}:
            raise ValidationError("evaluate_type must be full or single_part")
        if part is not None and part not in {"part1", "part2", "part3"}:
            raise ValidationError("part must be part1, part2 or part3")
        if evaluate_type == "single_part" and part is None:
            raise ValidationError("part is required for single_part evaluation")
        for response_item in responses:
            if evaluate_type == "single_part":
                response_item.setdefault("part", part)
            elif response_item.get("part") not in {"part1", "part2", "part3"}:
                raise ValidationError("Each full-test response must declare part1, part2 or part3")
        result = GradingService(runtime()).evaluate_speaking(
            responses,
            evaluate_type,
            part,
        )
        evaluation = result.evaluation
        evaluation.update(
            {
                "timestamp": datetime.now().isoformat(),
                "evaluate_type": evaluate_type,
                "method": "rag",
                "retrieved_examples": result.retrieved_examples,
                "retrieved_topics": result.retrieved_topics,
                "llm_attempt_count": result.llm_attempt_count,
                "json_repaired": result.json_repaired,
            }
        )
        if part:
            evaluation["part"] = part
        return jsonify(evaluation), 422 if evaluation.get("status") == "REJECTED" else 200
    except ValidationError as exc:
        return jsonify({"error": str(exc)}), 400
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status
