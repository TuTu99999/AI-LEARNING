import unittest
from types import SimpleNamespace

from ielts_ai.transcription import Transcriber


class _FakeModel:
    def __init__(self):
        self.options = None

    def transcribe(self, _audio_path, **options):
        self.options = options
        segment = SimpleNamespace(
            text="A clear test response.",
            end=1.0,
            avg_logprob=-0.1,
            no_speech_prob=0.0,
            words=[],
            start=0.0,
        )
        info = SimpleNamespace(language="en", language_probability=0.99)
        return iter([segment]), info


class TranscriberTests(unittest.TestCase):
    def test_cpu_fast_path_uses_configured_greedy_decoding(self):
        settings = SimpleNamespace(
            whisper_beam_size=1,
            whisper_language="en",
        )
        model = _FakeModel()
        transcriber = Transcriber(settings)
        transcriber._model = model

        result = transcriber.transcribe("unused.wav")

        self.assertEqual(result["text"], "A clear test response.")
        self.assertEqual(model.options["beam_size"], 1)
        self.assertFalse(model.options["condition_on_previous_text"])
        self.assertTrue(model.options["word_timestamps"])


if __name__ == "__main__":
    unittest.main()
