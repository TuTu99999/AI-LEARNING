"""Reproducible audio -> ASR -> full-session score/feedback development evaluation.

Synthetic target bands are NOT human-certified ground truth. No target label is
sent to the Examiner. Transcripts are cached by file hash to avoid repeated ASR.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import time
from pathlib import Path

import requests
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ielts_ai.speaking.audio_features import FEATURE_VERSION, extract_audio_features

ROOT = Path(__file__).resolve().parents[1]


def save(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding="utf-8")


def wait_job(client, base, job_id, *, feedback=False, timeout=600):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        response = client.get(f"{base}/api/evaluations/{job_id}", timeout=20)
        response.raise_for_status()
        job = response.json()
        if job["status"] in {"FAILED", "CANCELLED", "TIMED_OUT"}:
            raise RuntimeError(json.dumps(job, ensure_ascii=False))
        result = job.get("result") or {}
        if job["status"] == "REJECTED" or result.get("status") == "REJECTED":
            return job
        if result.get("review_error") and not feedback:
            return job
        if job["status"] == "COMPLETED" and result.get("score_status") == "FINAL":
            if not feedback or result.get("feedback_status") in {"COMPLETED", "FAILED"}:
                return job
        time.sleep(2)
    raise TimeoutError(f"Job {job_id} timed out")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:5000")
    parser.add_argument("--transcribe-only", action="store_true")
    parser.add_argument("--parts-only", action="store_true", help="Score the 15 parts separately (practice estimates, no part weighting)")
    parser.add_argument("--run-id", default="speaking-mock01-v2")
    args = parser.parse_args()
    samples = json.loads((ROOT / "data/test_cases/speaking_mock_01_samples.json").read_text(encoding="utf-8"))
    output = ROOT / "evals/reports/speaking_mock01"
    client = requests.Session()
    rows = []
    for sample in samples["samples"]:
        band = sample["target_band"]
        responses = []
        asr_times = []
        for part in ("part1", "part2", "part3"):
            name = f"mock01_band_{band:.1f}_{part}"
            audio = ROOT / "data/test_cases/speaking_mock_01_audio" / f"{name}.wav"
            digest = hashlib.sha256(audio.read_bytes()).hexdigest()
            cached = output / "asr" / f"{name}.json"
            transcription = json.loads(cached.read_text(encoding="utf-8")) if cached.exists() else {}
            if transcription.get("audio_sha256") != digest:
                started = time.monotonic()
                with audio.open("rb") as handle:
                    response = client.post(f"{args.base}/api/speaking/transcribe", files={"audio": (audio.name, handle, "audio/wav")}, data={"part": part}, timeout=600)
                response.raise_for_status()
                transcription = {**response.json(), "audio_sha256": digest, "elapsed_seconds": round(time.monotonic() - started, 2)}
                save(cached, transcription)
            if transcription.get("audio_feature_version") != FEATURE_VERSION:
                transcription["audio_features"] = extract_audio_features(
                    audio, transcript=transcription["text"], segments=transcription["segments"],
                    asr_confidence=transcription["asr_confidence"]
                ).model_dump(mode="json")
                transcription["audio_feature_version"] = FEATURE_VERSION
                save(cached, transcription)
            print(f"{name}: {transcription['word_count']} words, ASR {transcription['asr_confidence']:.3f}, {transcription['elapsed_seconds']}s", flush=True)
            asr_times.append(transcription["elapsed_seconds"])
            responses.append({"part": part, "question": "\n".join(samples["questions"][part]), "text": transcription["text"], "duration": transcription["audio_features"]["audio_duration_seconds"], "audio_features": transcription["audio_features"]})
        if args.transcribe_only:
            continue
        if args.parts_only:
            pending = []
            for item in responses:
                identifier = f"{args.run_id}-{band:.1f}-{item['part']}"
                response = client.post(f"{args.base}/api/evaluations/speaking", json={
                    "requestId": identifier, "idempotencyKey": identifier,
                    "responses": [item], "evaluate_type": "single_part", "part": item["part"]
                }, timeout=30)
                response.raise_for_status()
                pending.append((identifier, response.json()["jobId"]))
            for identifier, job_id in pending:
                job = wait_job(client, args.base, job_id)
                retry_count = 0
                if (job.get("result") or {}).get("review_error"):
                    save(output / f"{identifier}-first-attempt.json", job)
                    retry_count = 1
                    item = next(item for item in responses if item["part"] == identifier.rsplit("-", 1)[-1])
                    response = client.post(f"{args.base}/api/evaluations/speaking", json={
                        "requestId": identifier + "-retry1", "idempotencyKey": identifier + "-retry1",
                        "responses": [item], "evaluate_type": "single_part", "part": item["part"]
                    }, timeout=30)
                    response.raise_for_status()
                    job_id = response.json()["jobId"]
                    job = wait_job(client, args.base, job_id)
                save(output / f"{identifier}.json", job)
                result = job["result"]
                row = {"target": band, "part": identifier.rsplit("-", 1)[-1],
                       "actual": result.get("overall_band"), "language_estimate": result.get("language_band"),
                       "pronunciation_status": result.get("pronunciation_status"), "criteria": result.get("criteria_scores"),
                       "timings_ms": result.get("timings_ms"), "job_id": job_id}
                row["review_retry_count"] = retry_count
                row["review_error"] = result.get("review_error")
                row["score_status"] = result.get("score_status")
                rows.append(row)
                print(json.dumps(row), flush=True)
                save(output / f"{args.run_id}-parts-summary.json", {"label_source": samples["label_source"], "warning": samples["note"], "rows": rows})
            continue
        identifier = f"{args.run_id}-{band:.1f}"
        response = client.post(f"{args.base}/api/evaluations/speaking", json={"requestId": identifier, "idempotencyKey": identifier, "responses": responses, "evaluate_type": "full"}, timeout=30)
        response.raise_for_status()
        job_id = response.json()["jobId"]
        job = wait_job(client, args.base, job_id)
        if job["result"].get("feedback_status") != "COMPLETED":
            response = client.post(f"{args.base}/api/evaluations/{job_id}/feedback", timeout=30)
            response.raise_for_status()
            job = wait_job(client, args.base, job_id, feedback=True)
        save(output / f"{identifier}.json", job)
        result = job["result"]
        actual = result.get("overall_band")
        row = {"target": band, "actual": actual, "absolute_error": round(abs(actual - band), 2) if actual is not None else None, "within_0_5": abs(actual - band) <= 0.5 if actual is not None else None, "criteria": result.get("criteria_scores"), "pronunciation_status": result.get("pronunciation_status"), "feedback_status": result.get("feedback_status"), "timings_ms": result.get("timings_ms"), "asr_seconds": asr_times, "job_id": job_id}
        row["language_estimate"] = result.get("language_band")
        row["score_scope"] = result.get("score_scope")
        rows.append(row)
        save(output / f"{args.run_id}-summary.json", {"label_source": samples["label_source"], "warning": samples["note"], "rows": rows})
        print(json.dumps(row), flush=True)


if __name__ == "__main__":
    main()
