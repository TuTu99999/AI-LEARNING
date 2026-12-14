import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useParams } from "react-router-dom";
import { Alert, Button, Card, Container, Spinner } from "react-bootstrap";
import { getUserAnswers } from "../../../services/examService";
import { getSpeakingJob, requestSpeakingFeedback } from "../../../services/speakingService";
import { pollEvaluation } from "../../../services/evaluationService";
import { parseFeedback } from "../../../utils/evaluation";
import SpeakingAssessment from "../../../components/ieltstest/SpeakingAssessment";

export default function SpeakingResultPage() {
  const params = useParams();
  const location = useLocation();
  const id = params.userExamPartId || location.state?.userExamPartId;
  const [answers, setAnswers] = useState([]);
  const [result, setResult] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const controller = useRef(null);

  useEffect(() => {
    const abort = new AbortController(); controller.current = abort;
    async function load() {
      try {
        if (!id) throw new Error("No Speaking attempt was selected.");
        const response = await getUserAnswers(id);
        const values = response.result || [];
        if (abort.signal.aborted) return;
        setAnswers(values.sort((a, b) => String(a.question?.section).localeCompare(String(b.question?.section))));
        const metadata = values.map((answer) => parseFeedback(answer.aiFeedback));
        setResult(metadata.find((item) => item.overall_band != null || item.language_band != null) || null);
        setLoading(false);
        if (metadata.some((item) => item.job_id)) await pollEvaluation(() => getSpeakingJob(id, abort.signal), {
          signal: abort.signal, onProgress: (job) => { if (job.result && !abort.signal.aborted) setResult(job.result); },
        });
      } catch (failure) { if (!abort.signal.aborted) setError(failure.response?.data?.message || failure.message); }
      finally { if (!abort.signal.aborted) setLoading(false); }
    }
    load();
    return () => abort.abort();
  }, [id]);

  async function feedback() {
    setBusy(true); setError(null);
    const signal = controller.current.signal;
    try {
      const job = await requestSpeakingFeedback(id, signal);
      if (job.result) setResult(job.result);
      await pollEvaluation(() => getSpeakingJob(id, signal), {
        signal, onProgress: (current) => { if (current.result && !signal.aborted) setResult(current.result); },
      });
    } catch (failure) { if (!signal.aborted) setError(failure.response?.data?.message || failure.message); }
    finally { if (!signal.aborted) setBusy(false); }
  }

  return <Container className="py-4" style={{ maxWidth: 960 }}>
    <h2>Speaking details</h2>
    {loading && <Spinner animation="border" />}
    {error && <Alert variant="danger">{error}</Alert>}
    <SpeakingAssessment result={result} onFeedback={answers.some((answer) => parseFeedback(answer.aiFeedback).job_id) ? feedback : null} busy={busy} />
    {answers.map((answer) => <Card body key={answer.id} className="mb-3">
      <h4>{answer.question?.section?.replace("part", "Part ")}</h4>
      <p style={{ whiteSpace: "pre-wrap" }}>{String(parseFeedback(answer.aiFeedback).question_text || answer.question?.content || "").replace(/<[^>]*>/g, " ")}</p>
      <h5>Transcript</h5><p style={{ whiteSpace: "pre-wrap" }}>{answer.answerText}</p>
    </Card>)}
    <Button as={Link} to="/history">Back to history</Button>
  </Container>;
}
