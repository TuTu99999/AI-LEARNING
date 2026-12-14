import { useEffect, useRef, useState } from "react";
import { Alert, Button, Modal } from "react-bootstrap";
import { ArrowLeft, ArrowRight, Check, CheckCircle, ChevronDown, Download, Headphones, Pause, Play, RotateCcw, Volume2 } from "react-feather";
import LearningHeader from "../../components/layout/LearningHeader";
import { useAuth } from "../../context/AuthContext";
import useDictation from "../../hooks/useDictation.js";
import { accuracy, change, checkAnswer, completed, grade, maskedWords, newAttempt, retrySentence, revealAnswer, words } from "../../utils/dictation.js";
import { audioBlob } from "../../services/dictationService.js";
import "./DictationPage.css";

const levels = { EASY: "Dễ", MEDIUM: "Vừa", HARD: "Khó" };
const speedLabel = value => `${value}×`;

function Player({ owner, lesson, index, resetToken, onError }) {
  const audio = useRef(null);
  const [speed, setSpeed] = useState(1);
  const [expanded, setExpanded] = useState(false);
  const [playing, setPlaying] = useState(false);
  const [loading, setLoading] = useState(true);
  const [failure, setFailure] = useState(false);
  const [reload, setReload] = useState(0);
  useEffect(() => {
    const controller = new AbortController(); let url;
    const element = audio.current;
    setLoading(true); setPlaying(false); setFailure(false);
    audioBlob(owner, lesson.id, index, controller.signal).then(blob => {
      if (!controller.signal.aborted) { url = URL.createObjectURL(blob); element.src = url; element.load(); setLoading(false); }
    }).catch(() => { if (!controller.signal.aborted) { setFailure(true); setLoading(false); } });
    const pause = () => element.pause();
    document.addEventListener("visibilitychange", pause);
    return () => { controller.abort(); element.pause(); element.removeAttribute("src"); element.load(); if (url) URL.revokeObjectURL(url); document.removeEventListener("visibilitychange", pause); };
  }, [owner, lesson.id, index, reload, resetToken]);
  useEffect(() => { if (audio.current) { audio.current.playbackRate = speed; audio.current.preservesPitch = true; } }, [speed, loading]);
  async function toggle() {
    if (failure) { setReload(value => value + 1); return; }
    try { if (audio.current.paused) await audio.current.play(); else audio.current.pause(); }
    catch { onError("Chưa phát được audio. Hãy chạm phát lại."); }
  }
  return <div className="dictation-player">
    <audio ref={audio} onPlay={() => setPlaying(true)} onPause={() => setPlaying(false)} onEnded={() => setPlaying(false)} onError={() => { if (audio.current?.getAttribute("src")) setFailure(true); }} />
    <div className="dictation-transport"><button className="dictation-play" aria-label={failure ? "Tải lại audio" : playing ? "Dừng audio" : "Phát audio"} onClick={toggle} disabled={loading}>{failure ? <RotateCcw /> : playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>
      <div className={`dictation-wave ${playing ? "playing" : ""}`} aria-hidden="true">{[12,22,34,18,43,26,49,32,19,38,45,24,16,34,42,21,36,26,17,30,22,12].map((height, i) => <i key={i} style={{ height, animationDelay: `${i * 60}ms` }} />)}</div>
      <button className="dictation-speed" aria-label="Tốc độ phát" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>{speedLabel(speed)}<ChevronDown size={15} /></button>
    </div>
    <span className="dictation-audio-status" role="status">{loading ? "Đang tải audio…" : failure ? "Chưa tải được audio" : playing ? "Đang phát" : "Nghe câu này"}</span>
    {expanded && <div className="dictation-speeds" aria-label="Chọn tốc độ">{[.5,.75,1].map(value => <button key={value} aria-pressed={speed === value} onClick={() => { setSpeed(value); setExpanded(false); }}>{speedLabel(value)}</button>)}</div>}
  </div>;
}

export default function DictationPage() {
  const { user } = useAuth();
  return <DictationWorkspace key={user.username} owner={user.username} />;
}
function DictationWorkspace({ owner }) {
  const data = useDictation(owner);
  const { lessons, attempts, active, message, setMessage, update, select, save } = data;
  const [tab, setTab] = useState("lessons"), [level, setLevel] = useState("ALL"), [page, setPage] = useState(1);
  const [summary, setSummary] = useState(false), [feedback, setFeedback] = useState(null), [hint, setHint] = useState(0), [reveal, setReveal] = useState(false), [downloading, setDownloading] = useState(false);
  const [audioReset, setAudioReset] = useState(0);
  const lesson = lessons.find(row => row.id === active?.state.lessonId);
  const state = active?.state, index = state?.index || 0;
  const sentence = lesson?.sentences[index], checked = state?.checked[index];
  useEffect(() => { document.title = "Nghe chép chính tả | EasyEnglish"; }, []);
  function resetUi() { setHint(0); setFeedback(null); setSummary(false); setAudioReset(value => value + 1); }
  async function openLesson(row, fresh = false) {
    resetUi();
    // Wait only for local writes so a quick reopen cannot miss the saved draft.
    const stored = await import("../../services/dictationService.js").then(module => module.attempts(owner)).catch(() => attempts);
    const old = !fresh && stored.find(item => item.state.lessonId === row.id && !completed(item));
    save(old || newAttempt(row, crypto.randomUUID()));
  }
  function retry(at = index) { resetUi(); update(row => retrySentence(row, at)); }
  function move(at) { resetUi(); update(row => change(row, { index: at })); }
  function check() { const result = grade(sentence.text, state.answers[index]); setFeedback(result); update(row => checkAnswer(row, lesson)); }
  async function download() {
    if (downloading) return; setDownloading(true);
    try { for (let i = 0; i < lesson.sentences.length; i++) await audioBlob(owner, lesson.id, i); setMessage("Đã tải audio cả bài trên trình duyệt này."); }
    catch { setMessage("Chưa tải đủ audio. Hãy kiểm tra kết nối."); }
    finally { setDownloading(false); }
  }
  const list = tab === "lessons" ? lessons.filter(row => !row.archived && (level === "ALL" || row.level === level)) : attempts;
  const pages = Math.max(1, Math.ceil(list.length / 6));
  return <main className="learning-page dictation-page">
    <LearningHeader title="Nghe chép chính tả" label="Luyện nghe" icon={Headphones} />
    {message && <Alert variant="info" dismissible onClose={() => setMessage("")}>{message}</Alert>}
    {!active ? <>
      <div className="dictation-catalog-toolbar"><div className="dictation-tabs" role="tablist">{[["lessons","Bài học"],["history","Lịch sử học"]].map(([key,label]) => <button key={key} role="tab" aria-selected={tab === key} onClick={() => { setTab(key); setPage(1); }}>{label}</button>)}</div>
        {tab === "lessons" && <div className="dictation-levels" aria-label="Lọc trình độ">{[["ALL","Tất cả"],...Object.entries(levels)].map(([key,label]) => <button key={key} aria-pressed={level === key} onClick={() => { setLevel(key); setPage(1); }}>{label}</button>)}</div>}
      </div>
      <div className="dictation-lesson-grid">{list.slice((page-1)*6,page*6).map(row => {
        const item = tab === "lessons" ? row : lessons.find(value => value.id === row.state.lessonId);
        if (!item) return null;
        const draft = tab === "lessons" ? attempts.find(value => value.state.lessonId === item.id && !completed(value)) : row;
        return <article className="dictation-lesson" key={row.id}><div className="dictation-lesson-icon"><Headphones /></div><span className="dictation-level">{levels[item.level]}</span><h2>{item.title}</h2><p>{item.topic} · {item.sentences.length} câu</p>
          {tab === "history" && <><p className="dictation-history-score">Lần đầu: {accuracy(item,row.state,true)}% · Hiện tại: {accuracy(item,row.state)}%</p><small>{row.conflict ? "Có thay đổi trên thiết bị khác" : row.state.revision > (row.syncedRevision || 0) ? "Đã lưu trên trình duyệt · Chờ đồng bộ" : "Đã lưu lên tài khoản"}</small></>}
          <button className="dictation-start" onClick={() => { if (tab === "history") { resetUi(); select(row); setSummary(completed(row)); } else openLesson(item); }}>{tab === "history" && completed(row) ? "Xem kết quả" : draft ? `Tiếp tục câu ${draft.state.index+1}` : "Bắt đầu nghe"}<ArrowRight size={18} /></button></article>;
      })}</div>
      {!list.length && <div className="dictation-empty"><Headphones size={36} /><p>{tab === "lessons" ? "Chưa có bài nghe ở mức này." : "Chưa có lượt luyện nghe."}</p></div>}
      <div className="dictation-pagination"><button disabled={page <= 1} onClick={() => setPage(page-1)}>Trước</button><span>{page} / {pages}</span><button disabled={page >= pages} onClick={() => setPage(page+1)}>Sau</button></div>
      <button className="dictation-link" onClick={() => data.refresh()}>Cập nhật tiến độ</button>
      {attempts.some(row => row.conflict) && <button className="dictation-link" onClick={() => { if (window.confirm("Thay các lượt đang xung đột bằng bản trên tài khoản?")) data.refresh(true); }}>Dùng bản trên tài khoản</button>}
    </> : !lesson ? <Alert variant="warning">Chưa tải được nội dung bài này.<button onClick={() => select(null)}>Về bài học</button></Alert> : <>
      <div className="dictation-session-nav"><button onClick={() => { select(null); resetUi(); }}><ArrowLeft size={17} />Bài học</button><button onClick={() => openLesson(lesson,true)}><RotateCcw size={16} />Lượt mới</button></div>
      {summary ? <section className="dictation-summary"><div className="dictation-summary-hero"><CheckCircle size={38} /><h2>Hoàn thành bài nghe!</h2><strong>{accuracy(lesson,state,true)}%</strong><span>Độ chính xác lần đầu</span><p>Hiện tại: {accuracy(lesson,state)}% · {state.assisted.filter(Boolean).length} câu có trợ giúp</p></div>
        <div className="dictation-summary-list">{lesson.sentences.map((item,i) => <article key={i}><div><span>Câu {i+1}</span><p>{item.text}</p><small>{item.translation}</small></div><Button variant="outline-primary" onClick={() => retry(i)}><RotateCcw size={16} />Làm lại câu {i+1}</Button></article>)}</div>
        <Button onClick={() => openLesson(lesson,true)}>Bắt đầu lượt mới</Button></section> : <div className="dictation-workspace"><aside className="dictation-session-info"><span className="dictation-level">{levels[lesson.level]}</span><h2>{lesson.title}</h2><p>{lesson.topic}</p><div className="dictation-step-list">{lesson.sentences.map((_,i) => <button key={i} disabled={i > index && !state.checked[i]} aria-current={index === i ? "step" : undefined} onClick={() => move(i)}>{state.checked[i] ? <Check size={16} /> : i+1}<span>Câu {i+1}</span></button>)}</div><button className="dictation-download" onClick={download} disabled={downloading}><Download size={16} />{downloading ? "Đang tải…" : "Tải audio cả bài"}</button></aside>
        <section className="dictation-exercise" aria-label="Bài luyện nghe"><div className="dictation-question-meta"><span>CÂU {index+1} / {lesson.sentences.length}</span><span><Volume2 size={15} />{levels[lesson.level]}</span></div><div className="dictation-progress">{lesson.sentences.map((_,i) => <i key={i} className={i === index || state.checked[i] ? "done" : ""} />)}</div>
          <Player owner={owner} lesson={lesson} index={index} resetToken={audioReset} onError={setMessage} />
          <div className="dictation-input-card"><label htmlFor="dictation-answer">Bản chép của bạn</label><textarea id="dictation-answer" lang="en" autoComplete="off" spellCheck={false} placeholder="Nhập câu bạn nghe được…" maxLength={1000} value={state.answers[index]} disabled={checked} onChange={event => { setFeedback(null); const text=event.target.value; update(row => { const answers=[...row.state.answers]; answers[row.state.index]=text; return change(row,{answers}); }); }} />
            {!checked && <div className="dictation-helpers"><button onClick={() => { setHint(hint+1); update(row => { const assisted=[...row.state.assisted]; assisted[index]=true; return change(row,{assisted}); }); }}>Gợi ý</button><button onClick={() => setReveal(true)}>Xem đáp án</button></div>}
            {hint > 0 && !checked && <span className="dictation-hint">{words(sentence.text).slice(0,hint).join(" ")} …</span>}
          </div>
          {(feedback || checked) && <div className={`dictation-feedback ${checked ? "correct" : ""}`} role="status"><strong>{checked ? "Chính xác! 100%" : `${feedback.correct}/${feedback.expectedCount} từ đúng`}</strong>{!checked ? <><div className="dictation-word-list">{maskedWords(feedback).map((word,i) => <span key={i} className={word.kind.toLowerCase()} aria-label={word.kind === "MISSING" ? "Thiếu một từ" : `${word.label}: ${word.kind === "CORRECT" ? "đúng" : "cần sửa"}`}>{word.label}</span>)}</div><small>Xanh: đúng · Đỏ: cần sửa · ____: thiếu từ</small></> : <p>{sentence.translation}</p>}</div>}
          <div className="dictation-exercise-actions">{(checked || feedback) && <Button variant="outline-primary" onClick={() => retry()}><RotateCcw size={17} />Làm lại câu này</Button>}<Button onClick={() => checked ? completed(active) || index === lesson.sentences.length-1 ? setSummary(true) : move(index+1) : check()} disabled={!checked && !words(state.answers[index]).length}>{checked ? completed(active) || index === lesson.sentences.length-1 ? "Xem tổng kết" : "Câu tiếp theo" : "Kiểm tra"}{checked ? <ArrowRight size={17} /> : <Check size={17} />}</Button></div>
        </section></div>}
    </>}
    <Modal show={reveal} onHide={() => setReveal(false)} centered className="learning-modal dictation-reveal-modal"><Modal.Body><span className="dictation-reveal-icon"><Headphones size={26} /></span><h2>Mở đáp án câu này?</h2><p>Bạn vẫn có thể làm lại. Lần này sẽ được ghi nhận là có trợ giúp.</p><div className="dictation-reveal-actions"><Button variant="light" onClick={() => setReveal(false)}>Nghe tiếp</Button><Button onClick={() => { update(row => revealAnswer(row,lesson)); setFeedback(null); setReveal(false); }}>Xem đáp án</Button></div></Modal.Body></Modal>
  </main>;
}
