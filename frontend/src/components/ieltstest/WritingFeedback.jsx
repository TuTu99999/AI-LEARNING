import { Card } from "react-bootstrap";
import { CRITERIA } from "../../utils/evaluation";

export default function WritingFeedback({ feedback }) {
  if (!feedback) return null;
  const comments = feedback.criterion_feedback || feedback.criterionFeedback || {};
  const labels = { ...CRITERIA, task1_task_achievement: "Task 1: Task Achievement", task2_task_response: "Task 2: Task Response" };
  for (const task of ["task1", "task2"]) {
    for (const [key, label] of Object.entries({ taskAchievement: "Task Achievement / Response", coherenceCohesion: "Coherence & Cohesion", lexicalResource: "Lexical Resource", grammaticalRange: "Grammatical Range & Accuracy" })) {
      labels[`${task}_${key}`] = `${task === "task1" ? "Task 1" : "Task 2"}: ${label}`;
    }
  }
  return <Card body className="my-3">
    <h4>Writing feedback</h4>
    {Object.entries(comments).map(([key, text]) => <section key={key}><strong>{labels[key] || key}</strong><p style={{ whiteSpace: "pre-wrap" }}>{text}</p></section>)}
    {[["Strengths", feedback.strengths], ["Priority improvements", feedback.priority_improvements], ["Next actions", feedback.next_actions]]
      .map(([label, items]) => items?.length > 0 && <section key={label}><h5>{label}</h5><ul>{items.map((item, index) => <li key={index}>{item}</li>)}</ul></section>)}
  </Card>;
}
