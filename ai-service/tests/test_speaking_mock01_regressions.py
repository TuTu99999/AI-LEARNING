import json
import unittest
import wave
from pathlib import Path
from types import SimpleNamespace

from ielts_ai.agents.feedback import FeedbackAgent, FeedbackResult
from ielts_ai.agents.speaking import SpeakingReviewerAgent, deterministic_audio_evidence
from ielts_ai.speaking.pipeline import SpeakingPipeline
from ielts_ai.speaking.schemas import SpeakingCriterionResult, SpeakingEvidence, SpeakingResponseInput, SpeakingExaminerResult
from tests import test_speaking_pipeline as fixtures


class SpeakingMock01Regressions(unittest.TestCase):
    def test_single_part_reviewer_is_told_not_to_require_other_parts(self):
        captured = {}
        def complete(system, user, schema, **kwargs):
            captured["system"] = system
            return SimpleNamespace(value=SimpleNamespace(decision="CONFIRM"), attempt_count=1, repaired=False)
        SpeakingReviewerAgent(SimpleNamespace(complete_structured=complete)).run(
            responses=[], analyzer=SimpleNamespace(model_dump=lambda **kwargs: {}),
            examiner=SimpleNamespace(model_dump=lambda **kwargs: {}),
            retrieval=SimpleNamespace(document_ids=[]), reason_codes=(),
            pronunciation_evidence_available=False, evaluate_type="single_part")
        self.assertIn("Assessment scope: single_part", captured["system"])
        self.assertIn("MUST NOT be a reason to reject", captured["system"])

    def test_usable_audio_cannot_silently_drop_pronunciation(self):
        criterion = SpeakingCriterionResult(band=7, confidence=0.8, evidence_ids=["e1"])
        examiner = SpeakingExaminerResult(schema_version="2.0", skill="speaking",
            criteria={name: criterion for name in ("fluency_coherence", "lexical_resource", "grammatical_range_accuracy", "pronunciation")},
            retrieval_document_ids=[], model_confidence=0.8, pronunciation_status="EXPERIMENTAL")
        examiner = examiner.model_copy(update={"criteria": {**examiner.criteria, "pronunciation": criterion.model_copy(update={"band": None})}})
        with self.assertRaisesRegex(ValueError, "numeric experimental"):
            SpeakingPipeline._enforce_pronunciation_policy(examiner, True)

    def test_language_estimate_is_separate_from_overall_when_pronunciation_missing(self):
        criterion = SpeakingCriterionResult(band=7, confidence=0.8, evidence_ids=["e1"])
        result = SpeakingPipeline._rejected(reason="fixture").model_copy(update={
            "status": "COMPLETED", "criteria": {name: criterion for name in
                ("fluency_coherence", "lexical_resource", "grammatical_range_accuracy")}
        })
        output = SpeakingPipeline.to_legacy(result)
        self.assertIsNone(output["overall_band"])
        self.assertEqual(output["language_band"], 7.0)
        self.assertEqual(output["score_scope"], "LANGUAGE_ONLY")

    def test_audio_observations_cover_all_three_parts(self):
        features = fixtures.SpeakingPipelineTests._features(status="PASS", reasons=[])
        responses = [SpeakingResponseInput(part=part, question="Question", text="I enjoy studying.", audio_features=features)
                     for part in ("part1", "part2", "part3")]
        evidence = deterministic_audio_evidence(responses)
        self.assertEqual(len(evidence), 18)
        self.assertEqual({item["part"] for item in evidence}, {"part1", "part2", "part3"})

    def test_multiple_answers_of_same_part_do_not_lose_valid_evidence(self):
        responses = [SpeakingResponseInput(part="part1", question="Question", text=text)
                     for text in ("I enjoy studying.", "I live in Hanoi.")]
        evidence = [SpeakingEvidence(evidence_id="first", source_type="transcript", part="part1",
                    criterion="fluency_coherence", quote="I enjoy studying.", reason="Exact quote")]
        self.assertEqual(SpeakingPipeline._valid_transcript_evidence(responses, evidence), evidence)
        self.assertEqual(SpeakingPipeline._valid_transcript_evidence(responses, [evidence[0].model_copy(update={"quote": "invented"})]), [])

    def test_feedback_has_four_canonical_keys_and_audio_policy(self):
        captured = {}
        def complete(system, user, schema, **kwargs):
            captured["system"] = system
            return SimpleNamespace(value=FeedbackResult(criterion_feedback={key: "Nhận xét" for key in
                ("fluency_coherence", "lexical_resource", "grammatical_range_accuracy", "pronunciation")},
                strengths=[], priority_improvements=[], next_actions=[]))
        result = FeedbackAgent(SimpleNamespace(complete_structured=complete)).run(skill="speaking", payload={}, score={})
        self.assertEqual(len(result.criterion_feedback), 4)
        self.assertIn("Do NOT claim you personally heard", captured["system"])
        self.assertIn("is exactly true", captured["system"])
        self.assertIn("Do not apply Writing word limits", captured["system"])
        self.assertIn("ASR punctuation", captured["system"])
        self.assertIn("audio quality status is PASS", captured["system"])

    def test_feedback_rejects_writing_keys_for_speaking(self):
        llm = SimpleNamespace(complete_structured=lambda *args, **kwargs: SimpleNamespace(value=FeedbackResult(
            criterion_feedback={"task_response": "Wrong criterion"}, strengths=[], priority_improvements=[], next_actions=[])))
        with self.assertRaises(ValueError):
            FeedbackAgent(llm).run(skill="speaking", payload={}, score={})

    def test_sample_bank_has_five_targets_and_fifteen_playable_wavs(self):
        root = Path(__file__).resolve().parents[1] / "data/test_cases"
        bank = json.loads((root / "speaking_mock_01_samples.json").read_text(encoding="utf-8"))
        self.assertEqual([sample["target_band"] for sample in bank["samples"]], [5, 6, 7, 7.5, 8])
        for sample in bank["samples"]:
            for part in ("part1", "part2", "part3"):
                self.assertEqual(len(sample["parts"][part]), len(bank["questions"][part]))
                path = root / "speaking_mock_01_audio" / f"mock01_band_{sample['target_band']:.1f}_{part}.wav"
                with wave.open(str(path)) as audio:
                    self.assertEqual((audio.getnchannels(), audio.getsampwidth(), audio.getframerate()), (1, 2, 16000))
                    self.assertGreater(audio.getnframes() / audio.getframerate(), 30)


if __name__ == "__main__":
    unittest.main()
