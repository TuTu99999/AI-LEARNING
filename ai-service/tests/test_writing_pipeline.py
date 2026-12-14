import unittest
from pathlib import Path

from ielts_ai.retrieval.models import RetrievalBundle, RetrievalDocument, RetrievalHit
from ielts_ai.validation.evidence import evidence_validation_failures
from ielts_ai.validation.review_rules import assess_writing_review
from ielts_ai.writing.preprocessing import preprocess_writing
from ielts_ai.writing.analyzer import DeterministicWritingAnalyzer
from ielts_ai.writing.calibration import calibrate_criteria
from ielts_ai.writing.schemas import (
    AnalyzerCoverage,
    AnalyzerStructure,
    WritingAnalyzerResult,
    WritingCriterionResult,
    WritingEvidence,
    WritingExaminerResult,
)


class WritingPipelineUnitTests(unittest.TestCase):
    def test_task_calibration_applies_uniform_half_band_offset(self):
        criterion = WritingCriterionResult(
            band=7.0,
            confidence=0.8,
            evidence_ids=["ev-1"],
            feedback="",
        )

        calibrated = calibrate_criteria(
            "task2",
            {"task_response": criterion, "lexical_resource": criterion},
            task1_offset=0.0,
            task2_offset=-0.5,
        )

        self.assertEqual(6.5, calibrated["task_response"].band)
        self.assertEqual(6.5, calibrated["lexical_resource"].band)
        self.assertEqual(7.0, criterion.band)

    def test_task_calibration_clamps_to_ielts_band_range(self):
        criterion = WritingCriterionResult(
            band=0.0,
            confidence=0.8,
            evidence_ids=["ev-1"],
            feedback="",
        )

        calibrated = calibrate_criteria(
            "task2",
            {"task_response": criterion},
            task1_offset=0.0,
            task2_offset=-0.5,
        )

        self.assertEqual(0.0, calibrated["task_response"].band)

    def test_examiner_prompt_contains_task_one_six_seven_calibration(self):
        source = (
            Path(__file__).parents[1] / "ielts_ai" / "agents" / "writing.py"
        ).read_text(encoding="utf-8")
        self.assertIn("Task Achievement Band 6/7 boundary", source)
        self.assertIn("mostly region-by-region or year-by-year listing", source)
        self.assertIn("Bands 7 and 8 as demanding thresholds", source)
        self.assertIn("relevant but generic list", source)

    def test_preprocessor_extracts_features_without_scoring(self):
        essay = (
            "Overall, sales increased over the period.\n\n"
            "The first category rose steadily. In conclusion, it remained dominant."
        )
        result = preprocess_writing("task1", "The chart shows sales.", essay)
        self.assertEqual(result.paragraph_count, 2)
        self.assertTrue(result.has_overview_candidate)
        self.assertGreater(result.word_count, 0)
        self.assertFalse(hasattr(result, "band"))

    def test_preprocessor_does_not_count_wrapped_lines_as_paragraphs(self):
        essay = (
            "The first paragraph is wrapped across\n"
            "two visual lines but remains one paragraph.\n\n"
            "The second paragraph is also wrapped\n"
            "across two visual lines."
        )

        result = preprocess_writing("task1", "The line graph shows sales.", essay)

        self.assertEqual(2, result.paragraph_count)

    def test_question_type_matching_uses_word_boundaries(self):
        task1 = preprocess_writing(
            "task1",
            "The line graph shows electricity generated from renewable sources.",
            "Overall, the figures increased. " * 20,
        )
        task2 = preprocess_writing(
            "task2",
            "Discuss the view that digital payments are efficient and the view "
            "that they disadvantage vulnerable groups. Give your opinion.",
            "In my opinion, both views have merit. " * 40,
        )

        self.assertEqual("line", task1.question_type)
        self.assertEqual("discussion", task2.question_type)

    def test_evidence_quote_must_match_offsets(self):
        evidence = WritingEvidence(
            evidence_id="ev-1",
            start=0,
            end=5,
            quote="wrong",
            criterion="task_response",
            signal="error",
            reason="Mismatch",
        )
        failures = evidence_validation_failures("right answer", [evidence])
        self.assertIn("EVIDENCE_QUOTE_MISMATCH:ev-1", failures)

    def test_deterministic_analyzer_produces_exact_offsets_without_band(self):
        essay = "I believe public transport should improve. It reduces congestion." * 8
        features = preprocess_writing("task2", "Do you agree?", essay)
        result = DeterministicWritingAnalyzer().analyze(
            task="task2", question="Do you agree?", essay=essay, features=features
        )
        self.assertEqual(len(result.evidence), 4)
        for item in result.evidence:
            self.assertEqual(essay[item.start:item.end], item.quote)
        self.assertFalse(hasattr(result, "task_band"))

    def test_analyzer_surfaces_recurring_verb_form_signals_for_examiner(self):
        essay = (
            "The line graph give information about four regions. "
            "Europe grow quickly, while Asia was lower. "
            "It rise again in 2020 and it begin from a small figure. "
        ) * 4
        features = preprocess_writing("task1", "The line graph shows four regions.", essay)

        result = DeterministicWritingAnalyzer().analyze(
            task="task1",
            question="The line graph shows four regions.",
            essay=essay,
            features=features,
        )

        codes = {candidate.error_code for candidate in result.error_candidates}
        self.assertIn("SUBJECT_VERB_AGREEMENT_SIGNAL", codes)
        self.assertIn("TENSE_OR_VERB_FORM_SIGNAL", codes)
        grammar = next(
            item for item in result.evidence
            if item.criterion == "grammatical_range_accuracy"
        )
        self.assertEqual("error", grammar.signal)
        self.assertEqual(essay[grammar.start:grammar.end], grammar.quote)

    def test_invalid_evidence_triggers_reviewer(self):
        essay = "A grounded sentence for review. " * 20
        evidence = WritingEvidence(
            evidence_id="ev-1",
            start=0,
            end=7,
            quote="invalid",
            criterion="task_response",
            signal="weakness",
            reason="Test",
        )
        analyzer = WritingAnalyzerResult(
            task_type="task2",
            coverage=AnalyzerCoverage(
                answered_all_parts=True,
                missing_requirements=[],
            ),
            structure=AnalyzerStructure(
                has_thesis=True,
                has_overview=None,
                has_conclusion=True,
                paragraph_count=4,
            ),
            evidence=[evidence],
            error_candidates=[],
            provisional_band_range=(6.0, 7.0),
        )
        criterion = WritingCriterionResult(
            band=6.5,
            confidence=0.8,
            evidence_ids=["ev-1"],
            feedback="Feedback",
        )
        examiner = WritingExaminerResult(
            schema_version="2.0",
            skill="writing",
            criteria={
                "task_response": criterion,
                "coherence_cohesion": criterion,
                "lexical_resource": criterion,
                "grammatical_range_accuracy": criterion,
            },
            strengths=[],
            priority_improvements=[],
            retrieval_document_ids=["rubric-task_response"],
            model_confidence=0.8,
        )
        hits = []
        for rank, name in enumerate(examiner.criteria, 1):
            document = RetrievalDocument(
                document_id=f"rubric-{name}",
                document_type="rubric_descriptor",
                text=name,
                metadata={"criterion": name},
            )
            hits.append(RetrievalHit(document, rank, 0.1))
        retrieval = RetrievalBundle(tuple(hits), "context", 10, "test")
        decision = assess_writing_review(
            task="task2",
            essay=essay,
            features=preprocess_writing("task2", "Discuss both views.", essay),
            analyzer=analyzer,
            examiner=examiner,
            retrieval=retrieval,
        )
        self.assertTrue(decision.required)
        self.assertIn("EVIDENCE_QUOTE_MISMATCH", decision.reason_codes)


if __name__ == "__main__":
    unittest.main()
