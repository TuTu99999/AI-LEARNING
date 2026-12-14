"""Load and validate retrieval corpora."""

from __future__ import annotations

import json
import hashlib
from pathlib import Path
from typing import Any

from .retrieval.models import RetrievalDocument


def load_anchor_examples(path: Path) -> tuple[list[dict], list[dict]]:
    with path.open("r", encoding="utf-8-sig") as handle:
        data = json.load(handle)
    speaking = data.get("speaking", [])
    writing = data.get("writing", [])
    _normalize_anchors(speaking, "speaking")
    _normalize_anchors(writing, "writing")
    _validate_anchors(speaking, "speaking")
    _validate_anchors(writing, "writing")
    return speaking, writing


def _validate_anchors(examples: list[dict], skill: str) -> None:
    for index, item in enumerate(examples):
        missing = {"text", "evaluation", "metadata"} - item.keys()
        if missing:
            raise ValueError(f"{skill}[{index}] missing fields: {sorted(missing)}")


def _normalize_anchors(examples: list[dict], skill: str) -> None:
    for item in examples:
        metadata = item.setdefault("metadata", {})
        digest = hashlib.sha256(str(item.get("text") or "").encode("utf-8")).hexdigest()
        metadata.setdefault("document_id", f"anchor-{skill}-{digest[:16]}")
        metadata["document_type"] = "anchor_response"
        metadata["skill"] = skill
        metadata.setdefault(
            "task_or_part",
            metadata.get("task")
            or metadata.get("part")
            or ("full_session" if skill == "speaking" else "all"),
        )
        metadata.setdefault("criterion", "all")
        metadata.setdefault("topic", "general")
        metadata.setdefault("rubric_version", "ielts-public-2025-01")
        metadata.setdefault("workflow_status", "APPROVED")
        metadata.setdefault("split", "anchor")


def anchor_documents(examples: list[dict]) -> list[RetrievalDocument]:
    return [
        RetrievalDocument(
            document_id=item["metadata"]["document_id"],
            document_type="anchor_response",
            text=item["text"],
            metadata=dict(item["metadata"]),
            payload=dict(item.get("evaluation") or {}),
        )
        for item in examples
    ]


def load_rubric_documents(path: Path, *, skill: str) -> list[RetrievalDocument]:
    documents = []
    for item in _read_jsonl(path):
        if item.get("skill") != skill:
            continue
        metadata = {
            **item,
            "document_type": "rubric_descriptor",
            "workflow_status": item.get("workflow_status", "DRAFT"),
        }
        documents.append(
            RetrievalDocument(
                document_id=item["document_id"],
                document_type="rubric_descriptor",
                text=item["summary"],
                metadata=metadata,
            )
        )
    return documents


def load_error_guidance(path: Path, *, skill: str) -> list[RetrievalDocument]:
    documents = []
    for item in _read_jsonl(path):
        if item.get("skill") != skill:
            continue
        content = " ".join(
            str(item.get(key) or "")
            for key in ("description", "example", "suggested_exercise")
        ).strip()
        metadata = {**item, "document_type": "error_guidance"}
        documents.append(
            RetrievalDocument(
                document_id=item["document_id"],
                document_type="error_guidance",
                text=content,
                metadata=metadata,
            )
        )
    return documents


def _read_jsonl(path: Path) -> list[dict[str, Any]]:
    values = []
    with path.open("r", encoding="utf-8-sig") as handle:
        for line_number, line in enumerate(handle, 1):
            if not line.strip():
                continue
            value = json.loads(line)
            if not isinstance(value, dict):
                raise ValueError(f"{path.name}:{line_number} must be a JSON object")
            values.append(value)
    return values


def load_question_items(path: Path) -> tuple[list[dict[str, Any]], str]:
    with path.open("r", encoding="utf-8-sig") as handle:
        bank = json.load(handle)
    items: list[dict[str, Any]] = []
    question_types = {
        "part1": "interview_question",
        "part2": "cue_card",
        "part3": "discussion_question",
    }
    for topic in bank.get("topics", []):
        for part, question_type in question_types.items():
            for number, question in enumerate(topic.get(part, []), 1):
                item_id = f"spk-{topic['id']}-{part}-{number:02d}"
                aliases = ", ".join(topic.get("aliases", []))
                items.append(
                    {
                        "id": item_id,
                        "text": question,
                        "embedding_text": (
                            f"IELTS Speaking {part}. Topic: {topic['title']}. "
                            f"Related terms: {aliases}. Prompt: {question}"
                        ),
                        "metadata": {
                            "type": "speaking_question",
                            "skill": "speaking",
                            "topic_id": topic["id"],
                            "topic": topic["title"],
                            "part": part,
                            "question_type": question_type,
                            "source": "project_authored",
                            "status": bank.get("status", "unknown"),
                            "bank_version": bank.get("version", "unknown"),
                        },
                    }
                )
    declared_count = int(bank.get("question_count", 0))
    if len(items) != declared_count:
        raise ValueError(
            f"Speaking question count mismatch: declared={declared_count}, actual={len(items)}"
        )
    return items, str(bank.get("version", "unknown"))
