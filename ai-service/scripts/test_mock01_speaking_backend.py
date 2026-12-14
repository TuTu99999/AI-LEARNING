"""Local Speaking upload/session/feedback/history integration smoke test."""
import argparse
import json
import time
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--username", default="codexflow20261006192206")
    parser.add_argument("--password", default="Test@123456")
    parser.add_argument("--base", default="http://localhost:8081/api")
    parser.add_argument("--output", default="backend-smoke.json")
    args = parser.parse_args()
    client = requests.Session()
    for retry in range(20):
        try:
            requests.get("http://localhost:5000/api/health", timeout=2).raise_for_status()
            break
        except requests.RequestException:
            if retry == 19:
                raise
            time.sleep(0.5)
    result = client.post(args.base + "/auth/login", json={"username": args.username, "password": args.password}, timeout=20)
    result.raise_for_status()
    client.headers["Authorization"] = "Bearer " + result.json()["result"]["token"]
    created = client.post(args.base + "/userexams", json={"examId": 168, "skillType": "SPEAKING"}, timeout=20)
    created.raise_for_status()
    attempt = created.json()["result"]["parts"][0]["id"]
    checks = []
    timings = {"upload_seconds": {}}
    def expect(name, actual, wanted):
        assert actual == wanted, f"{name}: {actual!r} != {wanted!r}"
        checks.append({"name": name, "passed": True})
        print(name + ": PASS", flush=True)

    response = client.post(args.base + "/ielts/speaking/complete-by-exam-part", data={"userExamPartId": attempt}, timeout=20)
    expect("incomplete session rejected", response.status_code, 400)
    for part, question_id in ((1, 5508), (2, 5511), (3, 5512)):
        audio = ROOT / "data/test_cases/speaking_mock_01_audio" / f"mock01_band_7.5_part{part}.wav"
        started = time.monotonic()
        with audio.open("rb") as handle:
            response = client.post(args.base + "/ielts/speaking/upload-part", data={"questionId": question_id, "userExamPartId": attempt}, files={"file": (audio.name, handle, "audio/wav")}, timeout=180)
        timings["upload_seconds"][f"part{part}"] = round(time.monotonic() - started, 3)
        expect(f"Part {part} audio upload", response.status_code, 200)
        expect(f"Part {part} transcription stored", response.json()["result"]["status"], "TRANSCRIBED")
        stored = client.get(args.base + f"/useranswers/answers/{attempt}", timeout=20)
        stored.raise_for_status()
        metadata = [json.loads(answer["aiFeedback"]) for answer in stored.json()["result"]]
        analysis = next(item for item in metadata if item["part"] == f"part{part}")["audio_features"]["pronunciation_analysis"]
        expect(f"Part {part} phonemes analyzed", analysis["phonemes"]["status"], "EXPERIMENTAL")
        expect(f"Part {part} IPA word evidence present", analysis["phonemes"]["words_compared"] > 0, True)
        expect(f"Part {part} pitch measured", analysis["prosody"]["pitch_median_hz"] is not None, True)
    started = time.monotonic()
    response = client.post(args.base + "/ielts/speaking/complete-by-exam-part", data={"userExamPartId": attempt}, timeout=20)
    expect("full session creates job", response.status_code, 200)
    job_id = response.json()["result"]["jobId"]
    deadline = time.monotonic() + 300
    while time.monotonic() < deadline:
        response = client.get(args.base + "/ielts/speaking/result-by-exam-part", params={"userExamPartId": attempt}, timeout=20)
        response.raise_for_status()
        job = response.json()["result"]
        if (job.get("result") or {}).get("overall_band") is not None:
            timings.setdefault("first_score_seconds", round(time.monotonic() - started, 3))
        if job["status"] in {"FAILED", "REJECTED", "CANCELLED"}:
            raise RuntimeError(json.dumps(job, ensure_ascii=False))
        if job["status"] == "COMPLETED" and job["result"].get("score_status") == "FINAL":
            break
        time.sleep(1)
    else:
        raise TimeoutError("Session score did not finish")
    expect("score covers Part 1/2/3", job["result"]["covered_parts"], ["part1", "part2", "part3"])
    expect("all four criteria have numeric bands", len(job["result"]["criteria_scores"]) == 4 and
           all(isinstance(band, (int, float)) for band in job["result"]["criteria_scores"].values()), True)
    repeat = client.post(args.base + "/ielts/speaking/complete-by-exam-part", data={"userExamPartId": attempt}, timeout=20)
    expect("completion is idempotent", repeat.json()["result"]["jobId"], job_id)
    started = time.monotonic()
    response = client.post(args.base + "/ielts/speaking/feedback-by-exam-part", data={"userExamPartId": attempt}, timeout=20)
    expect("request feedback", response.status_code, 200)
    deadline = time.monotonic() + 180
    while time.monotonic() < deadline:
        response = client.get(args.base + "/ielts/speaking/result-by-exam-part", params={"userExamPartId": attempt}, timeout=20)
        response.raise_for_status()
        job = response.json()["result"]
        status = job["result"].get("feedback_status")
        if status == "FAILED":
            raise RuntimeError(json.dumps(job, ensure_ascii=False))
        if status == "COMPLETED":
            timings["feedback_seconds"] = round(time.monotonic() - started, 3)
            break
        time.sleep(1)
    else:
        raise TimeoutError("Feedback did not finish")
    expect("four feedback criteria", sorted(job["result"]["feedback"]["criterion_feedback"]), sorted(["fluency_coherence", "lexical_resource", "grammatical_range_accuracy", "pronunciation"]))
    history = client.get(args.base + f"/useranswers/answers/{attempt}", timeout=20)
    history.raise_for_status()
    answers = history.json()["result"]
    expect("history retains three answers", len(answers), 3)
    expect("history persists feedback for every part", all(json.loads(answer["aiFeedback"])["feedback_status"] == "COMPLETED" for answer in answers), True)
    expect("history retains pronunciation analysis", all(
        json.loads(answer["aiFeedback"])["audio_features"]["pronunciation_analysis"]["phonemes"]["words_compared"] > 0
        for answer in answers), True)
    unauthorized = requests.get(args.base + "/ielts/speaking/result-by-exam-part", params={"userExamPartId": attempt}, timeout=20)
    expect("anonymous blocked", unauthorized.status_code, 401)
    other = requests.Session()
    login = other.post(args.base + "/auth/login", json={"username": "admin", "password": "admin"}, timeout=20)
    login.raise_for_status()
    other.headers["Authorization"] = "Bearer " + login.json()["result"]["token"]
    forbidden = other.get(args.base + "/ielts/speaking/result-by-exam-part", params={"userExamPartId": attempt}, timeout=20)
    expect("different account cannot view session", forbidden.status_code, 404)
    path = ROOT / "evals/reports/speaking_mock01" / args.output
    path.write_text(json.dumps({"attempt_id": attempt, "job_id": job_id, "checks": checks, "timings": timings, "result": job["result"]}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Saved {path.name}; userExamPartId={attempt}", flush=True)


if __name__ == "__main__":
    main()
