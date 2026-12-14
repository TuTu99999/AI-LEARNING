#!/usr/bin/env python3
"""Rebuild the dedicated Speaking-question FAISS index with ONNX."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT))

from ielts_ai.config import Settings  # noqa: E402
from ielts_ai.corpora import load_question_items  # noqa: E402
from ielts_ai.embedding import OnnxEmbedder  # noqa: E402
from ielts_ai.vector_store import FaissStore  # noqa: E402


def main() -> None:
    defaults = Settings()
    parser = argparse.ArgumentParser()
    parser.add_argument("--bank", type=Path, default=defaults.question_bank_path)
    parser.add_argument(
        "--output-prefix",
        type=Path,
        default=defaults.index_prefix("faiss_speaking_questions"),
    )
    parser.add_argument("--model", default=defaults.embedding_model)
    parser.add_argument("--dimension", type=int, default=defaults.embedding_dimension)
    parser.add_argument("--batch-size", type=int, default=defaults.embedding_batch_size)
    parser.add_argument("--threads", type=int, default=defaults.embedding_threads)
    args = parser.parse_args()

    items, bank_version = load_question_items(args.bank)
    embedder = OnnxEmbedder(
        model_name=args.model,
        dimension=args.dimension,
        batch_size=args.batch_size,
        threads=args.threads,
    )
    store = FaissStore(args.output_prefix, embedder)
    store.rebuild(
        texts=[item["embedding_text"] for item in items],
        examples=[
            {"id": item["id"], "question": item["text"]}
            for item in items
        ],
        metadata=[item["metadata"] for item in items],
        corpus_version=bank_version,
    )
    print(
        f"Built {store.index.ntotal} ONNX vectors "
        f"({store.index.d} dimensions) at {args.output_prefix}"
    )


if __name__ == "__main__":
    main()
