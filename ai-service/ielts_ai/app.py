"""Flask application factory."""

from __future__ import annotations

import sys

from flask import Flask
from flask_cors import CORS

from .config import Settings
from .routes import admin, health, internal_v2, jobs, speaking, writing, guardrails, conversation
from .orchestrator import EvaluationOrchestrator
from .runtime import Runtime
from .rollout import OperationalMetrics, RolloutPolicy


def create_app(
    settings: Settings | None = None,
    runtime: Runtime | None = None,
    initialize: bool = True,
) -> Flask:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")

    resolved_settings = settings or Settings()
    resolved_runtime = runtime or Runtime(resolved_settings)
    if initialize:
        resolved_runtime.initialize()

    app = Flask(__name__)
    CORS(app, resources={r"/api/*": {"origins": list(resolved_settings.cors_origins)}})
    app.extensions["ielts_runtime"] = resolved_runtime
    app.extensions["rollout_policy"] = RolloutPolicy(
        getattr(resolved_settings, "rollout_mode", "legacy"),
        getattr(resolved_settings, "canary_percentage", 0),
    )
    app.extensions["operational_metrics"] = OperationalMetrics()
    if hasattr(resolved_settings, "job_store_path"):
        app.extensions["evaluation_orchestrator"] = EvaluationOrchestrator(resolved_runtime)
    for route_group in (
        health.blueprint,
        conversation.blueprint,
        guardrails.blueprint,
        internal_v2.blueprint,
        jobs.blueprint,
        speaking.blueprint,
        writing.blueprint,
        admin.blueprint,
    ):
        app.register_blueprint(route_group)
    return app
