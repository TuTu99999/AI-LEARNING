"""Verify both Writing tasks are graded, weighted, saved and given feedback."""
import json
import os
import time
from pathlib import Path

import requests


def main():
    base = "http://localhost:8081/api"
    root = Path(__file__).resolve().parents[2]
    session = requests.Session()

    def call(method, path, **kwargs):
        response = session.request(method, base + path, timeout=240, **kwargs)
        assert response.ok, f"{method} {path}: HTTP {response.status_code}"
        return response.json().get("result")

    auth = call("POST", "/auth/login", json={"username": os.getenv("SMOKE_USERNAME", "admin"), "password": os.getenv("SMOKE_PASSWORD", "admin")})
    session.headers["Authorization"] = "Bearer " + auth["accessToken"]
    try:
        exam_id = call("GET", "/exams/list?pageSize=100")["items"][0]["id"]
        questions = sorted(call("GET", f"/questions/exam/{exam_id}/skill-type/WRITING"), key=lambda item: item["section"])
        attempt = call("POST", "/userexams", json={"examId": exam_id, "skillType": "WRITING"})
        attempt_id = next(part["id"] for part in attempt["parts"] if part["skillType"] == "WRITING")
        samples = (root / "ai-service/data/test_cases/writing_mock_01_samples.md").read_text(encoding="utf-8")
        tasks = []
        for number, question in enumerate(questions, 1):
            text = samples.split(f"## Task {number} prompt", 1)[1].split("### Target band 5.0", 1)[1].split("### Target band 6.0", 1)[0].strip()
            key = "integration-writing-both-" + str(time.time_ns())
            job = call("POST", "/evaluations/writing", json={"requestId": key, "idempotencyKey": key, "task": question["section"], "question": question["content"], "text": text})
            started = time.monotonic()
            while time.monotonic() - started < 240:
                job = call("GET", "/evaluations/" + job["jobId"])
                assert job["status"] not in ("FAILED", "REJECTED", "CANCELLED"), job.get("errorCode")
                result = job.get("result") or {}
                if job["status"] == "COMPLETED" and (result.get("score_status") == "FINAL" or result.get("review_error")):
                    break
                time.sleep(1)
            else:
                raise AssertionError("Writing grading timed out")
            criteria = result["criteria_scores"]
            tasks.append({"questionId": question["id"], "essayText": text, "wordCount": len(text.split()), "overallBand": result["overall_band"], "taskAchievement": criteria["task_achievement"], "coherenceCohesion": criteria["coherence_cohesion"], "lexicalResource": criteria["lexical_resource"], "grammaticalRange": criteria["grammatical_range_accuracy"], "detailedFeedback": "{}", "examinerFeedback": ""})
            print(f"Task {number}: {result['overall_band']}", flush=True)
        weighted = int(((tasks[0]["overallBand"] + 2 * tasks[1]["overallBand"]) / 3) * 2 + 0.5) / 2
        call("POST", "/userexamparts/writing/submit", json={"userExamPartId": attempt_id, "overallBand": weighted, "taskResults": tasks})
        feedback = call("POST", "/ielts/writing/feedback-by-exam-part", data={"userExamPartId": attempt_id})
        assert len(feedback["criterion_feedback"]) >= 4
        answers = call("GET", f"/useranswers/answers/{attempt_id}")
        assert len(answers) == 2
        assert {answer["question"]["section"] for answer in answers} == {"task1", "task2"}
        assert all(json.loads(answer["aiFeedback"])["feedbackStatus"] == "COMPLETED" for answer in answers)
        report = {"status": "PASS", "checks": ["Both tasks graded", "Weighted score submitted", "On-demand feedback", "Both tasks and feedback in history"], "user_exam_part_id": attempt_id, "task_bands": [task["overallBand"] for task in tasks], "overall_band": weighted}
        (root / "backend-eng/logs/integration-writing.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
        print(json.dumps(report, indent=2), flush=True)
    finally:
        call("POST", "/auth/logout", json={key: auth[key] for key in ("accessToken", "refreshToken")})


if __name__ == "__main__":
    main()
