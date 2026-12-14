#!/usr/bin/env python3
"""Remove exact duplicates and evaluation leakage from runtime anchors."""

from __future__ import annotations

import json
import sys
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.curation.models import LabelledCase  # noqa: E402
from ielts_ai.curation.quality import _response_content  # noqa: E402
from ielts_ai.curation.text import normalized_hash  # noqa: E402


def load_evaluation_hashes() -> set[str]:
    hashes = set()
    for skill in ("writing", "speaking"):
        path = PROJECT_ROOT / "data" / "golden" / f"{skill}.jsonl"
        with path.open("r", encoding="utf-8-sig") as handle:
            for line in handle:
                if line.strip():
                    hashes.add(LabelledCase.model_validate_json(line).normalized_hash)
    return hashes


def main() -> int:
    settings = Settings()
    data = json.loads(settings.rag_examples_path.read_text(encoding="utf-8-sig"))
    evaluation_hashes = load_evaluation_hashes()
    result = {}
    removed_duplicates = 0
    removed_leakage = 0
    for skill in ("writing", "speaking"):
        seen = set()
        retained = []
        for item in data.get(skill, []):
            content = _response_content(str(item.get("text") or ""), skill)
            digest = normalized_hash(content)
            if digest in evaluation_hashes:
                removed_leakage += 1
                continue
            if digest in seen:
                removed_duplicates += 1
                continue
            seen.add(digest)
            retained.append(item)
        result[skill] = retained
    settings.rag_examples_path.write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        f"Finalized anchors: writing={len(result['writing'])}, "
        f"speaking={len(result['speaking'])}, "
        f"duplicates_removed={removed_duplicates}, leakage_removed={removed_leakage}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
