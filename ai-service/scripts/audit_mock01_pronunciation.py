"""Audit phonetic artifacts/contracts; synthetic targets are not human gold."""
from __future__ import annotations

import argparse
import json
import statistics
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from ielts_ai.speaking.audio_features import FEATURE_VERSION
from ielts_ai.speaking.pronunciation import WEAK_FORM_WORDS


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--run-id", default="speaking-mock01-phonetic-v4")
    args = parser.parse_args()
    directory = ROOT / "evals/reports/speaking_mock01"
    files = sorted((directory / "asr").glob("mock01_band_*_part*.json"))
    checks = []
    durations = []
    compared_words = 0

    def expect(name, condition):
        if not condition:
            raise AssertionError(name)
        checks.append({"name": name, "passed": True})

    expect("fifteen audio artifacts", len(files) == 15)
    for path in files:
        data = json.loads(path.read_text(encoding="utf-8"))
        features = data["audio_features"]
        analysis = features["pronunciation_analysis"]
        expect(path.stem + " current feature version", data["audio_feature_version"] == FEATURE_VERSION)
        expect(path.stem + " analyzed waveform", analysis["status"] == "EXPERIMENTAL")
        phonemes = analysis["phonemes"]
        expect(path.stem + " compared real word spans", phonemes["words_compared"] > 0)
        observations = phonemes["samples"] + phonemes["mismatch_candidates"] + analysis["word_stress"]["samples"]
        expect(path.stem + " timestamps bounded", all(0 <= word["start"] < word["end"] <= features["audio_duration_seconds"] for word in observations))
        expect(path.stem + " no weak-form correction candidates", all(
            word["word"] not in WEAK_FORM_WORDS for word in phonemes["mismatch_candidates"]))
        expect(path.stem + " measured voiced pitch", 65 <= analysis["prosody"]["pitch_median_hz"] <= 500)
        durations.append(analysis["elapsed_ms"])
        compared_words += phonemes["words_compared"]

    summary = json.loads((directory / f"{args.run_id}-summary.json").read_text(encoding="utf-8"))
    expect("five sessions scored", len(summary["rows"]) == 5)
    for row in summary["rows"]:
        job = json.loads((directory / f"{args.run_id}-{row['target']:.1f}.json").read_text(encoding="utf-8"))
        result = job["result"]
        expect(f"band target {row['target']} numeric four criteria", len(row["criteria"]) == 4 and
               all(isinstance(value, (int, float)) for value in row["criteria"].values()))
        expect(f"band target {row['target']} experimental label", result["pronunciation_status"] == "EXPERIMENTAL")
        expect(f"band target {row['target']} feedback completed", result["feedback_status"] == "COMPLETED")
        text = result["feedback"]["criterion_feedback"]["pronunciation"]
        expect(f"band target {row['target']} explains all parts and dimensions", all(
            term in text for term in ("Part 1", "Part 2", "Part 3", "Âm vị", "Trọng âm", "Ngữ điệu", "thử nghiệm")))
    output = {"run_id": args.run_id, "feature_version": FEATURE_VERSION, "checks": checks,
              "audio_count": len(files), "words_compared": compared_words,
              "phonetic_analysis_ms": {"min": min(durations), "median": statistics.median(durations),
                                       "mean": statistics.mean(durations), "max": max(durations)},
              "synthetic_target_comparison": {
                  "not_human_gold": True, "mae": statistics.mean(row["absolute_error"] for row in summary["rows"]),
                  "within_half_band": sum(row["within_0_5"] for row in summary["rows"]), "total": 5}}
    path = directory / f"{args.run_id}-audit.json"
    path.write_text(json.dumps(output, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({key: value for key, value in output.items() if key != "checks"}, ensure_ascii=False))
    print(f"{len(checks)} artifact checks PASS; {path.name}")


if __name__ == "__main__":
    main()
