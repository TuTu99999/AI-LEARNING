#!/usr/bin/env python3
"""Normalize corpora and produce the Phase 2 data-quality report."""

from __future__ import annotations

import argparse
import json
import pickle
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Iterable


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.corpora import load_anchor_examples, load_question_items  # noqa: E402
from ielts_ai.curation.agreement import build_agreement_report  # noqa: E402
from ielts_ai.curation.models import CorpusDocument, LabelledCase  # noqa: E402
from ielts_ai.curation.quality import (  # noqa: E402
    build_corpus_documents,
    find_exact_duplicates,
    find_semantic_duplicates,
    normalized_hash,
    validate_golden_separation,
    validate_question_bank,
)
from ielts_ai.embedding import OnnxEmbedder  # noqa: E402


DATA_ROOT = PROJECT_ROOT / "data"


def read_json(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8-sig"))


def write_json(path: Path, value: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(value, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


def write_jsonl(path: Path, values: Iterable[Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="\n") as handle:
        for value in values:
            payload = value.model_dump(mode="json") if hasattr(value, "model_dump") else value
            handle.write(json.dumps(payload, ensure_ascii=False) + "\n")


def keep_first_exact_duplicate(
    documents: Iterable[CorpusDocument],
) -> list[CorpusDocument]:
    unique = []
    seen_hashes = set()
    for document in documents:
        if document.normalized_hash in seen_hashes:
            continue
        seen_hashes.add(document.normalized_hash)
        unique.append(document)
    return unique


def load_labelled_cases(paths: Iterable[Path]) -> list[LabelledCase]:
    cases = []
    for path in paths:
        if not path.exists():
            continue
        with path.open("r", encoding="utf-8-sig") as handle:
            for line_number, line in enumerate(handle, 1):
                if not line.strip():
                    continue
                try:
                    cases.append(LabelledCase.model_validate_json(line))
                except Exception as exc:
                    raise ValueError(f"{path}:{line_number}: {exc}") from exc
    return cases


def question_documents(settings: Settings) -> list[CorpusDocument]:
    items, _ = load_question_items(settings.question_bank_path)
    return [
        CorpusDocument(
            document_id=item["id"],
            document_type="speaking_question",
            content=item["text"],
            embedding_text=item["embedding_text"],
            skill="speaking",
            task_or_part=item["metadata"]["part"],
            criterion="not_scored",
            band=None,
            topic=item["metadata"]["topic"],
            rubric_version=settings.rubric_version,
            label_status="project_authored",
            workflow_status="APPROVED",
            split="question_bank",
            source_id="speaking-question-bank-v1",
            source_license="project_authored_internal_use",
            source_url=None,
            normalized_hash=normalized_hash(item["text"]),
        )
        for item in items
    ]


def inspect_index(prefix: Path, expected_type: str) -> dict[str, Any]:
    metadata_path = Path(f"{prefix}.pkl")
    index_path = Path(f"{prefix}.index")
    if not metadata_path.exists() or not index_path.exists():
        return {"valid": False, "error": "index or manifest is missing"}
    with metadata_path.open("rb") as handle:
        manifest = pickle.load(handle)
    metadata = manifest.get("metadata", [])
    unexpected = sorted(
        {
            str(item.get("type"))
            for item in metadata
            if item.get("type") != expected_type
        }
    )
    return {
        "valid": not unexpected,
        "document_count": len(metadata),
        "corpus_version": manifest.get("corpus_version"),
        "expected_type": expected_type,
        "unexpected_types": unexpected,
    }


def inspect_rubric_documents(settings: Settings) -> dict[str, Any]:
    rubric_dir = DATA_ROOT / "rubrics" / settings.rubric_version
    manifest_path = rubric_dir / "manifest.json"
    documents_path = rubric_dir / "criteria.jsonl"
    if not manifest_path.exists() or not documents_path.exists():
        return {"valid": False, "error": "rubric manifest or documents missing"}
    manifest = read_json(manifest_path)
    documents = []
    with documents_path.open("r", encoding="utf-8-sig") as handle:
        for line_number, line in enumerate(handle, 1):
            if not line.strip():
                continue
            document = json.loads(line)
            required = {
                "document_id",
                "rubric_version",
                "skill",
                "task_or_part",
                "criterion",
                "summary",
                "source_url",
                "workflow_status",
            }
            missing = required - document.keys()
            if missing:
                raise ValueError(
                    f"{documents_path}:{line_number} missing {sorted(missing)}"
                )
            documents.append(document)
    versions = {document["rubric_version"] for document in documents}
    source_urls = {document["source_url"] for document in documents}
    valid = bool(
        manifest.get("rubric_version") == settings.rubric_version
        and versions == {settings.rubric_version}
        and len(documents) == 9
        and len(source_urls) == 2
    )
    return {
        "valid": valid,
        "rubric_version": manifest.get("rubric_version"),
        "manifest_status": manifest.get("status"),
        "document_count": len(documents),
        "source_urls": sorted(source_urls),
        "approved_document_count": sum(
            document["workflow_status"] == "APPROVED" for document in documents
        ),
    }


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--semantic",
        action="store_true",
        help="Run the ONNX semantic near-duplicate scan (slower).",
    )
    parser.add_argument("--semantic-threshold", type=float, default=0.985)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    settings = Settings()
    speaking, writing = load_anchor_examples(settings.rag_examples_path)
    documents = {
        "writing": build_corpus_documents(
            writing, "writing", settings.rubric_version
        ),
        "speaking": build_corpus_documents(
            speaking, "speaking", settings.rubric_version
        ),
    }
    for skill, values in documents.items():
        approved = [
            value
            for value in values
            if value.workflow_status == "APPROVED" and value.split == "anchor"
        ]
        candidates = [value for value in values if value not in approved]
        write_jsonl(DATA_ROOT / "anchors" / f"{skill}_approved.jsonl", approved)
        write_jsonl(
            DATA_ROOT / "anchors" / f"{skill}_candidates.jsonl", candidates
        )
        write_jsonl(
            DATA_ROOT / "anchors" / f"{skill}_candidates_exact_deduped.jsonl",
            keep_first_exact_duplicate(candidates),
        )

    questions = question_documents(settings)
    write_jsonl(DATA_ROOT / "question_bank" / "speaking_v1.jsonl", questions)

    all_documents = documents["writing"] + documents["speaking"]
    exact_duplicates = find_exact_duplicates(all_documents)
    semantic_duplicates: list[dict[str, Any]] = []
    if args.semantic:
        embedder = OnnxEmbedder(
            settings.embedding_model,
            settings.embedding_dimension,
            settings.embedding_batch_size,
            settings.embedding_threads,
        )
        semantic_duplicates = find_semantic_duplicates(
            all_documents, embedder, args.semantic_threshold
        )

    labelled_cases = load_labelled_cases(
        [
            DATA_ROOT / "golden" / "writing.jsonl",
            DATA_ROOT / "golden" / "speaking.jsonl",
        ]
    )
    golden_hashes = {
        case.normalized_hash for case in labelled_cases if case.split == "golden"
    }
    leakage = validate_golden_separation(all_documents, golden_hashes)
    bank_report = validate_question_bank(read_json(settings.question_bank_path))
    rubric_report = inspect_rubric_documents(settings)
    question_index = inspect_index(
        settings.index_prefix("faiss_speaking_questions"), "speaking_question"
    )
    speaking_anchor_index = inspect_index(
        settings.index_prefix("faiss_speaking"), "speaking"
    )
    writing_anchor_index = inspect_index(
        settings.index_prefix("faiss_writing"), "writing"
    )
    index_separation_valid = bool(
        question_index.get("valid")
        and speaking_anchor_index.get("valid")
        and writing_anchor_index.get("valid")
        and question_index.get("document_count") == 400
        and speaking_anchor_index.get("document_count") == len(documents["speaking"])
        and writing_anchor_index.get("document_count") == len(documents["writing"])
    )
    agreement = build_agreement_report(labelled_cases)
    write_json(DATA_ROOT / "reports" / "inter_rater_agreement.json", agreement)

    golden_counts = {
        skill: sum(
            case.skill == skill and case.split == "golden" for case in labelled_cases
        )
        for skill in ("writing", "speaking")
    }
    golden_tier_counts = {
        tier: {
            skill: sum(
                case.skill == skill
                and case.split == "golden"
                and case.label_tier == tier
                for case in labelled_cases
            )
            for skill in ("writing", "speaking")
        }
        for tier in ("human_gold", "ai_silver")
    }
    demo_blockers = []
    if golden_counts["writing"] < 100:
        demo_blockers.append(f"Writing evaluation set: {golden_counts['writing']}/100")
    if golden_counts["speaking"] < 40:
        demo_blockers.append(f"Speaking evaluation set: {golden_counts['speaking']}/40")
    if any(document.source_license.startswith("unknown") for document in all_documents):
        demo_blockers.append("Anchor source/licence is unknown")
    if not rubric_report.get("valid"):
        demo_blockers.append("Versioned rubric documents failed structural validation")
    elif rubric_report.get("approved_document_count") != rubric_report.get(
        "document_count"
    ):
        demo_blockers.append("Rubric summaries are not approved for demo use")
    if leakage:
        demo_blockers.append(f"Evaluation leakage detected in {len(leakage)} anchors")
    if not bank_report["valid"] or not index_separation_valid:
        demo_blockers.append("Speaking bank distribution or index separation is invalid")
    if exact_duplicates:
        demo_blockers.append(
            f"Retrieval anchors contain {len(exact_duplicates)} exact duplicate groups"
        )

    production_blockers = []
    if golden_tier_counts["human_gold"]["writing"] < 100:
        production_blockers.append(
            "Production human-gold Writing set is below 100 cases"
        )
    if golden_tier_counts["human_gold"]["speaking"] < 40:
        production_blockers.append(
            "Production human-gold Speaking set is below 40 sessions"
        )
    if any(
        case.skill == "speaking"
        and case.split == "golden"
        and not case.audio_reference
        for case in labelled_cases
    ):
        production_blockers.append(
            "Speaking evaluation set is transcript-only and cannot validate pronunciation"
        )

    report = {
        "schema_version": "phase2-curation-report-v1",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "status": "PASS_DEMO_AI_SILVER" if not demo_blockers else "BLOCKED",
        "release_scope": "demo_ai_silver",
        "rubric_version": settings.rubric_version,
        "rubric_documents": rubric_report,
        "anchors": {
            skill: {
                "document_count": len(values),
                "metadata_valid_count": len(values),
                "exact_deduplicated_count": len(keep_first_exact_duplicate(values)),
                "candidate_count": sum(
                    value.workflow_status == "DRAFT" for value in values
                ),
                "approved_count": sum(
                    value.workflow_status == "APPROVED" for value in values
                ),
            }
            for skill, values in documents.items()
        },
        "deduplication": {
            "exact_duplicate_group_count": len(exact_duplicates),
            "exact_duplicates": exact_duplicates,
            "semantic_scan_performed": args.semantic,
            "semantic_threshold": args.semantic_threshold,
            "semantic_duplicate_pair_count": len(semantic_duplicates),
            "semantic_duplicates": semantic_duplicates,
        },
        "golden": {
            "counts": golden_counts,
            "label_tier_counts": golden_tier_counts,
            "retrieval_leakage_count": len(leakage),
            "retrieval_leakage_document_ids": leakage,
        },
        "speaking_question_bank": bank_report,
        "index_separation": {
            "valid": index_separation_valid,
            "question_index": question_index,
            "speaking_anchor_index": speaking_anchor_index,
            "writing_anchor_index": writing_anchor_index,
        },
        "inter_rater_agreement_report": "data/reports/inter_rater_agreement.json",
        "demo_blockers": demo_blockers,
        "production_blockers": production_blockers,
    }
    write_json(DATA_ROOT / "reports" / "phase2-curation-report.json", report)
    print(
        json.dumps(
            {
                "status": report["status"],
                "report": "data/reports/phase2-curation-report.json",
                "writing_anchors": len(documents["writing"]),
                "speaking_anchors": len(documents["speaking"]),
                "exact_duplicate_groups": len(exact_duplicates),
                "semantic_duplicate_pairs": len(semantic_duplicates),
                "golden_counts": golden_counts,
                "speaking_question_bank_valid": bank_report["valid"],
                "index_separation_valid": index_separation_valid,
                "demo_blockers": demo_blockers,
                "production_blockers": production_blockers,
            },
            ensure_ascii=False,
            indent=2,
        )
    )
    return 0 if report["status"] == "PASS_DEMO_AI_SILVER" else 2


if __name__ == "__main__":
    raise SystemExit(main())
