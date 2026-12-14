import http from "../utils/http";
import { DJANGO_BASE_URL } from "../utils/config";
import { pollEvaluation } from "../utils/evaluationPolling.js";
export { pollEvaluation, abortableDelay } from "../utils/evaluationPolling.js";

export async function gradeWriting({ task, question, text, attemptId, questionId, signal, onProgress }) {
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(JSON.stringify({ task, question, text, attemptId, questionId })));
  const key = `web-writing-${Array.from(new Uint8Array(hash)).map((value) => value.toString(16).padStart(2, "0")).join("")}`;
  const { data } = await http.post(`${DJANGO_BASE_URL}/evaluations/writing`, {
    requestId: key, idempotencyKey: key, task, question, text,
  }, { signal });
  const id = data.result?.jobId;
  if (!id) throw new Error("The backend did not return an evaluation job.");
  const job = await pollEvaluation(async () => {
    const response = await http.get(`${DJANGO_BASE_URL}/evaluations/${id}`, { signal });
    return response.data.result;
  }, { signal, onProgress });
  return job.result;
}

export async function requestWritingFeedback(attemptId, signal) {
  const { data } = await http.post(`${DJANGO_BASE_URL}/ielts/writing/feedback-by-exam-part`,
    new URLSearchParams({ userExamPartId: String(attemptId) }), { signal, timeout: 180000 });
  return data.result;
}
