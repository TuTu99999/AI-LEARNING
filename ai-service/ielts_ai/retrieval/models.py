"""Typed contracts for retrieval inputs, results and audit records."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass(frozen=True)
class RetrievalDocument:
    document_id: str
    document_type: str
    text: str
    metadata: dict[str, Any]
    payload: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if not self.document_id.strip():
            raise ValueError("document_id must not be blank")
        if not self.document_type.strip():
            raise ValueError("document_type must not be blank")
        if not self.text.strip():
            raise ValueError("document text must not be blank")

    @property
    def search_text(self) -> str:
        searchable_metadata = (
            "skill",
            "task_or_part",
            "question_type",
            "criterion",
            "topic",
            "band",
        )
        values = [self.text]
        values.extend(
            str(self.metadata[key])
            for key in searchable_metadata
            if self.metadata.get(key) not in (None, "")
        )
        return " ".join(values)


@dataclass(frozen=True)
class RetrievalQuery:
    text: str
    skill: str
    task_or_part: str
    rubric_version: str
    required_criteria: tuple[str, ...]
    provisional_band_range: tuple[float, float] | None = None
    question_type: str | None = None


@dataclass(frozen=True)
class RetrievalHit:
    document: RetrievalDocument
    rank: int
    fused_score: float
    vector_score: float | None = None
    keyword_score: float | None = None
    vector_rank: int | None = None
    keyword_rank: int | None = None

    def audit_dict(self) -> dict[str, Any]:
        return {
            "document_id": self.document.document_id,
            "document_type": self.document.document_type,
            "rank": self.rank,
            "vector_score": self.vector_score,
            "keyword_score": self.keyword_score,
            "fused_score": self.fused_score,
            "vector_rank": self.vector_rank,
            "keyword_rank": self.keyword_rank,
            "metadata": dict(self.document.metadata),
        }


@dataclass(frozen=True)
class RetrievalBundle:
    hits: tuple[RetrievalHit, ...]
    context: str
    estimated_tokens: int
    index_version: str
    rejected_documents: tuple[dict, ...] = ()

    @property
    def document_ids(self) -> list[str]:
        return [hit.document.document_id for hit in self.hits]

    @property
    def audit(self) -> list[dict[str, Any]]:
        return [hit.audit_dict() for hit in self.hits]

    def by_type(self, document_type: str) -> list[RetrievalHit]:
        return [
            hit for hit in self.hits if hit.document.document_type == document_type
        ]
