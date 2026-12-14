#!/usr/bin/env python3
"""Merge the scored IELTS Writing CSV into the JSON corpus used by FAISS."""

from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path


SOURCE = "IELTS Writing Scored Essays Dataset"


def score(row: dict[str, str], key: str) -> float:
    try:
        return float(row.get(key, "") or 0)
    except ValueError:
        return 0.0


def feedback(row: dict[str, str]) -> str:
    labels = (
        ("Task Response/Achievement", "justification_TR"),
        ("Coherence & Cohesion", "justification_CC"),
        ("Lexical Resource", "justification_LR"),
        ("Grammar Range & Accuracy", "justification_GRA"),
    )
    parts = [f"{label}: {row.get(key, '').strip()}" for label, key in labels if row.get(key, "").strip()]
    verification = row.get("overall_verification", "").strip()
    if verification:
        parts.append(f"Overall verification: {verification}")
    return "\n".join(parts) or "Scored reference essay from the source dataset."


def convert(row: dict[str, str]) -> dict[str, object]:
    task = row["Task_Type"].strip()
    task_key = f"task{task}"
    task_criterion = "task_achievement" if task == "1" else "task_response"
    overall = score(row, "Overall")
    return {
        "text": f"Task {task}: {row['Question'].strip()} Essay: {row['Essay'].strip()}",
        "evaluation": {
            "overall_band": overall,
            "criteria_scores": {
                task_criterion: score(row, "Task_Response"),
                "coherence_cohesion": score(row, "Coherence_Cohesion"),
                "lexical_resource": score(row, "Lexical_Resource"),
                "grammatical_range_accuracy": score(row, "Range_Accuracy"),
            },
            "detailed_feedback": feedback(row),
            "strengths": [f"Reference response received overall Band {overall:g}."],
            "areas_for_improvement": [],
        },
        "metadata": {
            "type": "writing",
            "task": task_key,
            "band": overall,
            "source": SOURCE,
            "source_id": row.get("ID", "").strip(),
            "license": "CC BY-SA 4.0",
        },
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-json", type=Path, required=True)
    parser.add_argument("--csv", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument(
        "--max-rows", type=int, default=600,
        help="Maximum scored essays to embed. MySQL can still contain all prompts.",
    )
    args = parser.parse_args()

    data = json.loads(args.base_json.read_text(encoding="utf-8-sig"))
    retained = [
        item for item in data.get("writing", [])
        if item.get("metadata", {}).get("source") != SOURCE
    ]
    candidates: list[dict[str, str]] = []
    with args.csv.open("r", encoding="utf-8-sig", newline="") as handle:
        for row in csv.DictReader(handle):
            if row.get("Task_Type", "").strip() in {"1", "2"} and row.get("Essay", "").strip():
                candidates.append(row)

    # Deterministic, evenly spaced sampling keeps a broad distribution of task
    # types and bands while avoiding excessive RAM use during local embedding.
    candidates.sort(key=lambda row: (row["Task_Type"], score(row, "Overall"), row.get("ID", "")))
    if args.max_rows > 0 and len(candidates) > args.max_rows:
        chosen = [candidates[(i * len(candidates)) // args.max_rows] for i in range(args.max_rows)]
    else:
        chosen = candidates
    imported = [convert(row) for row in chosen]

    data["writing"] = retained + imported
    args.output.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {args.output}: kept {len(retained)} local examples and imported {len(imported)} rows.")


if __name__ == "__main__":
    main()
