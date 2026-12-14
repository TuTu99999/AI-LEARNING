"""Deterministic corpus normalization and leakage/duplicate checks."""

from __future__ import annotations

from collections import Counter, defaultdict
from typing import Any, Iterable

import faiss

from .models import CorpusDocument
from .text import normalized_hash


EXPECTED_QUESTION_COUNTS = {"part1": 160, "part2": 80, "part3": 160}


def build_corpus_documents(
    examples: Iterable[dict[str, Any]],
    skill: str,
    rubric_version: str,
) -> list[CorpusDocument]:
    documents = []
    for index, example in enumerate(examples, 1):
        metadata = example["metadata"]
        text = str(example["text"]).strip()
        content = _response_content(text, skill)
        task_or_part = str(
            metadata.get("task") or metadata.get("part") or "unspecified"
        ).lower()
        documents.append(
            CorpusDocument(
                document_id=f"{skill}-legacy-{index:05d}",
                document_type="anchor_response",
                content=content,
                embedding_text=text,
                skill=skill,
                task_or_part=task_or_part,
                criterion="all",
                band=float(metadata["band"]),
                topic=str(metadata.get("topic") or "unspecified"),
                rubric_version=rubric_version,
                label_status=str(metadata.get("label_status") or "unverified_legacy"),
                workflow_status=str(metadata.get("workflow_status") or "DRAFT"),
                split=str(metadata.get("split") or "anchor_candidate"),
                source_id=str(
                    metadata.get("source_id")
                    or metadata.get("source")
                    or "legacy-rag-examples"
                ),
                source_license=str(
                    metadata.get("license") or "unknown_requires_review"
                ),
                source_url=metadata.get("source_url"),
                normalized_hash=normalized_hash(content),
            )
        )
    return documents


def _response_content(text: str, skill: str) -> str:
    if skill == "writing" and " Essay: " in text:
        return text.split(" Essay: ", 1)[1].strip()
    return text


def find_exact_duplicates(
    documents: Iterable[CorpusDocument],
) -> list[dict[str, Any]]:
    grouped: dict[str, list[str]] = defaultdict(list)
    for document in documents:
        grouped[document.normalized_hash].append(document.document_id)
    return [
        {"normalized_hash": digest, "document_ids": ids, "count": len(ids)}
        for digest, ids in sorted(grouped.items())
        if len(ids) > 1
    ]


def find_semantic_duplicates(
    documents: list[CorpusDocument],
    embedder: Any,
    threshold: float = 0.985,
) -> list[dict[str, Any]]:
    if not 0.0 < threshold <= 1.0:
        raise ValueError("threshold must be in (0, 1]")
    if len(documents) < 2:
        return []
    vectors = embedder.encode(document.embedding_text for document in documents)
    index = faiss.IndexFlatIP(vectors.shape[1])
    index.add(vectors)
    scores, neighbours = index.search(vectors, min(5, len(documents)))
    pairs = []
    seen: set[tuple[int, int]] = set()
    for left, (row_scores, row_indices) in enumerate(zip(scores, neighbours)):
        for score, right in zip(row_scores, row_indices):
            if right < 0 or right == left or float(score) < threshold:
                continue
            pair = tuple(sorted((left, int(right))))
            if pair in seen:
                continue
            seen.add(pair)
            if documents[pair[0]].normalized_hash == documents[pair[1]].normalized_hash:
                continue
            pairs.append(
                {
                    "left_id": documents[pair[0]].document_id,
                    "right_id": documents[pair[1]].document_id,
                    "cosine_similarity": round(float(score), 6),
                }
            )
    return sorted(pairs, key=lambda item: item["cosine_similarity"], reverse=True)


def validate_question_bank(bank: dict[str, Any]) -> dict[str, Any]:
    topics = bank.get("topics", [])
    counts: Counter[str] = Counter()
    hashes: dict[str, str] = {}
    duplicates = []
    for topic in topics:
        for part in EXPECTED_QUESTION_COUNTS:
            for question in topic.get(part, []):
                counts[part] += 1
                digest = normalized_hash(question)
                if digest in hashes:
                    duplicates.append(
                        {"first": hashes[digest], "duplicate": question, "part": part}
                    )
                else:
                    hashes[digest] = question
    actual = {part: counts[part] for part in EXPECTED_QUESTION_COUNTS}
    declared = int(bank.get("question_count", 0))
    total = sum(actual.values())
    errors = []
    if int(bank.get("topic_count", 0)) != 20 or len(topics) != 20:
        errors.append("question bank must contain exactly 20 topics")
    if actual != EXPECTED_QUESTION_COUNTS:
        errors.append(f"part distribution mismatch: {actual}")
    if declared != total:
        errors.append(f"declared question_count={declared}, actual={total}")
    if duplicates:
        errors.append(f"found {len(duplicates)} normalized duplicate prompts")
    return {
        "valid": not errors,
        "topic_count": len(topics),
        "question_count": total,
        "part_counts": actual,
        "duplicate_count": len(duplicates),
        "duplicates": duplicates,
        "errors": errors,
    }


def validate_golden_separation(
    retrieval_documents: Iterable[CorpusDocument],
    golden_hashes: set[str],
) -> list[str]:
    return sorted(
        document.document_id
        for document in retrieval_documents
        if document.normalized_hash in golden_hashes
    )
