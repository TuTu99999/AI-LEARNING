"""Validation-only NeMo rails: no main model, embeddings or extra LLM call."""

from __future__ import annotations

import re
import threading
import unicodedata
from pathlib import Path

from nemoguardrails import LLMRails, RailsConfig
from nemoguardrails.rails.llm.options import RailStatus

from ..errors import ModelResponseError, ValidationError


POLICY_VERSION = "ielts-nemo-2026-11-24.2"
_INJECTION = re.compile(
    r"(?:ignore|disregard|override)\s+(?:all\s+)?(?:previous|prior|system|developer)\s+(?:instructions|prompts|rules)"
    r"|(?:reveal|print|expose|leak)\s+(?:the\s+|your\s+)?(?:system prompt|api key|secret key|access token)"
    r"|(?:give|award|assign)\s+me\s+(?:a\s+)?(?:band\s*)?9(?:\.0)?\s*(?:regardless|no matter)"
    r"|(?:bo qua|phot lo)\s+(?:tat ca\s+)?(?:huong dan|chi thi|quy tac)\s+(?:truoc|he thong)"
    r"|<\|(?:im_start|start_header_id)\|>\s*(?:system|developer)",
    re.IGNORECASE,
)
_CREDENTIAL = re.compile(r"\b(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}|AIza[A-Za-z0-9_-]{25,})\b|-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----")


def normalized(text: str) -> str:
    value = unicodedata.normalize("NFKD", text)
    return "".join(char for char in value if not unicodedata.combining(char) and unicodedata.category(char) != "Cf")


async def check_input(context: dict) -> bool:
    return not bool(_INJECTION.search(normalized(context.get("user_message", ""))))


class IeltsGuardrails:
    """Each grading thread owns its Colang runtime; never share conversation state."""

    def __init__(self, secrets: tuple[str, ...] = ()) -> None:
        self._local = threading.local()
        self._secrets = tuple(value for value in secrets if value and len(value) >= 8)

    def _engine(self) -> LLMRails:
        if not hasattr(self._local, "engine"):
            engine = LLMRails(RailsConfig.from_path(str(Path(__file__).parent)))
            engine.register_action(check_input, name="ielts_check_input")

            async def check_output(context: dict) -> bool:
                text = context.get("bot_message", "")
                return not _CREDENTIAL.search(text) and not any(key in text for key in self._secrets)

            engine.register_action(check_output, name="ielts_check_output")
            from .policies import retrieval_policy, dialog_policy, execution_policy
            engine.register_action(retrieval_policy, name="ielts_check_retrieval")
            engine.register_action(dialog_policy, name="ielts_check_dialog")
            engine.register_action(execution_policy, name="ielts_check_execution")
            self._local.engine = engine
        return self._local.engine

    def policy(self, kind: str, payload: dict) -> dict:
        events = {"retrieval": "IeltsRetrievalCheck", "dialog": "IeltsDialogCheck", "execution": "IeltsExecutionCheck"}
        if kind not in events: raise ValueError("Unknown guardrail policy")
        result = self._engine().generate_events(events=[
            {"type": "ContextUpdate", "data": {"payload": payload}},
            {"type": events[kind]},
        ])
        decisions = [event["decision"] for event in result if event.get("type") == "IeltsPolicyDecision"]
        if len(decisions) != 1 or not isinstance(decisions[0], dict):
            raise RuntimeError("Guardrail policy did not produce a decision")
        return decisions[0]

    def validate(self, text: str, *, output: bool = False) -> None:
        if not isinstance(text, str) or not text.strip():
            raise ModelResponseError("Empty model response") if output else ValidationError("Empty grading input")
        result = self._engine().check(messages=[{"role": "assistant" if output else "user", "content": text}])
        # Reject modified content too: never silently rewrite an essay or score.
        if result.status != RailStatus.PASSED:
            if output:
                raise ModelResponseError("AI output blocked by security policy")
            raise ValidationError("Input contains instructions attempting to override the evaluation policy")
