#!/usr/bin/env python3
"""Create a deterministic held-out Writing development set and remove leakage."""

from __future__ import annotations

import json
import re
from collections import defaultdict
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
RAG_PATH = PROJECT_ROOT / "rag_examples.json"
OUTPUT_PATH = PROJECT_ROOT / "data" / "development" / "writing.jsonl"
TARGET_BANDS = (4.0, 4.5, 5.0, 5.5, 6.0, 6.5, 7.0, 7.5, 8.0, 8.5)


def main() -> int:
    if OUTPUT_PATH.exists() and OUTPUT_PATH.read_text(encoding="utf-8-sig").strip():
        count = len(OUTPUT_PATH.read_text(encoding="utf-8-sig").splitlines())
        print(f"Writing development set already exists: {count} cases")
        return 0

    corpus = json.loads(RAG_PATH.read_text(encoding="utf-8-sig"))
    grouped: dict[str, list[dict]] = defaultdict(list)
    for item in corpus.get("writing", []):
        task = str(item.get("metadata", {}).get("task") or "").lower()
        if task in {"task1", "task2"}:
            grouped[task].append(item)

    selected = []
    selected_ids = set()
    for task in ("task1", "task2"):
        candidates = sorted(
            grouped[task],
            key=lambda item: (
                float(item["metadata"].get("band", 0.0)),
                str(item["metadata"].get("source_id", "")),
            ),
        )
        for target in TARGET_BANDS:
            available = [item for item in candidates if id(item) not in selected_ids]
            if not available:
                raise RuntimeError(f"Not enough {task} anchors for development split")
            chosen = min(
                available,
                key=lambda item: (
                    abs(float(item["metadata"].get("band", 0.0)) - target),
                    str(item["metadata"].get("source_id", "")),
                ),
            )
            selected_ids.add(id(chosen))
            selected.append(_development_case(chosen, task, len(selected) + 1))

    retained = [item for item in corpus["writing"] if id(item) not in selected_ids]
    corpus["writing"] = retained
    RAG_PATH.write_text(
        json.dumps(corpus, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT_PATH.write_text(
        "".join(json.dumps(item, ensure_ascii=False) + "\n" for item in selected),
        encoding="utf-8",
    )
    print(
        f"Created {len(selected)} held-out Writing development cases; "
        f"runtime Writing anchors={len(retained)}"
    )
    return 0


def _development_case(item: dict, task: str, number: int) -> dict:
    prompt, response = _split_anchor_text(str(item["text"]), task)
    evaluation = item["evaluation"]
    criteria = dict(evaluation["criteria_scores"])
    if task == "task2" and "task_response" not in criteria:
        criteria["task_response"] = criteria.pop("task_achievement")
    return {
        "case_id": f"dev-writing-{task}-{number:03d}",
        "skill": "writing",
        "task": task,
        "question": prompt,
        "response": response,
        "expected": {
            "criteria": criteria,
            "task_band": float(evaluation["overall_band"]),
        },
        "label_tier": "ai_silver",
        "source_id": str(item["metadata"].get("source_id", "unknown")),
        "source_license": str(item["metadata"].get("license", "unknown")),
        "split": "development",
    }


def _split_anchor_text(text: str, task: str) -> tuple[str, str]:
    match = re.match(r"^Task\s*[12]:\s*(.*?)\s+Essay:\s*(.*)$", text, re.DOTALL)
    if match:
        return match.group(1).strip(), match.group(2).strip()
    return f"IELTS Academic Writing {task}", text.strip()


if __name__ == "__main__":
    raise SystemExit(main())
