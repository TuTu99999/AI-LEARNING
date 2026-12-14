#!/usr/bin/env python3
"""Evaluate Writing hybrid retrieval against the previous vector-only path."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import sys
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.retrieval.models import RetrievalQuery  # noqa: E402
from ielts_ai.runtime import Runtime  # noqa: E402
from ielts_ai.validation.review_rules import expected_writing_criteria  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--dataset",
        type=Path,
        default=PROJECT_ROOT / "data" / "development" / "writing.jsonl",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=PROJECT_ROOT / "evals" / "reports" / "phase3-retrieval.json",
    )
    args = parser.parse_args()
    cases = _read_jsonl(args.dataset)
    settings = Settings()
    runtime = Runtime(settings)
    runtime.initialize()
    retriever = runtime.writing_retriever
    if retriever is None:
        raise RuntimeError("Writing hybrid retriever is not initialized")

    rows = []
    for case in cases:
        task = case["task"]
        expected_band = float(case["expected"]["task_band"])
        text = f"{case['question']} {case['response'][:1500]}"
        query = RetrievalQuery(
            text=text,
            skill="writing",
            task_or_part=task,
            rubric_version=settings.rubric_version,
            required_criteria=expected_writing_criteria(task),
            provisional_band_range=(
                max(0.0, expected_band - 0.5),
                min(9.0, expected_band + 0.5),
            ),
        )
        hybrid_anchors = retriever.rank(
            query,
            document_type="anchor_response",
            k=5,
        )
        hybrid_rubrics = retriever.rank(
            query,
            document_type="rubric_descriptor",
            k=5,
        )
        vector_results = runtime.writing_store.search(
            text,
            k=5,
            filters={"type": "writing"},
        )
        hybrid_metadata = [hit.document.metadata for hit in hybrid_anchors]
        vector_metadata = [item["metadata"] for item in vector_results]
        hybrid_relevance = [
            _anchor_relevance(metadata, task, expected_band)
            for metadata in hybrid_metadata
        ]
        vector_relevance = [
            _anchor_relevance(metadata, task, expected_band)
            for metadata in vector_metadata
        ]
        rubric_criteria = {
            hit.document.metadata.get("criterion") for hit in hybrid_rubrics
        }
        rows.append(
            {
                "case_id": case["case_id"],
                "task": task,
                "expected_band": expected_band,
                "hybrid_document_ids": [
                    hit.document.document_id for hit in hybrid_anchors
                ],
                "hybrid_ndcg_at_5": _ndcg_at_5(hybrid_relevance),
                "vector_ndcg_at_5": _ndcg_at_5(vector_relevance),
                "hybrid_wrong_task": sum(
                    metadata.get("task_or_part") != task
                    for metadata in hybrid_metadata
                ),
                "hybrid_wrong_skill": sum(
                    metadata.get("skill") != "writing"
                    for metadata in hybrid_metadata
                ),
                "vector_wrong_task": sum(
                    metadata.get("task_or_part") != task
                    for metadata in vector_metadata
                ),
                "rubric_recall_at_5": len(
                    set(expected_writing_criteria(task)) & rubric_criteria
                )
                / 4.0,
            }
        )

    hybrid_ndcg = mean(row["hybrid_ndcg_at_5"] for row in rows)
    vector_ndcg = mean(row["vector_ndcg_at_5"] for row in rows)
    wrong_hybrid = sum(row["hybrid_wrong_task"] for row in rows)
    wrong_skill = sum(row["hybrid_wrong_skill"] for row in rows)
    rubric_recall = mean(row["rubric_recall_at_5"] for row in rows)
    report = {
        "schema_version": "1.0",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "dataset": str(args.dataset.relative_to(PROJECT_ROOT)),
        "dataset_sha256": hashlib.sha256(args.dataset.read_bytes()).hexdigest(),
        "query_count": len(rows),
        "index_version": retriever.index_version,
        "band_hint_source": "development AI-silver label proxy for Analyzer output",
        "metrics": {
            "hybrid_wrong_task_count": wrong_hybrid,
            "hybrid_wrong_task_rate": wrong_hybrid / max(1, len(rows) * 5),
            "hybrid_wrong_skill_count": wrong_skill,
            "hybrid_wrong_skill_rate": wrong_skill / max(1, len(rows) * 5),
            "rubric_recall_at_5": round(rubric_recall, 4),
            "hybrid_anchor_ndcg_at_5": round(hybrid_ndcg, 4),
            "vector_anchor_ndcg_at_5": round(vector_ndcg, 4),
            "hybrid_improvement": round(hybrid_ndcg - vector_ndcg, 4),
        },
        "gates": {
            "wrong_task_zero": wrong_hybrid == 0,
            "wrong_skill_zero": wrong_skill == 0,
            "rubric_recall_at_5_100_percent": rubric_recall == 1.0,
            "anchor_ndcg_at_5_gte_0_75": hybrid_ndcg >= 0.75,
            "hybrid_better_than_vector": hybrid_ndcg > vector_ndcg,
        },
        "status": "PASS" if all(
            (
                wrong_hybrid == 0,
                wrong_skill == 0,
                rubric_recall == 1.0,
                hybrid_ndcg >= 0.75,
                hybrid_ndcg > vector_ndcg,
            )
        ) else "BLOCKED",
        "cases": rows,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], **report["metrics"]}, indent=2))
    return 0 if report["status"] == "PASS" else 1


def _anchor_relevance(metadata: dict, task: str, expected_band: float) -> int:
    if metadata.get("task_or_part") != task:
        return 0
    band = metadata.get("band")
    if band is None:
        return 1
    difference = abs(float(band) - expected_band)
    if difference <= 0.5:
        return 3
    if difference <= 1.0:
        return 2
    return 1


def _ndcg_at_5(relevances: list[int]) -> float:
    padded = (relevances + [0] * 5)[:5]
    dcg = sum(
        (2**value - 1) / math.log2(rank + 1)
        for rank, value in enumerate(padded, 1)
    )
    ideal = sum(
        (2**3 - 1) / math.log2(rank + 1)
        for rank in range(1, 6)
    )
    return round(dcg / ideal, 4)


def _read_jsonl(path: Path) -> list[dict]:
    return [
        json.loads(line)
        for line in path.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]


if __name__ == "__main__":
    raise SystemExit(main())
