"""Bounded voice-turn calls. At most two completions, including one JSON repair."""
import json
from dataclasses import replace
from ..llm import LlmClient, StructuredLlmResult, _try_validate
from ..errors import ModelResponseError


class ConversationLlmClient(LlmClient):
    def __init__(self, settings):
        super().__init__(replace(settings, llm_timeout_seconds=20))

    def complete_structured(self, system_prompt, user_prompt, schema, temperature=.1, max_tokens=None):
        raw = self.complete(system_prompt, user_prompt, temperature, max_tokens)
        value = _try_validate(raw, schema)
        if value is not None:
            return StructuredLlmResult(value, raw, 1, False)
        repair = self.complete(
            "Return only valid JSON matching the schema. Preserve evidence exactly; do not invent fields or scores.",
            json.dumps({"schema": schema.model_json_schema(), "response": raw}, ensure_ascii=False),
            0, max_tokens,
        )
        value = _try_validate(repair, schema)
        if value is None:
            raise ModelResponseError("Conversation JSON response is invalid")
        return StructuredLlmResult(value, repair, 2, True)
