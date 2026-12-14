"""Command-line smoke test for the local faster-whisper transcriber."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from ielts_ai.config import Settings
from ielts_ai.transcription import Transcriber


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("audio", type=Path, nargs="?", default=Path("voice.mp3"))
    args = parser.parse_args()
    if not args.audio.is_file():
        parser.error(f"Audio file not found: {args.audio}")

    result = Transcriber(Settings()).transcribe(str(args.audio.resolve()))
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
