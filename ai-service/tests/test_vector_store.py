import tempfile
import unittest
from pathlib import Path

import numpy as np

from ielts_ai.vector_store import FaissStore


class FakeEmbedder:
    backend = "test-onnx"
    model_name = "test-model"
    dimension = 3

    def encode(self, texts):
        vectors = []
        for text in texts:
            value = str(text).lower()
            vector = np.array(
                [value.count("home") + 0.1, value.count("work") + 0.1, 0.1],
                dtype="float32",
            )
            vectors.append(vector / np.linalg.norm(vector))
        return np.asarray(vectors, dtype="float32")


class VectorStoreTests(unittest.TestCase):
    def test_rebuild_save_load_search_and_filter(self):
        with tempfile.TemporaryDirectory() as directory:
            prefix = Path(directory) / "index"
            store = FaissStore(prefix, FakeEmbedder())
            store.rebuild(
                ["home accommodation", "work office"],
                [{"id": "home"}, {"id": "work"}],
                [{"part": "part1"}, {"part": "part3"}],
                "v1",
            )

            loaded = FaissStore(prefix, FakeEmbedder())
            self.assertTrue(loaded.load(expected_count=2))
            result = loaded.search("my home", k=1, filters={"part": "part1"})
            self.assertEqual(result[0]["example"]["id"], "home")
            self.assertGreater(result[0]["score"], 0.9)


if __name__ == "__main__":
    unittest.main()
