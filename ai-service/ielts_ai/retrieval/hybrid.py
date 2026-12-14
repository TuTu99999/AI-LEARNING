"""Metadata-safe vector + BM25 retrieval with reciprocal-rank fusion."""

from __future__ import annotations

import hashlib
import threading
import logging
from collections.abc import Iterable
from typing import Any

from .bm25_store import Bm25Store
from .context_builder import ContextBuilder
from .fusion import reciprocal_rank_fusion
from .models import RetrievalBundle, RetrievalDocument, RetrievalHit, RetrievalQuery
from ..guardrails import IeltsGuardrails


TYPE_ORDER = {
    "rubric_descriptor": 0,
    "anchor_response": 1,
    "error_guidance": 2,
}


class HybridRetriever:
    """Retrieve only approved, version-compatible documents for one skill."""

    def __init__(
        self,
        *,
        documents: Iterable[RetrievalDocument],
        vector_stores: Iterable[Any],
        context_builder: ContextBuilder | None = None,
        rank_constant: int = 60,
        candidate_count: int = 40,
    ) -> None:
        self.documents = {document.document_id: document for document in documents}
        if len(self.documents) == 0:
            raise ValueError("HybridRetriever requires at least one document")
        self.vector_stores = tuple(vector_stores)
        self.keyword_store = Bm25Store(self.documents.values())
        self.context_builder = context_builder or ContextBuilder()
        self.rank_constant = rank_constant
        self.candidate_count = candidate_count
        self.index_version = self._build_version()
        self._lock = threading.RLock()
        self.guardrails = IeltsGuardrails()

    def retrieve(self, query: RetrievalQuery) -> RetrievalBundle:
        with self._lock:
            return self._retrieve_locked(query)

    def _retrieve_locked(self, query: RetrievalQuery) -> RetrievalBundle:
        ranked: list[RetrievalHit] = []
        for document_type in (
            "rubric_descriptor",
            "anchor_response",
            "error_guidance",
        ):
            ranked.extend(self._retrieve_type(query, document_type))
        ranked.sort(
            key=lambda hit: (
                TYPE_ORDER.get(hit.document.document_type, 99),
                -hit.fused_score,
                hit.document.document_id,
            )
        )
        reranked = [
            RetrievalHit(
                document=hit.document,
                rank=rank,
                fused_score=hit.fused_score,
                vector_score=hit.vector_score,
                keyword_score=hit.keyword_score,
                vector_rank=hit.vector_rank,
                keyword_rank=hit.keyword_rank,
            )
            for rank, hit in enumerate(ranked, 1)
        ]
        policy = self.guardrails.policy("retrieval", {
            "query": {"skill": query.skill, "task_or_part": query.task_or_part, "rubric_version": query.rubric_version},
            "documents": [{"document_id": hit.document.document_id, "text": hit.document.text, "metadata": hit.document.metadata} for hit in reranked],
        })
        allowed_ids = set(policy["allowed_ids"])
        for rejection in policy["rejected"]:
            logging.getLogger(__name__).warning("Retrieval rail excluded document %s (%s)", rejection["document_id"], rejection["reason"])
        selected, context, token_count = self.context_builder.build([hit for hit in reranked if hit.document.document_id in allowed_ids])
        return RetrievalBundle(
            hits=tuple(selected),
            context=context,
            estimated_tokens=token_count,
            index_version=self.index_version,
            rejected_documents=tuple(policy["rejected"]),
        )

    def rank(
        self,
        query: RetrievalQuery,
        *,
        document_type: str,
        k: int = 5,
    ) -> list[RetrievalHit]:
        """Expose pre-context ranking for offline retrieval evaluation."""
        with self._lock:
            return self._retrieve_type(query, document_type)[: max(1, k)]

    def _retrieve_type(
        self,
        query: RetrievalQuery,
        document_type: str,
    ) -> list[RetrievalHit]:
        predicate = lambda document: self._matches(document, query, document_type)
        vector_results = self._vector_search(query, document_type, predicate)
        keyword_results = self.keyword_store.search(
            self._expanded_query(query),
            k=self.candidate_count,
            predicate=predicate,
        )
        vector_ids = [document.document_id for document, _ in vector_results]
        keyword_ids = [document.document_id for document, _ in keyword_results]
        ranked_lists: list[list[str]] = [vector_ids, keyword_ids]
        weights = [1.0, 1.0]
        if document_type == "anchor_response" and query.provisional_band_range:
            candidate_ids = set(vector_ids) | set(keyword_ids)
            ranked_lists.append(self._band_ranking(candidate_ids, query))
            # Analyzer band range is structured metadata, so it receives a
            # modest deterministic weight without replacing semantic/keyword
            # relevance. This is weighted RRF, not a learned reranker.
            weights.append(2.0)
        fused = reciprocal_rank_fusion(
            ranked_lists,
            rank_constant=self.rank_constant,
            weights=weights,
        )
        vector_lookup = {
            document.document_id: (rank, score)
            for rank, (document, score) in enumerate(vector_results, 1)
        }
        keyword_lookup = {
            document.document_id: (rank, score)
            for rank, (document, score) in enumerate(keyword_results, 1)
        }
        ordered = sorted(fused, key=lambda document_id: (-fused[document_id], document_id))
        hits = []
        for rank, document_id in enumerate(ordered, 1):
            vector = vector_lookup.get(document_id)
            keyword = keyword_lookup.get(document_id)
            hits.append(
                RetrievalHit(
                    document=self.documents[document_id],
                    rank=rank,
                    fused_score=fused[document_id],
                    vector_score=vector[1] if vector else None,
                    keyword_score=keyword[1] if keyword else None,
                    vector_rank=vector[0] if vector else None,
                    keyword_rank=keyword[0] if keyword else None,
                )
            )
        return hits

    def _vector_search(
        self,
        query: RetrievalQuery,
        document_type: str,
        predicate,
    ) -> list[tuple[RetrievalDocument, float]]:
        results: dict[str, float] = {}
        task_values = {query.task_or_part, "all"}
        if query.skill == "speaking":
            task_values.add("full_session")
        filters = {
            "skill": query.skill,
            "document_type": document_type,
            "task_or_part": task_values,
            "workflow_status": "APPROVED",
        }
        for store in self.vector_stores:
            for value in store.search(
                query.text,
                k=self.candidate_count,
                filters=filters,
            ):
                document_id = str(value["metadata"].get("document_id") or "")
                document = self.documents.get(document_id)
                if document is None or not predicate(document):
                    continue
                results[document_id] = max(
                    results.get(document_id, float("-inf")),
                    float(value["score"]),
                )
        ordered = sorted(results.items(), key=lambda item: (-item[1], item[0]))
        return [(self.documents[document_id], score) for document_id, score in ordered]

    @staticmethod
    def _matches(
        document: RetrievalDocument,
        query: RetrievalQuery,
        document_type: str,
    ) -> bool:
        metadata = document.metadata
        if document.document_type != document_type:
            return False
        if metadata.get("skill") != query.skill:
            return False
        allowed_tasks = {query.task_or_part, "all"}
        if query.skill == "speaking":
            allowed_tasks.add("full_session")
        if metadata.get("task_or_part") not in allowed_tasks:
            return False
        if metadata.get("workflow_status") != "APPROVED":
            return False
        rubric_version = metadata.get("rubric_version")
        if rubric_version not in {None, "", query.rubric_version}:
            return False
        return True

    @staticmethod
    def _expanded_query(query: RetrievalQuery) -> str:
        parts = [
            query.text,
            query.skill,
            query.task_or_part,
            " ".join(query.required_criteria),
        ]
        if query.question_type:
            parts.append(query.question_type)
        if query.provisional_band_range:
            low, high = query.provisional_band_range
            parts.append(f"band {low:.1f} band {high:.1f}")
        return " ".join(parts)

    def _band_ranking(
        self,
        candidate_ids: set[str],
        query: RetrievalQuery,
    ) -> list[str]:
        low, high = query.provisional_band_range or (0.0, 9.0)
        midpoint = (low + high) / 2.0

        def key(document_id: str) -> tuple[float, str]:
            band = self.documents[document_id].metadata.get("band")
            distance = abs(float(band) - midpoint) if band is not None else 99.0
            return distance, document_id

        return sorted(candidate_ids, key=key)

    def _build_version(self) -> str:
        source = "\n".join(
            f"{document.document_id}:{document.metadata.get('rubric_version', '')}"
            for document in sorted(self.documents.values(), key=lambda value: value.document_id)
        )
        digest = hashlib.sha256(source.encode("utf-8")).hexdigest()[:16]
        return f"hybrid-{digest}"
