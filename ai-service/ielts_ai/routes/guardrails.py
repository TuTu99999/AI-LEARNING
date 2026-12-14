"""Loopback-only policy boundary for the Java backend; never executes writes."""
from flask import Blueprint, jsonify, request

from ..guardrails import IeltsGuardrails, POLICY_VERSION
from ..errors import ValidationError, ModelResponseError

blueprint = Blueprint("guardrail_policies", __name__)
rails = IeltsGuardrails()


@blueprint.post("/internal/guardrails/<kind>")
def check_policy(kind):
    if request.remote_addr not in {"127.0.0.1", "::1"}:
        return jsonify({"error": "Backend-only endpoint"}), 403
    if kind not in {"dialog", "execution"}:
        return jsonify({"error": "Unsupported policy"}), 404
    if request.content_length is not None and request.content_length > 64000:
        return jsonify({"error": "Invalid policy request size"}), 400
    # Spring may send chunked JSON without Content-Length. Bound the actual read.
    import json
    raw = request.stream.read(64001)
    if len(raw) > 64000:
        return jsonify({"error": "Invalid policy request size"}), 400
    try:
        payload = json.loads(raw)
    except (ValueError, UnicodeDecodeError):
        return jsonify({"error": "Invalid JSON payload"}), 400
    if not isinstance(payload, dict) or not isinstance(payload.get("message"), str) or len(payload["message"]) > 16000:
        return jsonify({"error": "Invalid policy payload"}), 400
    try:
        rails.validate(payload["message"])
        if payload.get("context"): rails.validate(payload["context"])
        if kind == "execution":
            import json
            if not isinstance(payload.get("result"), dict):
                return jsonify({"error": "Missing structured tool result"}), 400
            rails.validate(json.dumps(payload["result"], ensure_ascii=False), output=True)
        return jsonify({**rails.policy(kind, payload), "policy_version": POLICY_VERSION})
    except (ValidationError, ModelResponseError):
        return jsonify({"allowed": False, "reason": "SECURITY_POLICY", "policy_version": POLICY_VERSION})
