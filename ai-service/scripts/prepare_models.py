"""Prepare downloadable inference assets instead of committing model binaries."""
from __future__ import annotations

import argparse
import runpy
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check() -> bool:
    checks = {
        "embedding": any((ROOT / "models/embedding").rglob("*.onnx")),
        "whisper": any((ROOT / "models/whisper").rglob("model.bin")),
        "pronunciation": (ROOT / "models/pronunciation/onnx/model_q4.onnx").is_file(),
    }
    for name, ready in checks.items():
        print(f"{name}: {'ready' if ready else 'missing'}")
    return all(checks.values())


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Check files without downloading anything")
    args = parser.parse_args()
    if args.check:
        raise SystemExit(0 if check() else 1)
    from fastembed import TextEmbedding
    from faster_whisper import WhisperModel

    # Match the default models used by the service and Docker image.
    model = TextEmbedding(model_name="sentence-transformers/all-MiniLM-L6-v2",
                          cache_dir=str(ROOT / "models/embedding"), threads=2)
    list(model.embed(["EasyEnglish model preparation"]))
    del model
    whisper = WhisperModel("base", device="cpu", compute_type="int8", cpu_threads=2,
                           download_root=str(ROOT / "models/whisper"))
    del whisper
    runpy.run_path(str(ROOT / "scripts/setup_pronunciation.py"), run_name="__main__")
    if not check():
        raise SystemExit("One or more model assets are missing")


if __name__ == "__main__":
    main()
