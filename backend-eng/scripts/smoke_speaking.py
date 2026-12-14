"""Exercise audio upload, session grading, feedback and persisted history."""
import json
import os
import time
from pathlib import Path

import requests


def main():
    base = os.getenv("SMOKE_BASE_URL", "http://localhost:8081/api")
    root = Path(__file__).resolve().parents[2]
    session = requests.Session()
    requests.get(os.getenv("SMOKE_AI_HEALTH_URL", "http://localhost:5000/api/health"), timeout=90).raise_for_status()

    def call(method, path, **kwargs):
        response = session.request(method, base + path, timeout=240, **kwargs)
        assert response.ok, f"{method} {path}: HTTP {response.status_code}"
        return response.json().get("result")

    auth = call("POST", "/auth/login", json={"username": os.getenv("SMOKE_USERNAME", "admin"), "password": os.getenv("SMOKE_PASSWORD", "admin")})
    session.headers["Authorization"] = "Bearer " + auth["accessToken"]
    report = {"checks": []}
    try:
        exam_id = call("GET", "/exams/list?pageSize=100")["items"][0]["id"]
        questions = call("GET", f"/questions/exam/{exam_id}/skill-type/SPEAKING")
        attempt = call("POST", "/userexams", json={"examId": exam_id, "skillType": "SPEAKING"})
        attempt_id = next(part["id"] for part in attempt["parts"] if part["skillType"] == "SPEAKING")
        report["user_exam_part_id"] = attempt_id
        for index in range(1, 4):
            question = next(item for item in questions if item["section"] == f"part{index}")
            audio = root / f"ai-service/data/test_cases/speaking_mock_01_audio/mock01_band_6.0_part{index}.wav"
            started = time.monotonic()
            with audio.open("rb") as stream:
                result = call("POST", "/ielts/speaking/upload-part", data={"questionId": question["id"], "userExamPartId": attempt_id}, files={"file": (audio.name, stream, "audio/wav")})
            report["checks"].append({"check": f"Upload Part {index}", "seconds": round(time.monotonic() - started, 2), "status": "PASS"})
            print(f"Part {index} uploaded", flush=True)

        def poll(feedback=False):
            started = time.monotonic()
            while time.monotonic() - started < 240:
                job = call("GET", "/ielts/speaking/result-by-exam-part", params={"userExamPartId": attempt_id})
                assert job["status"] not in ("FAILED", "REJECTED", "CANCELLED"), f"Speaking failed: {job.get('errorCode')}"
                result = job.get("result") or {}
                if job["status"] == "COMPLETED" and (result.get("score_status") == "FINAL" or result.get("review_error")):
                    if not feedback or result.get("feedback_status") == "COMPLETED":
                        return result
                    assert result.get("feedback_status") != "FAILED", "Speaking feedback failed"
                time.sleep(1)
            raise AssertionError("Speaking job timed out")

        call("POST", "/ielts/speaking/complete-by-exam-part", data={"userExamPartId": attempt_id})
        result = poll()
        assert len(result.get("criteria_scores", {})) == 4 and result.get("overall_band") is not None
        report["band"] = result["overall_band"]
        report["criteria"] = result["criteria_scores"]
        report["checks"].append({"check": "Full session, four criteria", "status": "PASS"})
        call("POST", "/ielts/speaking/feedback-by-exam-part", data={"userExamPartId": attempt_id})
        result = poll(feedback=True)
        assert len(result["feedback"]["criterion_feedback"]) == 4
        report["checks"].append({"check": "On-demand feedback, four criteria", "status": "PASS"})
        answers = call("GET", f"/useranswers/answers/{attempt_id}")
        assert len(answers) == 3
        for answer in answers:
            stored = json.loads(answer["aiFeedback"])
            assert answer["answerText"] and answer["aiScore"] == result["overall_band"]
            assert stored["feedback_status"] == "COMPLETED"
        report["checks"].append({"check": "History stores all parts, score and feedback", "status": "PASS"})
        output = root / "backend-eng/logs/integration-speaking.json"
        output.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
    finally:
        call("POST", "/auth/logout", json={key: auth[key] for key in ("accessToken", "refreshToken")})


if __name__ == "__main__":
    main()
