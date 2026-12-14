"""Persistent asynchronous evaluation job API."""

from __future__ import annotations

from flask import Blueprint, current_app, jsonify, request

from ..orchestrator import QueueCapacityError


blueprint = Blueprint("evaluation_jobs", __name__)


def _orchestrator():
    return current_app.extensions["evaluation_orchestrator"]


@blueprint.post("/api/evaluations/<skill>")
def create_job(skill: str):
    payload = request.get_json(silent=True) or {}
    request_id = str(payload.pop("requestId", "")).strip()
    idempotency_key = str(payload.pop("idempotencyKey", "")).strip()
    if not request_id or not idempotency_key:
        return jsonify({"error": "requestId and idempotencyKey are required"}), 400
    try:
        job, created = _orchestrator().submit(
            skill=skill,
            request_id=request_id,
            idempotency_key=idempotency_key,
            payload=payload,
        )
        return jsonify(job), 202 if created else 200
    except (ValueError, QueueCapacityError) as exc:
        return jsonify({"error": str(exc)}), 429 if isinstance(exc, QueueCapacityError) else 400


@blueprint.get("/api/evaluations/<job_id>")
def get_job(job_id: str):
    try:
        return jsonify(_orchestrator().store.get(job_id).public_dict())
    except KeyError:
        return jsonify({"error": "Evaluation job not found"}), 404


@blueprint.post("/api/evaluations/<job_id>/cancel")
def cancel_job(job_id: str):
    try:
        return jsonify(_orchestrator().store.cancel(job_id).public_dict())
    except KeyError:
        return jsonify({"error": "Evaluation job not found"}), 404


@blueprint.post("/api/evaluations/<job_id>/feedback")
def request_feedback(job_id: str):
    try:
        return jsonify(_orchestrator().request_feedback(job_id)), 202
    except KeyError:
        return jsonify({"error": "Evaluation job not found"}), 404
    except ValueError as exc:
        return jsonify({"error": str(exc)}), 409
