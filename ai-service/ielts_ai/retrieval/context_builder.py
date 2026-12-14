"""Build bounded, auditable LLM context from ranked retrieval hits."""

from __future__ import annotations

import json

from .models import RetrievalHit


DEFAULT_LIMITS = {
    "rubric_descriptor": 4,
    "anchor_response": 2,
    "error_guidance": 1,
}

CONTENT_CHARACTER_LIMITS = {
    "rubric_descriptor": 800,
    "anchor_response": 300,
    "error_guidance": 300,
}


def estimate_tokens(text: str) -> int:
    # Conservative approximation for mixed English/JSON context.
    return max(1, (len(text) + 3) // 4)


class ContextBuilder:
    def __init__(
        self,
        *,
        token_budget: int = 1_500,
        type_limits: dict[str, int] | None = None,
    ) -> None:
        if token_budget < 256:
            raise ValueError("token_budget must be at least 256")
        self.token_budget = token_budget
        self.type_limits = dict(type_limits or DEFAULT_LIMITS)

    def build(self, hits: list[RetrievalHit]) -> tuple[list[RetrievalHit], str, int]:
        selected: list[RetrievalHit] = []
        chunks: list[str] = []
        counts: dict[str, int] = {}
        consumed = 0
        for hit in hits:
            document_type = hit.document.document_type
            limit = self.type_limits.get(document_type, 0)
            if counts.get(document_type, 0) >= limit:
                continue
            chunk = self._format_hit(hit)
            cost = estimate_tokens(chunk)
            if consumed + cost > self.token_budget:
                continue
            selected.append(hit)
            chunks.append(chunk)
            counts[document_type] = counts.get(document_type, 0) + 1
            consumed += cost
        return selected, "\n\n".join(chunks), consumed

    @staticmethod
    def _format_hit(hit: RetrievalHit) -> str:
        metadata = {
            key: value
            for key, value in hit.document.metadata.items()
            if key
            in {
                "skill",
                "task_or_part",
                "criterion",
                "band",
                "question_type",
                "topic",
                "rubric_version",
                "label_status",
            }
        }
        payload = ContextBuilder._compact_payload(
            hit.document.document_type, hit.document.payload
        )
        payload_text = (
            "\nReference payload: "
            + json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
            if payload
            else ""
        )
        return (
            f"[{hit.document.document_type}:{hit.document.document_id}]\n"
            f"Metadata: {json.dumps(metadata, ensure_ascii=False)}\n"
            "Content: "
            f"{hit.document.text[:CONTENT_CHARACTER_LIMITS.get(hit.document.document_type, 800)]}"
            f"{payload_text}"
        )

    @staticmethod
    def _compact_payload(document_type: str, payload: dict) -> dict:
        if document_type != "anchor_response":
            return {}
        return {
            key: payload[key]
            for key in ("overall_band", "criteria_scores")
            if key in payload
        }
