"""Writing grading routes."""

from __future__ import annotations

from datetime import datetime

from flask import Blueprint, jsonify, request

from ..errors import ValidationError
from ..grading import GradingService
from ..writing.calibration import CALIBRATION_VERSION
from .common import error_payload, runtime


blueprint = Blueprint("writing", __name__)


@blueprint.post("/api/writing/evaluate")
def evaluate_writing():
    try:
        payload = request.get_json(silent=True) or {}
        task = str(payload.get("task") or "task1").lower()
        if task not in {"task1", "task2"}:
            raise ValidationError("task must be task1 or task2")
        essay = str(payload.get("text") or "").strip()
        if not essay:
            raise ValidationError("No text")
        question = str(payload.get("question") or "")
        try:
            word_count = int(payload.get("word_count") or len(essay.split()))
        except (TypeError, ValueError) as exc:
            raise ValidationError("word_count must be an integer") from exc
        if word_count < 0:
            raise ValidationError("word_count must not be negative")
        result = GradingService(runtime()).evaluate_writing(task, question, essay)
        evaluation = result.evaluation
        evaluation.update(
            {
                "timestamp": datetime.now().isoformat(),
                "task": task,
                "word_count": word_count,
                "method": "rag",
                "retrieved_examples": result.retrieved_examples,
                "llm_attempt_count": result.llm_attempt_count,
                "json_repaired": result.json_repaired,
                "calibration_version": CALIBRATION_VERSION,
            }
        )
        status_code = 200 if evaluation.get("status") == "COMPLETED" else 422
        return jsonify(evaluation), status_code
    except ValidationError as exc:
        return jsonify({"error": str(exc)}), 400
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status


@blueprint.post("/api/writing/feedback")
def generate_writing_feedback():
    """Generate coaching only after the learner explicitly requests it."""
    try:
        payload = request.get_json(silent=True) or {}
        submissions = payload.get("submissions")
        score = payload.get("score")
        if not isinstance(submissions, list) or not submissions:
            raise ValidationError("submissions must be a non-empty list")
        if not isinstance(score, dict):
            raise ValidationError("score must be an object")
        feedback = GradingService(runtime()).feedback(
            "writing",
            {"submissions": submissions},
            score,
        )
        return jsonify(feedback), 200
    except ValidationError as exc:
        return jsonify({"error": str(exc)}), 400
    except Exception as exc:
        payload, status = error_payload(exc)
        return jsonify(payload), status
