"""Route helpers."""

from __future__ import annotations

from flask import current_app

from ..runtime import Runtime
from ..errors import ValidationError


def runtime() -> Runtime:
    return current_app.extensions["ielts_runtime"]


def error_payload(exc: Exception) -> tuple[dict, int]:
    if isinstance(exc, ValidationError):
        return {"error": str(exc), "error_type": exc.__class__.__name__}, 400
    return {"error": str(exc), "error_type": exc.__class__.__name__}, 500
