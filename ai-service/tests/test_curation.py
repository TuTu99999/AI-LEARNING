from __future__ import annotations

import unittest
from datetime import datetime, timezone

import numpy as np
from pydantic import ValidationError

from ielts_ai.curation.agreement import build_agreement_report
from ielts_ai.curation.models import CorpusDocument, LabelledCase
from ielts_ai.curation.quality import (
    find_exact_duplicates,
    find_semantic_duplicates,
    normalized_hash,
    validate_golden_separation,
    validate_question_bank,
)


def document(document_id: str, text: str) -> CorpusDocument:
    return CorpusDocument(
        document_id=document_id,
        document_type="anchor_response",
        content=text,
        embedding_text=text,
        skill="writing",
        task_or_part="task2",
        criterion="all",
        band=6.5,
        topic="education",
        rubric_version="rubric-v1",
        label_status="human_verified",
        workflow_status="APPROVED",
        split="anchor",
        source_id="test-source",
        source_license="test-only",
        normalized_hash=normalized_hash(text),
    )


class FakeEmbedder:
    def encode(self, texts):
        vectors = {
            "alpha": [1.0, 0.0],
            "almost alpha": [0.999, 0.0447],
            "beta": [0.0, 1.0],
        }
        return np.asarray([vectors[text] for text in texts], dtype="float32")


class CurationTests(unittest.TestCase):
    def test_normalized_hash_detects_case_and_punctuation_duplicates(self):
        docs = [document("a", "Hello, WORLD!"), document("b", "hello world")]

        groups = find_exact_duplicates(docs)

        self.assertEqual(1, len(groups))
        self.assertEqual(["a", "b"], groups[0]["document_ids"])

    def test_semantic_duplicate_scan_excludes_exact_duplicates(self):
        docs = [
            document("a", "alpha"),
            document("b", "almost alpha"),
            document("c", "beta"),
        ]

        pairs = find_semantic_duplicates(docs, FakeEmbedder(), threshold=0.99)

        self.assertEqual(1, len(pairs))
        self.assertEqual({"a", "b"}, {pairs[0]["left_id"], pairs[0]["right_id"]})

    def test_question_bank_requires_exact_distribution_and_unique_prompts(self):
        topics = []
        for topic_number in range(20):
            topics.append(
                {
                    "part1": [f"p1-{topic_number}-{i}" for i in range(8)],
                    "part2": [f"p2-{topic_number}-{i}" for i in range(4)],
                    "part3": [f"p3-{topic_number}-{i}" for i in range(8)],
                }
            )
        result = validate_question_bank(
            {"topic_count": 20, "question_count": 400, "topics": topics}
        )

        self.assertTrue(result["valid"])
        self.assertEqual({"part1": 160, "part2": 80, "part3": 160}, result["part_counts"])

    def test_golden_hash_cannot_appear_in_retrieval(self):
        leaked = document("leaked", "locked response")

        result = validate_golden_separation([leaked], {leaked.normalized_hash})

        self.assertEqual(["leaked"], result)

    def test_human_label_requires_two_distinct_raters(self):
        payload = self._labelled_case_payload()
        payload["labels"] = payload["labels"][:1]

        with self.assertRaises(ValidationError):
            LabelledCase.model_validate(payload)

    def test_disagreement_requires_adjudication(self):
        payload = self._labelled_case_payload()
        payload["labels"][1]["overall_band"] = 7.0

        with self.assertRaises(ValidationError):
            LabelledCase.model_validate(payload)

    def test_agreement_report_uses_human_labels(self):
        case = LabelledCase.model_validate(self._labelled_case_payload())

        report = build_agreement_report([case])

        self.assertEqual("READY", report["status"])
        self.assertEqual(1.0, report["overall"]["exact_agreement_rate"])
        self.assertEqual(1.0, report["overall"]["quadratic_weighted_kappa"])
        self.assertEqual(1, report["label_tiers"]["human_gold"])

    @staticmethod
    def _labelled_case_payload():
        labelled_at = datetime.now(timezone.utc).isoformat()
        label = {
            "rater_id": "rater-a",
            "criterion_scores": {
                "task_response": 6.5,
                "coherence_cohesion": 6.5,
                "lexical_resource": 6.5,
                "grammatical_range_accuracy": 6.5,
            },
            "overall_band": 6.5,
            "notes": "note",
            "labelled_at": labelled_at,
        }
        return {
            "case_id": "case-1",
            "skill": "writing",
            "task_or_part": "task2",
            "prompt": "Prompt",
            "response": "Response",
            "source_id": "test",
            "source_license": "test-only",
            "split": "golden",
            "normalized_hash": normalized_hash("Response"),
            "labels": [label, {**label, "rater_id": "rater-b"}],
            "adjudication": None,
        }


if __name__ == "__main__":
    unittest.main()
