"""OpenAI-compatible chat client and response parsing."""

from __future__ import annotations

import json
import logging
from dataclasses import dataclass
from typing import Generic, TypeVar

import requests
from requests.adapters import HTTPAdapter
from pydantic import BaseModel, ValidationError as PydanticValidationError

from .config import Settings
from .errors import ModelResponseError
from .guardrails import IeltsGuardrails


SchemaT = TypeVar("SchemaT", bound=BaseModel)
LOGGER = logging.getLogger(__name__)


@dataclass(frozen=True)
class LlmProvider:
    name: str
    api_key: str
    base_url: str
    model: str
    supports_reasoning_effort: bool = False


@dataclass(frozen=True)
class StructuredLlmResult(Generic[SchemaT]):
    value: SchemaT
    raw_output: str
    attempt_count: int
    repaired: bool


class LlmClient:
    def __init__(self, settings: Settings) -> None:
        self.settings = settings
        self.guardrails = IeltsGuardrails((settings.llm_api_key, settings.llm_fallback_api_key))
        self.session = requests.Session()
        adapter = HTTPAdapter(
            pool_connections=max(4, settings.job_workers),
            pool_maxsize=max(8, settings.job_workers * 2),
            max_retries=0,
        )
        self.session.mount("https://", adapter)
        self.session.mount("http://", adapter)

    def _providers(self) -> tuple[LlmProvider, ...]:
        primary = LlmProvider(
            name="primary",
            api_key=self.settings.llm_api_key,
            base_url=self.settings.llm_base_url,
            model=self.settings.llm_model,
            supports_reasoning_effort=True,
        )
        fallback_key = self.settings.llm_fallback_api_key.strip()
        if not self.settings.llm_fallback_enabled or not fallback_key:
            return (primary,)
        return (
            primary,
            LlmProvider(
                name="gemini-fallback",
                api_key=fallback_key,
                base_url=self.settings.llm_fallback_base_url,
                model=self.settings.llm_fallback_model,
            ),
        )

    def complete(
        self,
        system_prompt: str,
        user_prompt: str,
        temperature: float = 0.1,
        max_tokens: int | None = None,
    ) -> str:
        self.guardrails.validate(user_prompt)
        providers = self._providers()
        for index, provider in enumerate(providers):
            try:
                content = self._complete_with_provider(
                    provider,
                    system_prompt,
                    user_prompt,
                    temperature,
                    max_tokens,
                )
                self.guardrails.validate(content, output=True)
                return content
            except requests.RequestException as exc:
                has_fallback = index + 1 < len(providers)
                if not has_fallback or not _is_transient_provider_error(exc):
                    raise
                LOGGER.warning(
                    "LLM provider %s unavailable (%s); switching to %s",
                    provider.name,
                    _provider_error_code(exc),
                    providers[index + 1].name,
                )
        raise RuntimeError("No LLM provider is configured")

    def _complete_with_provider(
        self,
        provider: LlmProvider,
        system_prompt: str,
        user_prompt: str,
        temperature: float,
        max_tokens: int | None,
    ) -> str:
        body = {
            "model": provider.model,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_prompt},
            ],
            "temperature": temperature,
            "max_tokens": max_tokens or self.settings.llm_feedback_max_tokens,
        }
        reasoning_effort = getattr(self.settings, "llm_reasoning_effort", "").strip()
        if reasoning_effort and provider.supports_reasoning_effort:
            body["reasoning_effort"] = reasoning_effort
        response = self.session.post(
            f"{provider.base_url}/chat/completions",
            headers={
                "Authorization": f"Bearer {provider.api_key}",
                "Content-Type": "application/json",
            },
            json=body,
            timeout=self.settings.llm_timeout_seconds,
        )
        response.raise_for_status()
        try:
            return response.json()["choices"][0]["message"]["content"]
        except (KeyError, IndexError, TypeError, ValueError) as exc:
            raise ModelResponseError("LLM response does not contain message content") from exc

    def complete_structured(
        self,
        system_prompt: str,
        user_prompt: str,
        schema: type[SchemaT],
        temperature: float = 0.1,
        max_tokens: int | None = None,
    ) -> StructuredLlmResult[SchemaT]:
        """Return validated output with one repair and one scoring retry.

        There are at most three provider calls: the original grading call, a
        format-only repair call, then one fresh grading retry. Invalid output
        never receives a fabricated fallback score.
        """
        raw = self.complete(system_prompt, user_prompt, temperature, max_tokens)
        parsed = _try_validate(raw, schema)
        if parsed is not None:
            return StructuredLlmResult(parsed, raw, 1, False)

        repaired_raw = self.complete(
            _repair_system_prompt(schema),
            _repair_user_prompt(raw),
            temperature=0.0,
            max_tokens=max_tokens,
        )
        repaired = _try_validate(repaired_raw, schema)
        if repaired is not None:
            return StructuredLlmResult(repaired, repaired_raw, 2, True)

        retry_raw = self.complete(
            _strict_retry_system_prompt(system_prompt, schema),
            user_prompt,
            temperature=0.0,
            max_tokens=max_tokens,
        )
        try:
            retry_value = validate_json_response(retry_raw, schema)
        except ModelResponseError as exc:
            raise ModelResponseError(
                "LLM output remained invalid after repair and retry"
            ) from exc
        return StructuredLlmResult(retry_value, retry_raw, 3, False)

    def prewarm(self) -> bool:
        """Open a pooled provider connection without making a billable chat call."""
        for provider in self._providers():
            try:
                response = self.session.get(
                    f"{provider.base_url}/models",
                    headers={"Authorization": f"Bearer {provider.api_key}"},
                    timeout=min(5, self.settings.llm_timeout_seconds),
                )
                if response.ok:
                    return True
            except requests.RequestException:
                continue
        return False


