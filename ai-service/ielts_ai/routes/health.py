"""Health and runtime metadata routes."""

from flask import Blueprint, current_app, jsonify

from .common import runtime
from ..guardrails import POLICY_VERSION


blueprint = Blueprint("health", __name__)


@blueprint.get("/api/health")
def health_check():
    state = runtime()
    settings = state.settings
    return jsonify(
        {
            "status": "healthy",
            "service": "IELTS AI RAG Service",
            "method": "RAG (FAISS + OpenAI-compatible LLM)",
            "vector_db": "FAISS cosine/IP",
            "embedding_backend": settings.embedding_backend,
            "guardrails": {
                "framework": "NeMo Guardrails",
                "policy_version": POLICY_VERSION,
                "mode": "validation-only",
                "extra_llm_calls": 0,
                "policies": ["input", "retrieval", "dialog", "execution", "output"],
            },
            "embedding_model": settings.embedding_model,
            "llm": f"{settings.llm_model} via {settings.llm_base_url}",
            "llm_fallback": {
                "provider": "gemini",
                "model": settings.llm_fallback_model,
                "configured": bool(
                    settings.llm_fallback_enabled
                    and settings.llm_fallback_api_key.strip()
                ),
            },
            "asr_backend": "faster-whisper / CTranslate2",
            "speaking_examples": len(state.speaking_store.examples),
            "speaking_questions": len(state.question_store.examples),
            "speaking_question_bank_version": state.question_bank_version,
            "writing_examples": len(state.writing_store.examples),
            "rollout": {
                "mode": current_app.extensions["rollout_policy"].mode,
                "canaryPercentage": current_app.extensions["rollout_policy"].canary_percentage,
            },
        }
    )


@blueprint.get("/internal/metrics")
def operational_metrics():
    metrics = current_app.extensions["operational_metrics"]
    return jsonify({"metrics": metrics.snapshot(), "alerts": metrics.alerts()})
