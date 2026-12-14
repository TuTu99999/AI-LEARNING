import unittest
from types import SimpleNamespace
from unittest.mock import patch

import numpy as np
from pydantic import ValidationError

from ielts_ai.agents.speaking import SpeakingExaminerAgent, SpeakingReviewerAgent
from ielts_ai.speaking.phonemes import _chunk_offsets, align_ctc, decode_ctc
from ielts_ai.speaking.pronunciation import analyze_pronunciation, compare_word, edit_distance, measure_prosody, normalize_phone
from ielts_ai.speaking.schemas import (
    SPEAKING_CRITERIA, SpeakingAudioReviewerResult, SpeakingAudioScoreResult,
)


class PronunciationTests(unittest.TestCase):
    def test_long_audio_uses_evenly_distributed_bounded_phoneme_chunks(self):
        rate = 16_000
        offsets = _chunk_offsets(
            sample_count=rate * 80,
            sample_rate=rate,
            max_analysis_seconds=32,
        )
        self.assertEqual([offset // rate for offset in offsets], [0, 24, 48, 72])
        self.assertEqual(
            [offset // rate for offset in _chunk_offsets(rate * 24, rate, max_analysis_seconds=32)],
            [0, 8, 16],
        )

    def test_ctc_preserves_repeats_separated_by_blank_and_removes_specials(self):
        ids = [0, 0, 2, 0, 1, 3]
        logits = np.full((len(ids), 4), -20.0)
        logits[np.arange(len(ids)), ids] = 20.0
        output = decode_ctc(logits, {0: "a", 1: "b", 2: "[PAD]", 3: "[UNK]"}, 0, 1)
        self.assertEqual([item["phoneme"] for item in output], ["a", "a", "b"])

    def test_ctc_alignment_returns_timing_not_replaced_recognition(self):
        logits = np.full((7, 3), -10.0)
        logits[np.arange(7), [2, 0, 0, 2, 1, 1, 2]] = 10.0
        self.assertEqual(align_ctc(logits, [0, 1], 2), [(1, 3), (4, 6)])
        self.assertEqual(align_ctc(logits[:1], [0, 1], 2), [])

    def test_edit_distance_and_ipa_normalization(self):
        self.assertEqual(edit_distance(["k", "æ", "t"], ["k", "æ", "d"]), 1)
        self.assertEqual(normalize_phone("ˈt͡ʃ"), "tʃ")

    def test_unknown_words_do_not_receive_fake_dictionary_errors(self):
        self.assertIsNone(compare_word({"word": "zzunknownword", "start": 0, "end": 1},
                                     [{"phoneme": "a", "confidence": 1}]))

    def test_no_stress_assertion_from_missing_vowels(self):
        result = compare_word({"word": "computer", "start": 1, "end": 2, "probability": 1},
                              [{"phoneme": "k", "confidence": 1}])
        self.assertIsNone(result["stress_mismatch_candidate"])

    def test_reduced_function_word_difference_is_not_an_error_candidate(self):
        result = compare_word({"word": "of", "start": 1, "end": 1.3, "probability": 1},
                              [{"phoneme": phone, "confidence": 1} for phone in ["ə", "v"]])
        self.assertEqual(result["phoneme_distance_ratio"], 0.5)
        self.assertFalse(result["phoneme_mismatch_candidate"])

    def test_weak_energy_contrast_is_not_a_stress_error(self):
        tokens = [{"phoneme": phone, "confidence": 1} for phone in ["k", "ɪ", "tʃ", "ə", "n"]]
        observations = [{"syllable": 1, "energy_dbfs": -20, "prominence": 0},
                        {"syllable": 2, "energy_dbfs": -19, "prominence": 1}]
        with patch("ielts_ai.speaking.pronunciation.vowel_prominence", return_value=observations):
            result = compare_word({"word": "kitchen", "start": 1, "end": 2, "probability": 1},
                                  tokens, np.ones(32000, dtype=np.float32))
        self.assertEqual(result["observed_primary_stress"], [2])
        self.assertIsNone(result["stress_mismatch_candidate"])

    def test_strong_contrast_remains_a_candidate_not_a_verified_error(self):
        tokens = [{"phoneme": phone, "confidence": 1} for phone in ["k", "ɪ", "tʃ", "ə", "n"]]
        observations = [{"syllable": 1, "energy_dbfs": -25, "prominence": 0},
                        {"syllable": 2, "energy_dbfs": -19, "prominence": 1}]
        with patch("ielts_ai.speaking.pronunciation.vowel_prominence", return_value=observations):
            result = compare_word({"word": "kitchen", "start": 1, "end": 2, "probability": 1},
                                  tokens, np.ones(32000, dtype=np.float32))
        self.assertTrue(result["stress_mismatch_candidate"])

    def test_missing_phoneme_model_preserves_prosody_without_faking_ipa(self):
        with patch("ielts_ai.speaking.pronunciation.recognize_phonemes", side_effect=FileNotFoundError), \
             patch("ielts_ai.speaking.pronunciation.measure_prosody", return_value={"pitch_median_hz": 200}):
            result = analyze_pronunciation(np.zeros(16000, dtype=np.float32), 16000, [])
        self.assertEqual(result["status"], "PARTIAL")
        self.assertEqual(result["phonemes"]["status"], "UNAVAILABLE")
        self.assertEqual(result["word_stress"]["status"], "UNAVAILABLE")
        self.assertEqual(result["prosody"]["pitch_median_hz"], 200)

    def test_silence_has_no_pitch_and_falling_contour_is_measured(self):
        rate = 16000
        silence = measure_prosody(np.zeros(rate), rate, [])
        self.assertIsNone(silence["pitch_median_hz"])
        self.assertIsNone(silence["pitch_range_semitones"])
        times = np.arange(rate * 2) / rate
        falling = (0.1 * np.sin(2 * np.pi * (300 * times - 50 * times ** 2))).astype(np.float32)
        result = measure_prosody(falling, rate, [{"start": 0, "end": 2}])
        self.assertEqual(result["phrase_endings"][0]["contour"], "falling")

    def test_praat_pitch_matches_known_tone_and_rising_contour(self):
        rate = 16000
        times = np.arange(rate * 2) / rate
        tone = (0.1 * np.sin(2 * np.pi * 200 * times)).astype(np.float32)
        result = measure_prosody(tone, rate, [{"start": 0, "end": 2}])
        self.assertAlmostEqual(result["pitch_median_hz"], 200, delta=2)
        self.assertLess(result["pitch_range_semitones"], 0.1)
        rising = (0.1 * np.sin(2 * np.pi * (100 * times + 50 * times ** 2))).astype(np.float32)
        result = measure_prosody(rising, rate, [{"start": 0, "end": 2}])
        self.assertEqual(result["phrase_endings"][0]["contour"], "rising")

    def test_audio_scorer_schema_disallows_null_and_non_half_bands(self):
        payload = self._score()
        self.assertEqual(SpeakingAudioScoreResult.model_validate(payload).criteria["pronunciation"].band, 7)
        for invalid in (None, 7.2):
            payload["criteria"]["pronunciation"]["band"] = invalid
            with self.assertRaises(ValidationError):
                SpeakingAudioScoreResult.model_validate(payload)

    def test_audio_reviewer_cannot_drop_pronunciation_in_adjustment(self):
        payload = {"decision": "ADJUST", "criteria": self._score()["criteria"],
                   "pronunciation_status": "EXPERIMENTAL", "rationale": "Audio observations"}
        SpeakingAudioReviewerResult.model_validate(payload)
        payload["criteria"]["pronunciation"]["band"] = None
        with self.assertRaises(ValidationError):
            SpeakingAudioReviewerResult.model_validate(payload)
        payload["criteria"] = None
        with self.assertRaises(ValidationError):
            SpeakingAudioReviewerResult.model_validate(payload)

    def test_examiner_and_reviewer_select_numeric_audio_contract(self):
        schemas = []
        def complete(system, user, schema, **kwargs):
            schemas.append(schema)
            value = schema.model_validate(self._score()) if schema is SpeakingAudioScoreResult else schema(
                decision="CONFIRM", pronunciation_status="EXPERIMENTAL", rationale="Experimental audio analysis")
            return SimpleNamespace(value=value, attempt_count=1, repaired=False)
        llm = SimpleNamespace(complete_structured=complete)
        common = dict(responses=[], analyzer=SimpleNamespace(evidence=[], model_dump=lambda **kwargs: {}),
                      retrieval=SimpleNamespace(context="", document_ids=[]), pronunciation_evidence_available=True)
        examiner = SpeakingExaminerAgent(llm).run(**common).value
        SpeakingReviewerAgent(llm).run(**common, examiner=examiner, reason_codes=())
        self.assertEqual(schemas, [SpeakingAudioScoreResult, SpeakingAudioReviewerResult])

    @staticmethod
    def _score():
        return {"schema_version": "2.0", "skill": "speaking", "criteria": {
            name: {"band": 7, "confidence": 0.7, "evidence_ids": ["audio-1-asr_confidence"]}
            for name in SPEAKING_CRITERIA}, "retrieval_document_ids": [],
            "model_confidence": 0.7, "pronunciation_status": "EXPERIMENTAL"}


if __name__ == "__main__":
    unittest.main()