def _is_transient_provider_error(exc: requests.RequestException) -> bool:
    if isinstance(exc, (requests.ConnectionError, requests.Timeout)):
        return True
    status = exc.response.status_code if exc.response is not None else None
    return status in {408, 429} or (status is not None and status >= 500)


def _provider_error_code(exc: requests.RequestException) -> str:
    if exc.response is not None:
        return f"HTTP_{exc.response.status_code}"
    return exc.__class__.__name__


def parse_json_response(text: str) -> dict:
    cleaned = text.strip()
    if cleaned.startswith("```json"):
        cleaned = cleaned[7:]
    elif cleaned.startswith("```"):
        cleaned = cleaned[3:]
    if cleaned.endswith("```"):
        cleaned = cleaned[:-3]
    start, end = cleaned.find("{"), cleaned.rfind("}")
    if start >= 0 and end >= start:
        cleaned = cleaned[start : end + 1]
    try:
        result = json.loads(cleaned)
    except json.JSONDecodeError as exc:
        raise ModelResponseError(f"LLM returned invalid JSON: {exc.msg}") from exc
    if not isinstance(result, dict):
        raise ModelResponseError("LLM JSON response must be an object")
    return result


def validate_json_response(text: str, schema: type[SchemaT]) -> SchemaT:
    try:
        return schema.model_validate(parse_json_response(text))
    except PydanticValidationError as exc:
        errors = "; ".join(
            f"{'.'.join(str(part) for part in item['loc'])}: {item['msg']}"
            for item in exc.errors(include_url=False)[:8]
        )
        raise ModelResponseError(f"LLM JSON schema validation failed: {errors}") from exc


def _try_validate(text: str, schema: type[SchemaT]) -> SchemaT | None:
    try:
        return validate_json_response(text, schema)
    except ModelResponseError:
        return None


def _schema_json(schema: type[BaseModel]) -> str:
    return json.dumps(schema.model_json_schema(), ensure_ascii=False)


def _repair_system_prompt(schema: type[BaseModel]) -> str:
    return (
        "You repair JSON formatting only. Preserve the original scores and "
        "meaning. Return one JSON object, without Markdown, that validates "
        f"against this JSON Schema: {_schema_json(schema)}"
    )


def _repair_user_prompt(raw_output: str) -> str:
    return f"Repair this model output:\n<raw_output>\n{raw_output}\n</raw_output>"


def _strict_retry_system_prompt(
    original_system_prompt: str,
    schema: type[BaseModel],
) -> str:
    return (
        f"{original_system_prompt}\n\nSTRICT RETRY: Return JSON only. "
        "Do not use Markdown and do not omit required fields. "
        f"Required JSON Schema: {_schema_json(schema)}"
    )
