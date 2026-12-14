import unittest

from ielts_ai.speaking.pronunciation_feedback import build_pronunciation_feedback


class PronunciationFeedbackTests(unittest.TestCase):
    @staticmethod
    def _response(flag=None):
        word = {"word": "student", "start": 1.2, "end": 1.8,
                "observed_ipa": "s t u d ə n t", "expected_ipa": "s t ˈu d ə n t",
                "phoneme_mismatch_candidate": False, "stress_mismatch_candidate": flag,
                "expected_primary_stress": [1], "observed_primary_stress": [2],
                "vowel_prominence": [{"syllable": 1, "energy_dbfs": -20, "duration_ms": 40},
                                     {"syllable": 2, "energy_dbfs": -15, "duration_ms": 60}]}
        return {"part": "part2", "audio_features": {"pronunciation_analysis": {
            "phonemes": {"samples": [word]}, "word_stress": {"samples": [word]},
            "prosody": {"pitch_median_hz": 200, "pitch_range_semitones": 6,
                        "phrase_endings": [{"start": 5, "end": 5.8, "contour": "rising", "change_semitones": 2}]}}}}

    def test_observations_and_null_false_flags_are_not_invented_errors(self):
        for flag in (None, False):
            text = build_pronunciation_feedback([self._response(flag)], 7)
            self.assertIn("Pronunciation: 7.0", text)
            self.assertIn("Part 2", text)
            self.assertIn("không gắn cờ lỗi", text)
            self.assertNotIn("nghi vấn ở ‘student’", text)
            self.assertIn("-20.00 dBFS, 40.0 ms", text)
            self.assertIn("200.00 Hz", text)
            self.assertIn("5.00–5.80 giây", text)

    def test_flagged_stress_keeps_uncertainty_and_timestamp(self):
        text = build_pronunciation_feedback([self._response(True)], 6.5)
        self.assertIn("nghi vấn ở ‘student’ tại 1.20–1.80 giây", text)
        self.assertIn("Cần nghe lại để xác minh", text)

    def test_cues_include_the_detected_syllable_not_just_first_two(self):
        response = self._response(True)
        word = response["audio_features"]["pronunciation_analysis"]["word_stress"]["samples"][0]
        word["observed_primary_stress"] = [3]
        word["vowel_prominence"].append({"syllable": 3, "energy_dbfs": -10, "duration_ms": 80})
        text = build_pronunciation_feedback([response], 7)
        self.assertIn("âm tiết 3: -10.00 dBFS, 80.0 ms", text)

    def test_legacy_without_analysis_returns_none(self):
        self.assertIsNone(build_pronunciation_feedback([{"part": "part1"}], 6))

    def test_unavailable_analysis_does_not_fabricate_measurements(self):
        response = {"part": "part3", "audio_features": {"pronunciation_analysis": {"status": "PARTIAL"}}}
        text = build_pronunciation_feedback([response], None)
        self.assertIn("Pronunciation: --", text)
        self.assertIn("chưa đủ bằng chứng", text)
        self.assertIn("chưa đo được F0", text)
        self.assertNotIn("Hz", text)


if __name__ == "__main__":
    unittest.main()
