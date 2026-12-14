"""FAISS persistence and semantic search with index compatibility checks."""

from __future__ import annotations

import pickle
import shutil
import tempfile
import threading
from pathlib import Path
from typing import Any

import faiss

from .embedding import OnnxEmbedder


INDEX_FORMAT_VERSION = 2


def _metadata_matches(metadata: dict[str, Any], filters: dict[str, Any]) -> bool:
    for key, expected in filters.items():
        actual = metadata.get(key)
        if isinstance(expected, (set, frozenset, tuple, list)):
            if actual not in expected:
                return False
        elif actual != expected:
            return False
    return True


def _faiss_read(path: Path):
    # Some Windows FAISS wheels cannot open absolute non-ASCII paths.
    with tempfile.TemporaryDirectory(prefix="ielts_faiss_") as temp_dir:
        safe_path = Path(temp_dir) / "index.bin"
        shutil.copyfile(path, safe_path)
        return faiss.read_index(str(safe_path))


def _faiss_write(index, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ielts_faiss_") as temp_dir:
        safe_path = Path(temp_dir) / "index.bin"
        faiss.write_index(index, str(safe_path))
        shutil.copyfile(safe_path, path)


class FaissStore:
    """Cosine-similarity store backed by normalized IndexFlatIP vectors."""

    def __init__(self, prefix: Path, embedder: OnnxEmbedder) -> None:
        self.prefix = prefix
        self.embedder = embedder
        self.index = faiss.IndexFlatIP(embedder.dimension)
        self.texts: list[str] = []
        self.examples: list[Any] = []
        self.metadata: list[dict[str, Any]] = []
        self.corpus_version: str | None = None
        self._lock = threading.RLock()

    @property
    def index_path(self) -> Path:
        return Path(f"{self.prefix}.index")

    @property
    def metadata_path(self) -> Path:
        return Path(f"{self.prefix}.pkl")

    def _manifest(self) -> dict[str, Any]:
        return {
            "format_version": INDEX_FORMAT_VERSION,
            "embedding_backend": self.embedder.backend,
            "embedding_model": self.embedder.model_name,
            "dimension": self.embedder.dimension,
            "metric": "cosine",
            "normalized": True,
            "corpus_version": self.corpus_version,
            "texts": self.texts,
            "examples": self.examples,
            "metadata": self.metadata,
        }

    def load(
        self,
        expected_count: int | None = None,
        expected_corpus_version: str | None = None,
    ) -> bool:
        if not self.index_path.exists() or not self.metadata_path.exists():
            return False
        with self._lock:
            try:
                with self.metadata_path.open("rb") as handle:
                    data = pickle.load(handle)
                compatible = all(
                    (
                        data.get("format_version") == INDEX_FORMAT_VERSION,
                        data.get("embedding_backend") == self.embedder.backend,
                        data.get("embedding_model") == self.embedder.model_name,
                        data.get("dimension") == self.embedder.dimension,
                        data.get("metric") == "cosine",
                        data.get("normalized") is True,
                    )
                )
                examples = data.get("examples", [])
                metadata = data.get("metadata", [])
                texts = data.get("texts", [])
                if not compatible or not (len(texts) == len(examples) == len(metadata)):
                    return False
                if expected_count is not None and len(examples) != expected_count:
                    return False
                if (
                    expected_corpus_version is not None
                    and data.get("corpus_version") != expected_corpus_version
                ):
                    return False

                index = _faiss_read(self.index_path)
                if index.d != self.embedder.dimension or index.ntotal != len(examples):
                    return False
                self.index = index
                self.texts = texts
                self.examples = examples
                self.metadata = metadata
                self.corpus_version = data.get("corpus_version")
                return True
            except Exception as exc:
                print(f"Ignoring incompatible FAISS index {self.prefix.name}: {exc}")
                return False

    def save(self) -> None:
        with self._lock:
            _faiss_write(self.index, self.index_path)
            self.metadata_path.parent.mkdir(parents=True, exist_ok=True)
            with self.metadata_path.open("wb") as handle:
                pickle.dump(self._manifest(), handle, protocol=pickle.HIGHEST_PROTOCOL)

    def rebuild(
        self,
        texts: list[str],
        examples: list[Any],
        metadata: list[dict[str, Any]],
        corpus_version: str | None = None,
    ) -> None:
        if not (len(texts) == len(examples) == len(metadata)):
            raise ValueError("texts, examples and metadata must have equal lengths")
        with self._lock:
            vectors = self.embedder.encode(texts) if texts else None
            self.index = faiss.IndexFlatIP(self.embedder.dimension)
            self.texts = list(texts)
            self.examples = list(examples)
            self.metadata = list(metadata)
            self.corpus_version = corpus_version
            if vectors is not None:
                self.index.add(vectors)
            self.save()

    def add(
        self,
        text: str,
        example: Any,
        metadata: dict[str, Any],
    ) -> None:
        with self._lock:
            self.index.add(self.embedder.encode([text]))
            self.texts.append(text)
            self.examples.append(example)
            self.metadata.append(metadata)
            self.save()

    def search(
        self,
        query: str,
        k: int = 3,
        filters: dict[str, Any] | None = None,
    ) -> list[dict[str, Any]]:
        if not query.strip() or not self.examples:
            return []
        requested = max(1, min(int(k), 50))
        candidate_count = len(self.examples) if filters else min(
            len(self.examples), max(requested * 5, requested)
        )
        query_vector = self.embedder.encode([query])
        with self._lock:
            scores, indices = self.index.search(query_vector, candidate_count)
            results = []
            for rank, idx in enumerate(indices[0]):
                if idx < 0 or idx >= len(self.examples):
                    continue
                metadata = self.metadata[idx]
                if filters and not _metadata_matches(metadata, filters):
                    continue
                score = float(scores[0][rank])
                results.append(
                    {
                        "text": self.texts[idx],
                        "example": self.examples[idx],
                        "metadata": metadata,
                        "score": score,
                        # Compatibility field for clients of the old L2 store.
                        "distance": 1.0 - score,
                    }
                )
                if len(results) >= requested:
                    break
            return results
