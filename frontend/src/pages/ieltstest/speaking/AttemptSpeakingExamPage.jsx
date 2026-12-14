import { useEffect, useRef, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { Alert, Button, ButtonGroup, Card, Container, Form, Spinner } from "react-bootstrap";
import { getSpeakingQuestionsByExamId } from "../../../services/examService";
import { startSkillAttempt } from "../../../services/attemptService";
import { completeSpeaking, getSpeakingJob, requestSpeakingFeedback, uploadSpeakingPart } from "../../../services/speakingService";
import { pollEvaluation } from "../../../services/evaluationService";
import SpeakingAssessment from "../../../components/ieltstest/SpeakingAssessment";

const PARTS = ["part1", "part2", "part3"];
const errorMessage = (error) => error.response?.data?.message || error.message || "Please try again.";

export default function AttemptSpeakingExamPage() {
  const { examId } = useParams();
  const [params] = useSearchParams();
  const fullTest = params.get("fullTest") === "true";
  const [attempt, setAttempt] = useState(null);
  const [questions, setQuestions] = useState([]);
  const [part, setPart] = useState("part1");
  const [files, setFiles] = useState({});
  const [saved, setSaved] = useState({});
  const [preview, setPreview] = useState("");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [recording, setRecording] = useState(false);
  const [result, setResult] = useState(null);
  const [error, setError] = useState(null);
  const recorder = useRef(null);
  const mounted = useRef(false);
  const controller = useRef(null);

  useEffect(() => {
    mounted.current = true;
    controller.current = new AbortController();
    async function initialize() {
      try {
        const response = await getSpeakingQuestionsByExamId(Number(examId));
        const values = response.result || [];
        if (!PARTS.every((name) => values.some((question) => question.section === name))) throw new Error("This Speaking exam must contain Parts 1, 2 and 3.");
        const active = await startSkillAttempt(examId, "SPEAKING", fullTest);
        if (mounted.current) { setQuestions(values); setAttempt(active); }
      } catch (failure) { if (mounted.current) setError(errorMessage(failure)); }
      finally { if (mounted.current) setLoading(false); }
    }
    initialize();
    return () => {
      mounted.current = false;
      controller.current.abort();
      if (recorder.current) {
        recorder.current.onstop = null;
        if (recorder.current.state !== "inactive") recorder.current.stop();
        recorder.current.stream.getTracks().forEach((track) => track.stop());
      }
    };
  }, [examId, fullTest]);

  useEffect(() => {
    if (!files[part]) { setPreview(""); return; }
    const url = URL.createObjectURL(files[part]);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [part, files]);

  // Show the first score immediately; final review updates independently of the button.
  useEffect(() => {
    if (!attempt?.part.id || result?.score_status !== "PROVISIONAL" || result?.review_error) return;
    const abort = new AbortController();
    pollEvaluation(() => getSpeakingJob(attempt.part.id, abort.signal), {
      signal: abort.signal,
      onProgress: (job) => { if (job.result && !abort.signal.aborted) setResult(job.result); },
    }).catch((failure) => { if (!abort.signal.aborted) setError(errorMessage(failure)); });
    return () => abort.abort();
  }, [attempt?.part.id, result?.score_status, Boolean(result?.review_error)]);

  function selectFile(file) {
    if (!file) return;
    if (file.size === 0 || file.size > 10 * 1024 * 1024) {
      setError("Choose a non-empty audio file up to 10 MB."); return;
    }
    setFiles((values) => ({ ...values, [part]: file }));
    setSaved((values) => ({ ...values, [part]: false }));
    setError(null);
  }

  async function startRecording() {
    if (recording || busy) return;
    setRecording(true);
    setError(null);
    let stream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mimeType = ["audio/webm;codecs=opus", "audio/mp4"].find((type) => MediaRecorder.isTypeSupported(type));
      const instance = new MediaRecorder(stream, mimeType ? { mimeType } : undefined);
      const chunks = [];
      const started = performance.now();
      instance.ondataavailable = (event) => { if (event.data.size) chunks.push(event.data); };
      instance.onstop = () => {
        stream.getTracks().forEach((track) => track.stop());
        if (!mounted.current) return;
        setRecording(false);
        if (performance.now() - started < 3000) { setError("Record at least 3 seconds of clear speech."); return; }
        const type = instance.mimeType || "audio/webm";
        selectFile(new File(chunks, `${part}.${type.includes("mp4") ? "m4a" : "webm"}`, { type }));
      };
      recorder.current = instance;
      instance.start();
    } catch (failure) {
      stream?.getTracks().forEach((track) => track.stop());
      setRecording(false);
      setError(`Cannot record audio: ${errorMessage(failure)}`);
    }
  }

  async function savePart() {
    if (!files[part] || !attempt || busy) return;
    setBusy(true); setError(null);
    try {
      const question = questions.find((item) => item.section === part);
      await uploadSpeakingPart(files[part], question.id, attempt.part.id, controller.current.signal);
      setSaved((values) => ({ ...values, [part]: true }));
      const next = PARTS[PARTS.indexOf(part) + 1];
      if (next) setPart(next);
    } catch (failure) { if (mounted.current) setError(errorMessage(failure)); }
    finally { if (mounted.current) setBusy(false); }
  }

  async function score(feedback = false) {
    if (busy || !attempt) return;
    setBusy(true); setError(null);
    const signal = controller.current.signal;
    try {
      const job = feedback ? await requestSpeakingFeedback(attempt.part.id, signal) : await completeSpeaking(attempt.part.id, signal);
      if (job.result) setResult(job.result);
      await pollEvaluation(() => getSpeakingJob(attempt.part.id, signal), {
        signal, scoreOnly: !feedback,
        onProgress: (current) => { if (current.result && mounted.current) setResult(current.result); },
      });
    } catch (failure) { if (mounted.current) setError(errorMessage(failure)); }
    finally { if (mounted.current) setBusy(false); }
  }

  if (loading) return <Container className="py-5"><Spinner animation="border" /> Loading Speaking...</Container>;
  return <Container className="py-4" style={{ maxWidth: 960 }}>
    <h2>IELTS Speaking</h2>
    {error && <Alert variant="danger">{error}</Alert>}
    <SpeakingAssessment result={result} busy={busy} onFeedback={() => score(true)} />
    {!result && <>
      <ButtonGroup className="mb-3">{PARTS.map((name) => <Button key={name} disabled={busy || recording} variant={part === name ? "primary" : "outline-primary"} onClick={() => setPart(name)}>
        {name.replace("part", "Part ")}{saved[name] ? " ✓" : ""}
      </Button>)}</ButtonGroup>
      <Card body>
        <h4>{part.replace("part", "Part ")}</h4>
        {questions.filter((question) => question.section === part).map((question, index) => <p key={question.id} style={{ whiteSpace: "pre-wrap" }}>
          {index + 1}. {String(question.content || "").replace(/<[^>]*>/g, " ")}
        </p>)}
        <p>Record or choose one audio file answering all questions of this part.</p>
        <Form.Control key={part} type="file" accept="audio/*" disabled={busy || recording} onChange={(event) => selectFile(event.target.files?.[0])} />
        {preview && <audio controls src={preview} className="my-3 w-100" />}
        <div className="d-flex flex-wrap gap-2 mt-3">
          <Button disabled={busy || recording} onClick={startRecording}>Start recording</Button>
          <Button variant="danger" disabled={!recording} onClick={() => recorder.current?.state === "recording" && recorder.current.stop()}>Stop recording</Button>
          <Button variant="success" disabled={busy || recording || !files[part] || !attempt} onClick={savePart}>
            {busy ? "Processing audio..." : "Save part"}
          </Button>
        </div>
      </Card>
      <Button className="my-3" disabled={busy || recording || !PARTS.every((name) => saved[name])} onClick={() => score(false)}>
        {busy ? "Evaluating..." : "Submit all 3 parts & get score"}
      </Button>
    </>}
    {result && attempt && <div className="d-flex gap-2 my-3">
      <Button as={Link} to={`/ieltstest/speaking/result/${attempt.part.id}`}>View details</Button>
      {fullTest && <Button as={Link} to={`/ieltstest/fulltest/result/${attempt.exam.id}`}>Full test result</Button>}
    </div>}
    <Button variant="link" as={Link} to="/history">History</Button>
  </Container>;
}
