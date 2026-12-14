import { createUserExam, getUserExamById } from "./examService";

export async function startSkillAttempt(examId, skill, fullTest) {
  let exam;
  const saved = fullTest && sessionStorage.getItem(`fullTest_userExamId_${examId}`);
  if (saved) exam = (await getUserExamById(Number(saved))).result;
  if (!exam) exam = (await createUserExam(Number(examId), skill)).result;
  const part = exam?.parts?.find((item) => item.skillType === skill);
  if (!part) throw new Error(`No ${skill} attempt was returned by the backend.`);
  return { exam, part };
}
