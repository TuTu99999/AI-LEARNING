"""Lazy ONNX embedding adapter."""

from __future__ import annotations

import threading
from collections.abc import Iterable
from pathlib import Path

import numpy as np


class OnnxEmbedder:
    """Generate normalized embeddings through FastEmbed/ONNX Runtime.

    Model construction is lazy so loading prebuilt FAISS indices does not
    allocate the ONNX session until the first query arrives.
    """

    backend = "fastembed-onnx"

    def __init__(
        self,
        model_name: str,
        dimension: int = 384,
        batch_size: int = 64,
        threads: int = 4,
        cache_path: Path | str | None = None,
    ) -> None:
        self.model_name = model_name
        self.dimension = dimension
        self.batch_size = batch_size
        self.threads = threads
        self.cache_path = Path(cache_path).resolve() if cache_path else None
        self._model = None
        self._lock = threading.Lock()

    def _get_model(self):
        if self._model is None:
            with self._lock:
                if self._model is None:
                    from fastembed import TextEmbedding

                    print(f"Loading ONNX embedding model: {self.model_name}")
                    if self.cache_path is not None:
                        self.cache_path.mkdir(parents=True, exist_ok=True)
                    self._model = TextEmbedding(
                        model_name=self.model_name,
                        cache_dir=(
                            str(self.cache_path)
                            if self.cache_path is not None
                            else None
                        ),
                        threads=self.threads,
                    )
                    print("ONNX embedding model loaded")
        return self._model

    def encode(self, texts: Iterable[str]) -> np.ndarray:
        values = [str(text) for text in texts]
        if not values:
            return np.empty((0, self.dimension), dtype="float32")
        vectors = list(
            self._get_model().embed(values, batch_size=self.batch_size)
        )
        array = np.asarray(vectors, dtype="float32")
        if array.ndim != 2 or array.shape[1] != self.dimension:
            raise ValueError(
                f"Embedding dimension mismatch: expected {self.dimension}, got {array.shape}"
            )
        norms = np.linalg.norm(array, axis=1, keepdims=True)
        return array / np.maximum(norms, 1e-12)
