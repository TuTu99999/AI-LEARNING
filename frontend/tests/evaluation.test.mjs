import test from "node:test";
import assert from "node:assert/strict";
import { writingOverall, needsPolling, parseFeedback, mediaUrl, bandLabel, writingFeedbackFromAnswers } from "../src/utils/evaluation.js";

test("Writing weights Task 2 twice and rounds to half bands", () => {
  assert.equal(writingOverall([{ task: "task1", band: 5 }, { task: "task2", band: 8 }]), 7);
  assert.equal(writingOverall([{ task: "task1", band: 8 }, { task: "task2", band: 5 }]), 6);
  assert.equal(writingOverall([]), null);
});

test("polling follows score review and feedback independently", () => {
  for (const status of ["QUEUED", "PREPROCESSING", "SCORING", "REVIEWING"]) assert.equal(needsPolling({ status }), true);
  assert.equal(needsPolling({ status: "COMPLETED", result: { score_status: "PROVISIONAL" } }), true);
  assert.equal(needsPolling({ status: "COMPLETED", result: { score_status: "PROVISIONAL", review_error: "Unavailable" } }), false);
  assert.equal(needsPolling({ status: "COMPLETED", result: { score_status: "FINAL", feedback_status: "GENERATING" } }), true);
  assert.equal(needsPolling({ status: "COMPLETED", result: { score_status: "FINAL", feedback_status: "NOT_REQUESTED" } }), false);
  assert.equal(needsPolling({ status: "FAILED" }), false);
});

test("score-only polling returns provisional scores while detail keeps following review", () => {
  const job = { status: "COMPLETED", result: { overall_band: 6.5, score_status: "PROVISIONAL" } };
  assert.equal(needsPolling(job, { scoreOnly: true }), false);
  assert.equal(needsPolling(job), true);
  assert.equal(needsPolling({ status: "SCORING" }, { scoreOnly: true }), true);
  assert.equal(needsPolling({ status: "COMPLETED" }, { scoreOnly: true }), true);
  assert.equal(needsPolling({ ...job, result: { overall_band: NaN, score_status: "PROVISIONAL" } }, { scoreOnly: true }), true);
  assert.equal(needsPolling({ ...job, result: { language_band: 6, score_status: "PROVISIONAL" } }, { scoreOnly: true }), false);
});

test("stored feedback accepts JSON and safely ignores malformed legacy text", () => {
  assert.deepEqual(parseFeedback('{"strengths":["Clear overview"]}'), { strengths: ["Clear overview"] });
  assert.deepEqual(parseFeedback("invalid"), {});
  assert.deepEqual(parseFeedback(null), {});
  assert.deepEqual(parseFeedback("null"), {});
});

test("Writing history restores feedback for both tasks from backend storage", () => {
  const answers = ["task1", "task2"].map((task) => ({ question: { section: task }, aiFeedback: JSON.stringify({ feedbackStatus: "COMPLETED", detailedFeedback: { taskAchievement: task }, strengths: ["Clear"], nextActions: ["Practise"] }) }));
  const feedback = writingFeedbackFromAnswers(answers);
  assert.equal(feedback.criterion_feedback.task1_taskAchievement, "task1");
  assert.equal(feedback.criterion_feedback.task2_taskAchievement, "task2");
  assert.deepEqual(feedback.strengths, ["Clear"]);
  assert.equal(writingFeedbackFromAnswers([]), null);
});

test("web media uses the backend origin instead of the emulator address", () => {
  assert.equal(mediaUrl("http://10.0.2.2:8081/api/ielts/audio/a.mp3", "http://localhost:8081/api"), "http://localhost:8081/api/ielts/audio/a.mp3");
  assert.equal(mediaUrl("https://cdn.example.org/a.mp3", "http://localhost:8081/api"), "https://cdn.example.org/a.mp3");
  assert.equal(mediaUrl(null, "http://localhost:8081/api"), null);
  assert.equal(mediaUrl("http://10.0.2.2:8081/api/ielts/audio/a.mp3", "/api"), "http://localhost/api/ielts/audio/a.mp3");
  assert.equal(bandLabel(7.5), "7.5");
});
