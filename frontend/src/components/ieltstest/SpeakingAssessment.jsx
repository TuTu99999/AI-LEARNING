import { Alert, Badge, Button, Card } from "react-bootstrap";
import { bandLabel, CRITERIA } from "../../utils/evaluation";

export default function SpeakingAssessment({ result, onFeedback, busy = false }) {
  if (!result) return null;
  const feedback = result.feedback;
  return <Card body className="my-3">
    <h3>Speaking: {bandLabel(result.overall_band ?? result.language_band)}</h3>
    <Badge bg={result.score_status === "PROVISIONAL" ? "warning" : "success"}>{result.score_status || "FINAL"}</Badge>
    {result.overall_band == null && <p>Language estimate from three criteria; pronunciation evidence is insufficient.</p>}
    {["fluency_coherence", "lexical_resource", "grammatical_range_accuracy", "pronunciation"].map((name) => <section key={name} className="mt-3">
      <strong>{CRITERIA[name]}: {bandLabel(result.criteria_scores?.[name])}</strong>
      {feedback?.criterion_feedback?.[name] && <p style={{ whiteSpace: "pre-wrap" }}>{feedback.criterion_feedback[name]}</p>}
    </section>)}
    {result.review_error && <Alert variant="warning">Review could not finish. This score is still provisional.</Alert>}
    {feedback && [["Strengths", feedback.strengths], ["Priority improvements", feedback.priority_improvements], ["Next actions", feedback.next_actions]]
      .map(([label, items]) => items?.length > 0 && <section key={label}><h5>{label}</h5><ul>{items.map((item, index) => <li key={index}>{item}</li>)}</ul></section>)}
    {!feedback && onFeedback && <Button className="mt-3" onClick={onFeedback} disabled={busy || ["QUEUED", "GENERATING"].includes(result.feedback_status)}>
      {busy || ["QUEUED", "GENERATING"].includes(result.feedback_status) ? "Generating feedback..." : "Request feedback"}
    </Button>}
  </Card>;
}
