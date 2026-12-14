"""Check the real local backend contract without exposing tokens or changing accounts."""
import argparse
import json
import os
import time
from pathlib import Path

import requests


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:8081/api")
    parser.add_argument("--ai", default="http://localhost:5000/api")
    parser.add_argument("--score-writing", action="store_true")
    args = parser.parse_args()
    session = requests.Session()
    checks = []

    def call(method, path, **kwargs):
        response = session.request(method, args.base + path, timeout=40, **kwargs)
        if not response.ok:
            raise AssertionError(f"{method} {path}: HTTP {response.status_code}")
        return response.json().get("result")

    health = requests.get(args.ai + "/health", timeout=90)
    assert health.ok and health.json()["status"] == "healthy"
    checks.append({"check": "AI health", "status": "PASS"})
    auth = call("POST", "/auth/login", json={
        "username": os.getenv("SMOKE_USERNAME", "admin"),
        "password": os.getenv("SMOKE_PASSWORD", "admin"),
    })
    assert auth.get("accessToken") and auth.get("refreshToken") and auth.get("userId")
    session.headers["Authorization"] = "Bearer " + auth["accessToken"]
    profile = call("GET", "/users/myInfo")
    assert profile.get("id") == auth["userId"]
    checks.append({"check": "Login and profile", "status": "PASS"})
    cors = session.options(args.base + "/users/myInfo", headers={"Origin": "http://localhost:5173", "Access-Control-Request-Method": "GET"}, timeout=10)
    assert cors.headers.get("Access-Control-Allow-Origin") == "http://localhost:5173"
    checks.append({"check": "Web CORS", "status": "PASS"})
    exams = call("GET", "/exams/list?pageSize=100")["items"]
    assert len(exams) >= 5
    for exam in exams[:5]:
        counts = {}
        for skill in ("READING", "LISTENING", "WRITING", "SPEAKING"):
            questions = call("GET", f"/questions/exam/{exam['id']}/skill-type/{skill}")
            assert questions, f"Missing {skill} questions in exam {exam['id']}"
            if skill == "WRITING":
                assert {item["section"] for item in questions} == {"task1", "task2"}
            if skill == "SPEAKING":
                assert {item["section"] for item in questions} == {"part1", "part2", "part3"}
            counts[skill] = len(questions)
        checks.append({"check": f"Exam {exam['id']} four skills", "status": "PASS", "counts": counts})

    if args.score_writing:
        root = Path(__file__).resolve().parents[2]
        samples = (root / "ai-service/data/test_cases/writing_mock_01_samples.md").read_text(encoding="utf-8")
        essay = samples.split("### Target band 5.0", 1)[1].split("### Target band 6.0", 1)[0].strip()
        question = call("GET", f"/questions/exam/{exams[0]['id']}/skill-type/WRITING")[0]
        request_id = "integration-writing-" + str(time.time_ns())
        job = call("POST", "/evaluations/writing", json={"requestId": request_id, "idempotencyKey": request_id, "task": "task1", "question": question["content"], "text": essay})
        started = time.monotonic()
        while time.monotonic() - started < 240:
            job = call("GET", "/evaluations/" + job["jobId"])
            if job["status"] in ("FAILED", "REJECTED", "CANCELLED"):
                raise AssertionError(f"Writing job ended with {job['status']}: {job.get('errorCode')}")
            if job["status"] == "COMPLETED":
                result = job["result"]
                assert result.get("overall_band") is not None and len(result.get("criteria_scores", {})) == 4
                checks.append({"check": "Backend to AI Writing", "status": "PASS", "band": result["overall_band"], "cache_hit": job.get("attemptCount") == 0, "elapsed_seconds": round(time.monotonic() - started, 2)})
                break
            time.sleep(1)
        else:
            raise AssertionError("Writing evaluation timed out")

    refreshed = call("POST", "/auth/refresh", json={"token": auth["refreshToken"]})
    assert refreshed["accessToken"] != auth["accessToken"]
    assert refreshed["refreshToken"] != auth["refreshToken"]
    rejected = session.post(args.base + "/auth/refresh", json={"token": auth["refreshToken"]}, timeout=20)
    assert rejected.status_code in (400, 401, 403)
    session.headers["Authorization"] = "Bearer " + refreshed["accessToken"]
    call("GET", "/users/myInfo")
    call("POST", "/auth/logout", json={"accessToken": refreshed["accessToken"], "refreshToken": refreshed["refreshToken"]})
    invalid = session.get(args.base + "/users/myInfo", timeout=20)
    assert invalid.status_code in (401, 403)
    checks.append({"check": "Refresh rotation and logout invalidate tokens", "status": "PASS"})
    report = Path(__file__).resolve().parents[1] / "logs/integration-smoke.json"
    report.write_text(json.dumps(checks, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(checks, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
