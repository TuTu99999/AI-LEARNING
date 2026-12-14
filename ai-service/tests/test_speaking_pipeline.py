import unittest
from types import SimpleNamespace

from ielts_ai.speaking.pipeline import SpeakingPipeline
from ielts_ai.speaking.analyzer import DeterministicSpeakingAnalyzer
from ielts_ai.speaking.schemas import (
    AudioFeatures,
    AudioQuality,
    SpeakingCriterionResult,
    SpeakingExaminerResult,
    SpeakingResponseInput,
)


class SpeakingPipelineTests(unittest.TestCase):
    def test_rejects_audio_that_fails_quality_gate_before_llm(self):
        runtime = SimpleNamespace(
            speaking_retriever=object(),
            llm=None,
        )
        result = SpeakingPipeline(runtime).evaluate(
            responses=[
                {
                    "part": "part1",
                    "question": "Where do you live?",
                    "text": "No reliable speech",
                    "audio_features": self._features(
                        status="REJECT", reasons=["NO_SPEECH_DETECTED"]
                    ).model_dump(),
                }
            ],
            evaluate_type="single_part",
            part="part1",
        )
        self.assertEqual(result.status, "REJECTED")
        self.assertIsNone(result.overall_band)

    def test_pronunciation_is_removed_without_audio_evidence(self):
        criterion = SpeakingCriterionResult(
            band=6.5,
            confidence=0.8,
            evidence_ids=["transcript-1"],
            feedback="Feedback",
        )
        examiner = SpeakingExaminerResult(
            schema_version="2.0",
            skill="speaking",
            criteria={
                "fluency_coherence": criterion,
                "lexical_resource": criterion,
                "grammatical_range_accuracy": criterion,
                "pronunciation": criterion,
            },
            strengths=[],
            priority_improvements=[],
            retrieval_document_ids=[],
            model_confidence=0.8,
            pronunciation_status="AVAILABLE",
        )
        enforced = SpeakingPipeline._enforce_pronunciation_policy(examiner, False)
        self.assertIsNone(enforced.criteria["pronunciation"].band)
        self.assertEqual(
            enforced.pronunciation_status, "INSUFFICIENT_AUDIO_EVIDENCE"
        )

    def test_audio_evidence_requires_every_response_to_pass(self):
        response = SpeakingResponseInput(
            part="part2",
            question="Describe a book.",
            text="I would like to describe a novel.",
            audio_features=self._features(status="PASS", reasons=[]),
        )
        self.assertTrue(SpeakingPipeline._pronunciation_evidence_available([response]))
        self.assertFalse(
            SpeakingPipeline._pronunciation_evidence_available(
                [response.model_copy(update={"audio_features": None})]
            )
        )

    def test_deterministic_analyzer_uses_exact_transcript_quotes(self):
        response = SpeakingResponseInput(
            part="part1",
            question="Where do you live?",
            text="I live in Hanoi. It is a busy city.",
        )
        result = DeterministicSpeakingAnalyzer().analyze([response])
        self.assertEqual(result.covered_parts, ["part1"])
        self.assertEqual(len(result.evidence), 3)
        self.assertTrue(all(item.quote in response.text for item in result.evidence))

    @staticmethod
    def _features(status: str, reasons: list[str]) -> AudioFeatures:
        return AudioFeatures(
            sample_rate=16_000,
            audio_duration_seconds=10,
            speech_duration_seconds=8,
            words_per_minute=100,
            articulation_rate=125,
            pause_ratio=0.2,
            long_pause_count=1,
            filled_pause_count=0,
            repetition_count=0,
            self_correction_count=0,
            mean_run_length_words=8,
            asr_confidence=0.9,
            intelligibility_proxy=0.8,
            rms_level=0.1,
            clipping_ratio=0,
            snr_proxy_db=20,
            quality=AudioQuality(status=status, reason_codes=reasons),
        )


if __name__ == "__main__":
    unittest.main()
