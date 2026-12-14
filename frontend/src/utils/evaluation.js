export const CRITERIA = {
  fluency_coherence: "Fluency & Coherence",
  task_achievement: "Task Achievement / Response",
  coherence_cohesion: "Coherence & Cohesion",
  lexical_resource: "Lexical Resource",
  grammatical_range_accuracy: "Grammatical Range & Accuracy",
  pronunciation: "Pronunciation",
};

export const halfBand = (value) => Math.round((Number(value) + Number.EPSILON) * 2) / 2;
export const bandLabel = (value) => typeof value === "number" ? value.toFixed(1) : "--";

export function writingOverall(tasks) {
  const valid = tasks.filter((task) => typeof task.band === "number");
  if (!valid.length) return null;
  return halfBand(valid.reduce((sum, task) => sum + task.band * (task.task === "task2" ? 2 : 1), 0) /
    valid.reduce((sum, task) => sum + (task.task === "task2" ? 2 : 1), 0));
}

export function parseFeedback(value) {
  if (!value) return {};
  if (typeof value === "object") return value;
  try {
    const parsed = JSON.parse(value);
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch { return {}; }
}

export function writingFeedbackFromAnswers(answers) {
  const stored = answers.map((answer) => ({ task: answer.question?.section, value: parseFeedback(answer.aiFeedback) }));
  const ready = stored.filter(({ value }) => value.feedbackStatus === "COMPLETED");
  if (!ready.length) return null;
  const comments = {};
  for (const { task, value } of ready) {
    const details = parseFeedback(value.detailedFeedback);
    for (const [key, text] of Object.entries(details)) comments[`${task}_${key}`] = text;
  }
  const collect = (key) => [...new Set(ready.flatMap(({ value }) => Array.isArray(value[key]) ? value[key] : []))];
  return { criterion_feedback: comments, strengths: collect("strengths"), priority_improvements: collect("areasForImprovement"), next_actions: collect("nextActions") };
}

export function needsPolling(job, { scoreOnly = false } = {}) {
  if (!job || ["QUEUED", "PREPROCESSING", "ANALYZING", "RETRIEVING", "SCORING", "REVIEWING"].includes(job.status)) return true;
  if (job.status === "COMPLETED" && !job.result) return true;
  if (scoreOnly && job.status === "COMPLETED" && [job.result?.overall_band, job.result?.language_band]
    .some((band) => typeof band === "number" && Number.isFinite(band) && band >= 0 && band <= 9)) return false;
  return job.status === "COMPLETED" && (
    (job.result?.score_status === "PROVISIONAL" && !job.result.review_error) ||
    ["QUEUED", "GENERATING"].includes(job.result?.feedback_status)
  );
}

export function mediaUrl(value, apiBase) {
  if (!value || typeof value !== "string") return value;
  try {
    const url = new URL(value);
    if (["10.0.2.2", "localhost", "127.0.0.1"].includes(url.hostname) && url.pathname.startsWith("/api/ielts/")) {
      const backend = new URL(apiBase, globalThis.window?.location?.origin || "http://localhost");
      url.host = backend.host;
      url.port = backend.port;
      url.protocol = backend.protocol;
    }
    return url.href;
  } catch { return value; }
}
