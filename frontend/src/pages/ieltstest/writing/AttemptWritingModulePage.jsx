import { useEffect, useRef, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { Alert, Badge, Button, ButtonGroup, Card, Container, Form, Spinner } from "react-bootstrap";
import { getExamParts, getWritingQuestionsByExamId, submitWritingExam } from "../../../services/examService";
import { startSkillAttempt } from "../../../services/attemptService";
import { gradeWriting, requestWritingFeedback } from "../../../services/evaluationService";
import { bandLabel, writingOverall } from "../../../utils/evaluation";
import WritingFeedback from "../../../components/ieltstest/WritingFeedback";

const countWords = (value = "") => value.trim() ? value.trim().split(/\s+/).length : 0;
const errorMessage = (failure) => failure.response?.data?.message || failure.message || "Please try again.";

function taskSubmission(question, text, result) {
  const criteria = result.criteria_scores;
  return {
    questionId: question.id, essayText: text, wordCount: countWords(text),
    overallBand: result.overall_band,
    taskAchievement: criteria.task_achievement ?? criteria.task_response,
    coherenceCohesion: criteria.coherence_cohesion, lexicalResource: criteria.lexical_resource,
    grammaticalRange: criteria.grammatical_range_accuracy,
    detailedFeedback: JSON.stringify(result.detailed_feedback || {}),
    examinerFeedback: result.examiner_feedback || "",
    confidence: result.confidence, strengths: result.strengths,
    areasForImprovement: result.areas_for_improvement, evidence: result.evidence,
    review: result.review, retrievalDocumentIds: result.retrieval_document_ids,
    retrievalIndexVersion: result.retrieval_index_version,
  };
}

export default function AttemptWritingModulePage() {
  const { examId } = useParams();
  const [params] = useSearchParams();
  const fullTest = params.get("fullTest") === "true";
  const [attempt, setAttempt] = useState(null);
  const [questions, setQuestions] = useState([]);
  const [selected, setSelected] = useState(0);
  const [answers, setAnswers] = useState({});
  const [results, setResults] = useState({});
  const [overall, setOverall] = useState(null);
  const [feedback, setFeedback] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [feedbackBusy, setFeedbackBusy] = useState(false);
  const [error, setError] = useState(null);
  const [remaining, setRemaining] = useState(3600);
  const deadline = useRef(null);
  const controller = useRef(null);

  useEffect(() => {
    const abort = new AbortController(); controller.current = abort;
    async function initialize() {
      try {
        const [response, examParts] = await Promise.all([getWritingQuestionsByExamId(examId), getExamParts(Number(examId))]);
        const values = (response.result || []).filter((question) => ["task1", "task2"].includes(question.section))
          .sort((a, b) => a.section.localeCompare(b.section));
        if (values.length !== 2 || new Set(values.map((question) => question.section)).size !== 2) throw new Error("This Writing exam requires Task 1 and Task 2.");
        const active = await startSkillAttempt(examId, "WRITING", fullTest);
        const minutes = examParts.result?.find((part) => part.skillType === "WRITING")?.duration || 60;
        if (!abort.signal.aborted) {
          setQuestions(values); setAttempt(active); setRemaining(minutes * 60);
          deadline.current = Date.now() + minutes * 60000;
        }
      } catch (failure) { if (!abort.signal.aborted) setError(errorMessage(failure)); }
      finally { if (!abort.signal.aborted) setLoading(false); }
    }
    initialize();
    return () => abort.abort();
  }, [examId, fullTest]);

  useEffect(() => {
    if (loading || overall != null || busy) return;
    const timer = setInterval(() => setRemaining(Math.max(0, Math.ceil((deadline.current - Date.now()) / 1000))), 1000);
    return () => clearInterval(timer);
  }, [loading, overall, busy]);

  async function submit() {
    if (busy || !attempt || overall != null) return;
    if (questions.some((question) => countWords(answers[question.id]) < 20)) {
      setError("Write at least 20 words for each task before requesting an evaluation. IELTS targets are 150/250 words."); return;
    }
    setBusy(true); setError(null);
    const signal = controller.current.signal;
    try {
      const graded = await Promise.all(questions.map(async (question) => {
        const result = await gradeWriting({
          task: question.section, question: question.content, text: answers[question.id],
          attemptId: attempt.part.id, questionId: question.id, signal,
          onProgress: (job) => { if (job.result && !signal.aborted) setResults((values) => ({ ...values, [question.id]: job.result })); },
        });
        return { question, result };
      }));
      const weighted = writingOverall(graded.map(({ question, result }) => ({ task: question.section, band: result.overall_band })));
      const stored = await submitWritingExam(attempt.part.id, weighted,
        graded.map(({ question, result }) => taskSubmission(question, answers[question.id], result)));
      if (!signal.aborted) {
        setResults(Object.fromEntries(graded.map(({ question, result }) => [question.id, result])));
        setOverall(stored.result?.overallBand ?? weighted);
      }
    } catch (failure) { if (!signal.aborted) setError(errorMessage(failure)); }
    finally { if (!signal.aborted) setBusy(false); }
  }

  async function requestFeedback() {
    setFeedbackBusy(true); setError(null);
    try { setFeedback(await requestWritingFeedback(attempt.part.id, controller.current.signal)); }
    catch (failure) { if (!controller.current.signal.aborted) setError(errorMessage(failure)); }
    finally { if (!controller.current.signal.aborted) setFeedbackBusy(false); }
  }

  if (loading) return <Container className="py-5"><Spinner animation="border" /> Loading Writing...</Container>;
  const question = questions[selected];
  return <Container className="py-4" style={{ maxWidth: 1000 }}>
    <h2>IELTS Writing</h2>
    {error && <Alert variant="danger">{error}</Alert>}
    {overall == null && <Badge bg="secondary" className="mb-3">{Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")}</Badge>}
    {Object.entries(results).map(([id, result]) => <Alert key={id} variant="info">
      {questions.find((item) => String(item.id) === id)?.section.replace("task", "Task ")}: {bandLabel(result.overall_band)} ({result.score_status || "FINAL"})
    </Alert>)}
    {overall != null ? <>
      <Card body><h3>Writing band: {bandLabel(overall)}</h3><p>Task 2 has twice the weight of Task 1.</p>
        {!feedback && <Button onClick={requestFeedback} disabled={feedbackBusy}>{feedbackBusy ? "Generating feedback..." : "Request feedback"}</Button>}
      </Card>
      <WritingFeedback feedback={feedback} />
      <div className="d-flex gap-2 my-3">
        <Button as={Link} to={`/ieltstest/writing/result/${attempt.part.id}`}>View details</Button>
        {fullTest && <Button as={Link} to={`/ieltstest/attempt/speaking/${examId}?fullTest=true`}>Continue to Speaking</Button>}
      </div>
    </> : question && <>
      <ButtonGroup className="d-flex mb-3">{questions.map((item, index) => <Button key={item.id} variant={selected === index ? "primary" : "outline-primary"} onClick={() => setSelected(index)}>{item.section.replace("task", "Task ")}</Button>)}</ButtonGroup>
      <Card body>
        {question.imageUrl && <img src={question.imageUrl} alt="Writing task figure" style={{ maxWidth: "100%", maxHeight: 440, objectFit: "contain" }} />}
        <p style={{ whiteSpace: "pre-wrap" }}>{String(question.content || "").replace(/<[^>]*>/g, " ")}</p>
        <Form.Label>Your answer ({countWords(answers[question.id])} words)</Form.Label>
        <Form.Control as="textarea" rows={14} disabled={busy} value={answers[question.id] || ""} onChange={(event) => setAnswers((values) => ({ ...values, [question.id]: event.target.value }))} />
      </Card>
      {remaining === 0 && <Alert variant="warning">Time is up. Submit your answers to save and evaluate them.</Alert>}
      <Button className="my-3" disabled={busy || !attempt} onClick={submit}>{busy ? "Evaluating your tasks..." : "Submit both tasks"}</Button>
    </>}
    <Button variant="link" as={Link} to="/history">History</Button>
  </Container>;
}
