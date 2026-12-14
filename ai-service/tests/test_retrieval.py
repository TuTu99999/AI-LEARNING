import unittest

from ielts_ai.retrieval.bm25_store import Bm25Store
from ielts_ai.retrieval.context_builder import ContextBuilder
from ielts_ai.retrieval.fusion import reciprocal_rank_fusion
from ielts_ai.retrieval.hybrid import HybridRetriever
from ielts_ai.retrieval.models import RetrievalDocument, RetrievalQuery
from ielts_ai.retrieval.context_builder import ContextBuilder
from ielts_ai.retrieval.models import RetrievalHit


class FakeVectorStore:
    def __init__(self, documents):
        self.documents = documents

    def search(self, _query, k=3, filters=None):
        values = []
        for rank, document in enumerate(self.documents, 1):
            if filters and not all(
                document.metadata.get(key) in expected
                if isinstance(expected, (set, tuple, list, frozenset))
                else document.metadata.get(key) == expected
                for key, expected in filters.items()
            ):
                continue
            values.append(
                {
                    "text": document.text,
                    "example": document.payload,
                    "metadata": document.metadata,
                    "score": 1.0 - rank / 100.0,
                }
            )
        return values[:k]


def document(document_id, document_type, task, text, **metadata):
    values = {
        "document_id": document_id,
        "document_type": document_type,
        "skill": metadata.pop("skill", "writing"),
        "task_or_part": task,
        "workflow_status": metadata.pop("workflow_status", "APPROVED"),
        "rubric_version": "ielts-public-2025-01",
        **metadata,
    }
    return RetrievalDocument(document_id, document_type, text, values)


class RetrievalTests(unittest.TestCase):
    def test_compact_context_is_bounded_and_type_limited(self):
        hits = []
        rank = 0
        for document_type, count in (
            ("rubric_descriptor", 5),
            ("anchor_response", 3),
            ("error_guidance", 2),
        ):
            for index in range(count):
                rank += 1
                document = RetrievalDocument(
                    document_id=f"{document_type}-{index}",
                    document_type=document_type,
                    text="descriptor " * 300,
                    metadata={"skill": "writing", "criterion": f"c-{index}"},
                    payload={"overall_band": 6.5, "criteria_scores": {"x": 6.5}},
                )
                hits.append(RetrievalHit(document, rank, 1 / rank))
        selected, _context, tokens = ContextBuilder(token_budget=1500).build(hits)
        counts = {
            kind: sum(item.document.document_type == kind for item in selected)
            for kind in ("rubric_descriptor", "anchor_response", "error_guidance")
        }
        self.assertLessEqual(tokens, 1500)
        self.assertEqual(counts, {
            "rubric_descriptor": 4,
            "anchor_response": 2,
            "error_guidance": 1,
        })
    def test_bm25_prefers_matching_terms(self):
        documents = [
            document("grammar", "error_guidance", "all", "grammar clause accuracy"),
            document("lexical", "error_guidance", "all", "vocabulary collocation"),
        ]
        results = Bm25Store(documents).search("grammar accuracy", k=2)
        self.assertEqual(results[0][0].document_id, "grammar")

    def test_weighted_rrf_is_deterministic(self):
        scores = reciprocal_rank_fusion(
            [["a", "b"], ["b", "a"]],
            rank_constant=60,
            weights=[2.0, 1.0],
        )
        self.assertGreater(scores["a"], scores["b"])

    def test_hybrid_retrieval_never_crosses_skill_or_task(self):
        documents = [
            document(
                "rubric-tr",
                "rubric_descriptor",
                "task2",
                "position and idea development",
                criterion="task_response",
            ),
            document(
                "rubric-cc",
                "rubric_descriptor",
                "all",
                "logical organization",
                criterion="coherence_cohesion",
            ),
            document(
                "anchor-good",
                "anchor_response",
                "task2",
                "technology education essay",
                band=6.5,
            ),
            document(
                "anchor-wrong-task",
                "anchor_response",
                "task1",
                "technology education essay",
                band=6.5,
            ),
            document(
                "anchor-wrong-skill",
                "anchor_response",
                "task2",
                "technology education essay",
                band=6.5,
                skill="speaking",
            ),
            document(
                "guidance",
                "error_guidance",
                "task2",
                "develop ideas with examples",
                criterion="task_response",
            ),
        ]
        retriever = HybridRetriever(
            documents=documents,
            vector_stores=[FakeVectorStore(documents)],
            context_builder=ContextBuilder(token_budget=2_000),
        )
        query = RetrievalQuery(
            text="technology education develop ideas",
            skill="writing",
            task_or_part="task2",
            rubric_version="ielts-public-2025-01",
            required_criteria=("task_response", "coherence_cohesion"),
            provisional_band_range=(6.0, 7.0),
        )
        result = retriever.retrieve(query)
        self.assertIn("anchor-good", result.document_ids)
        self.assertNotIn("anchor-wrong-task", result.document_ids)
        self.assertNotIn("anchor-wrong-skill", result.document_ids)
        self.assertTrue(all(item["document_id"] for item in result.audit))


if __name__ == "__main__":
    unittest.main()
