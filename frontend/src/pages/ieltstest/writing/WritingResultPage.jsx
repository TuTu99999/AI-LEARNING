import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useParams } from "react-router-dom";
import { Alert, Button, Card, Container, Spinner } from "react-bootstrap";
import { getUserAnswers } from "../../../services/examService";
import { requestWritingFeedback } from "../../../services/evaluationService";
import { bandLabel, parseFeedback, writingOverall, writingFeedbackFromAnswers } from "../../../utils/evaluation";
import WritingFeedback from "../../../components/ieltstest/WritingFeedback";

export default function WritingResultPage() {
  const params = useParams(); const location = useLocation();
  const id = params.userExamPartId || location.state?.userExamPartId;
  const [answers, setAnswers] = useState([]);
  const [feedback, setFeedback] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const controller = useRef(null);

  useEffect(() => {
    const abort = new AbortController(); controller.current = abort;
    async function load() {
      try {
        if (!id) throw new Error("No Writing attempt was selected.");
        const { result = [] } = await getUserAnswers(id);
        if (abort.signal.aborted) return;
        setAnswers(result.sort((a, b) => String(a.question?.section).localeCompare(String(b.question?.section))));
        setFeedback(writingFeedbackFromAnswers(result));
      } catch (failure) { if (!abort.signal.aborted) setError(failure.response?.data?.message || failure.message); }
      finally { if (!abort.signal.aborted) setLoading(false); }
    }
    load(); return () => abort.abort();
  }, [id]);

  async function requestFeedback() {
    setBusy(true); setError(null);
    try {
      const value = await requestWritingFeedback(id, controller.current.signal);
      if (!controller.current.signal.aborted) setFeedback(value);
    } catch (failure) { if (!controller.current.signal.aborted) setError(failure.response?.data?.message || failure.message); }
    finally { if (!controller.current.signal.aborted) setBusy(false); }
  }

  const overall = writingOverall(answers.map((answer) => ({ task: answer.question?.section, band: answer.aiScore ?? answer.score })));
  return <Container className="py-4" style={{ maxWidth: 1000 }}>
    <h2>Writing details</h2>
    {loading && <Spinner animation="border" />}
    {error && <Alert variant="danger">{error}</Alert>}
    {answers.length > 0 && <Card body><h3>Writing band: {bandLabel(overall)}</h3>
      {!feedback && <Button onClick={requestFeedback} disabled={busy}>{busy ? "Generating feedback..." : "Request feedback"}</Button>}
    </Card>}
    <WritingFeedback feedback={feedback} />
    {answers.map((answer) => {
      const stored = parseFeedback(answer.aiFeedback);
      return <Card body key={answer.id} className="my-3">
        <h4>{answer.question?.section?.replace("task", "Task ")}: {bandLabel(answer.aiScore ?? answer.score)}</h4>
        <p style={{ whiteSpace: "pre-wrap" }}>{String(answer.question?.content || "").replace(/<[^>]*>/g, " ")}</p>
        <p>Task Achievement/Response: {bandLabel(stored.taskAchievement)} · Coherence: {bandLabel(stored.coherenceCohesion)} · Vocabulary: {bandLabel(stored.lexicalResource)} · Grammar: {bandLabel(stored.grammaticalRange)}</p>
        <h5>Your answer</h5><p style={{ whiteSpace: "pre-wrap" }}>{answer.answerText}</p>
      </Card>;
    })}
    <Button as={Link} to="/history">Back to history</Button>
  </Container>;
}
