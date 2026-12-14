import http from "../utils/http";
import { DJANGO_BASE_URL } from "../utils/config";

const base = `${DJANGO_BASE_URL}/ielts/speaking`;

export async function uploadSpeakingPart(file, questionId, userExamPartId, signal) {
  const body = new FormData();
  body.append("file", file, file.name || "answer.webm");
  body.append("questionId", String(questionId));
  body.append("userExamPartId", String(userExamPartId));
  const { data } = await http.post(`${base}/upload-part`, body, { signal, timeout: 240000 });
  return data.result;
}

export async function completeSpeaking(userExamPartId, signal) {
  const { data } = await http.post(`${base}/complete-by-exam-part`,
    new URLSearchParams({ userExamPartId: String(userExamPartId) }), { signal });
  return data.result;
}

export async function getSpeakingJob(userExamPartId, signal) {
  const { data } = await http.get(`${base}/result-by-exam-part`, { params: { userExamPartId }, signal });
  return data.result;
}

export async function requestSpeakingFeedback(userExamPartId, signal) {
  const { data } = await http.post(`${base}/feedback-by-exam-part`,
    new URLSearchParams({ userExamPartId: String(userExamPartId) }), { signal });
  return data.result;
}
