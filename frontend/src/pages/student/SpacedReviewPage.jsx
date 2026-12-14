import { useCallback, useEffect, useRef, useState } from "react";
import { Alert, Button, Spinner } from "react-bootstrap";
import { ArrowRight, BookOpen, Check, CheckCircle, Clock, Layers, RotateCcw, Zap } from "react-feather";
import { Link } from "react-router-dom";
import { learningRequest as api } from "../../services/learningService.js";
import LearningHeader from "../../components/layout/LearningHeader";
import { syncVocabulary } from "../../services/notebookService.js";
import { useAuth } from "../../context/AuthContext";
import "./SpacedReviewPage.css";

const grades = [
  { key: "AGAIN", label: "Quên", className: "again" },
  { key: "HARD", label: "Khó", className: "hard" },
  { key: "GOOD", label: "Nhớ", className: "good" },
  { key: "EASY", label: "Dễ", className: "easy" },
];
const delayLabel = (seconds) => seconds < 3600 ? `${Math.ceil(seconds / 60)} phút`
  : seconds < 86400 ? `${Math.ceil(seconds / 3600)} giờ` : `${Math.ceil(seconds / 86400)} ngày`;
const dateLabel = (date) => new Date(date).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });

export default function SpacedReviewPage() {
  const { user } = useAuth();
  const [summary, setSummary] = useState(null);
  const [cards, setCards] = useState([]);
  const [revealed, setRevealed] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [, tick] = useState(0);
  const controller = useRef(null);
  const pending = useRef(false);
  const refreshing = useRef(false);
  const refreshSignal = useRef(null);
  const deadline = useRef(null);
  const card = cards[0];

  const applySummary = useCallback((value) => {
    setSummary(value);
    deadline.current = value.nextReviewAt
      ? performance.now() + Math.max(0, new Date(value.nextReviewAt) - new Date(value.serverTime || Date.now())) : null;
  }, []);

  const refresh = useCallback(async () => {
    if (!controller.current || controller.current.signal.aborted) return;
    const signal = controller.current.signal;
    if (refreshing.current && refreshSignal.current === signal) return;
    refreshSignal.current = signal;
    refreshing.current = true; setLoading(true);
    try {
      await syncVocabulary(user?.username);
      if (signal.aborted) return;
      const [value, due] = await Promise.all([
        api("get", "/learning/review/summary", null, signal),
        api("get", "/learning/review/due", null, signal),
      ]);
      if (!signal.aborted) { applySummary(value); setCards(due); setRevealed(null); setError(""); }
    } catch (failure) {
      if (!signal.aborted) setError(failure.response?.data?.message || "Chưa kết nối được. Hãy thử lại.");
    } finally {
      if (refreshSignal.current === signal) refreshing.current = false;
      if (!signal.aborted) setLoading(false);
    }
  }, [applySummary, user?.username]);

  useEffect(() => {
    controller.current = new AbortController();
    refresh();
    return () => controller.current?.abort();
  }, [refresh]);

  useEffect(() => {
    if (card || deadline.current === null) return;
    const timer = window.setInterval(() => {
      if (document.hidden) return;
      tick((value) => value + 1);
      if (!error && performance.now() >= deadline.current && !pending.current && !refreshing.current) refresh();
    }, 1000);
    return () => window.clearInterval(timer);
  }, [card, summary?.nextReviewAt, error, refresh]);

  async function reveal() {
    if (!card || pending.current || refreshing.current) return;
    const signal = controller.current.signal;
    pending.current = true; setBusy(true); setError("");
    try {
      const answer = await api("post", `/learning/review/${card.id}/reveal`, { reviewVersion: card.reviewVersion }, signal);
      if (!signal.aborted) setRevealed(answer);
    } catch (failure) {
      if (!signal.aborted) {
        setError(failure.response?.status === 409 ? "Thẻ đã thay đổi. Đang tải lại lịch ôn." : "Chưa hiện được nghĩa. Hãy thử lại.");
        if (failure.response?.status === 409) await refresh();
      }
    } finally { pending.current = false; if (!signal.aborted) setBusy(false); }
  }

  async function rate(rating) {
    if (!card || !revealed || pending.current || refreshing.current) return;
    const signal = controller.current.signal;
    pending.current = true; setBusy(true); setError("");
    try {
      const result = await api("post", `/learning/review/${card.id}/rate`, {
        reviewVersion: card.reviewVersion, attemptToken: revealed.attemptToken, rating,
      }, signal);
      if (!signal.aborted) {
        applySummary(result.summary); setCards((values) => values.filter((value) => value.id !== card.id)); setRevealed(null);
        await refresh();
      }
    } catch (failure) {
      if (!signal.aborted) {
        setError(failure.response?.status === 409 ? "Thẻ đã cập nhật. Đang tải lại lịch ôn." : "Chưa lưu được lượt ôn. Hãy thử lại.");
        if (failure.response?.status === 409) await refresh();
      }
    } finally { pending.current = false; if (!signal.aborted) setBusy(false); }
  }

  const secondsLeft = deadline.current === null ? null : Math.max(0, Math.ceil((deadline.current - performance.now()) / 1000));
  const nextLabel = secondsLeft !== null && secondsLeft < 86400
    ? `Ôn tiếp sau ${[Math.floor(secondsLeft / 3600), Math.floor(secondsLeft % 3600 / 60), secondsLeft % 60].map((value) => String(value).padStart(2, "0")).join(":")}`
    : summary?.nextReviewAt ? `Lượt ôn tiếp theo: ${dateLabel(summary.nextReviewAt)}` : "Bạn đã hoàn thành các từ đến hạn.";

  return <main className="learning-page spaced-review-page">
    <LearningHeader title="Mỗi ngày, nhớ thêm một chút" label="Ôn từ" icon={Layers} subtitle="Ôn đúng lúc, ghi nhớ lâu hơn."><Button as={Link} to="/stories" variant="outline-primary"><BookOpen size={16} /> Đọc song ngữ</Button></LearningHeader>
    {error && <Alert variant="danger" className="d-flex align-items-center justify-content-between gap-3">{error}<Button size="sm" variant="outline-danger" onClick={() => { setError(""); refresh(); }} disabled={busy || loading}>Thử lại</Button></Alert>}
    {(loading || busy) && <div className="text-center mb-3"><Spinner animation="border" size="sm" role="status"><span className="visually-hidden">Đang tải</span></Spinner></div>}
    <div className="review-workspace"><div className="review-main-column"><div className="review-session-title"><span className="learning-eyebrow">PHIÊN ÔN TẬP</span><span>{cards.length} từ trong lượt này</span></div>
    {card ? <section className="review-study-card">
      <div className="review-card-top"><span className="review-state">{card.reviewCount === 0 ? "Từ mới" : card.state === "REVIEW" ? "Ôn tập" : card.state === "RELEARNING" ? "Học lại" : "Đang học"}</span><span className="review-card-mark"><Layers size={18} /></span></div>
      <h1 className="review-term">{card.term}</h1>
      {card.pronunciation && <p className="review-pronunciation">{card.pronunciation}</p>}
      {card.example && <p className="review-example">{card.example}</p>}
      {!revealed ? <><p className="review-hint">Thử nhớ nghĩa trước khi mở đáp án.</p><Button className="review-reveal-button" onClick={reveal} disabled={busy || loading}>Hiện nghĩa <ArrowRight size={17} /></Button></>
        : <><div className="review-meaning">{revealed.meaning}</div><p className="review-hint text-start">Bạn nhớ từ này thế nào?</p>
          <div className="review-rating-grid">{grades.map((grade) => {
            const option = revealed.ratings.find((value) => value.rating === grade.key);
            return <button key={grade.key} type="button" className={`review-rating ${grade.className}`} disabled={busy || loading || !option} onClick={() => rate(grade.key)}>
              <strong>{grade.label}</strong><span>{option ? delayLabel(option.delaySeconds) : ""}</span>
            </button>;
          })}</div></>}
    </section> : !loading && <section className="review-study-card review-empty">
      <div className="review-empty-icon" aria-hidden="true"><CheckCircle size={30} /></div>
      <h3>{summary?.total === 0 ? "Chưa có từ để ôn" : "Đã ôn xong lượt này!"}</h3>
      <p>{summary?.total === 0 ? "Lưu từ khi đọc truyện hoặc hỏi chatbot để bắt đầu." : nextLabel}</p>
      {summary?.total === 0 ? <Button as={Link} to="/stories" className="review-reveal-button">Đọc truyện, thêm từ</Button>
        : <Button className="review-reveal-button" onClick={() => { setError(""); refresh(); }}>Kiểm tra lại</Button>}
    </section>}
    <p className="review-session-note"><RotateCcw size={13} /> Lịch ôn điều chỉnh theo mức độ bạn nhớ từng từ.</p></div>
    <aside className="review-sidebar"><section className="learning-panel review-summary"><h2>Hôm nay của bạn</h2><div className="review-stats">
      {[[summary?.due || 0, "Từ đến hạn", Clock], [summary?.reviewedToday || 0, "Đã ôn hôm nay", Check], [summary?.total || 0, "Từ đã lưu", BookOpen]].map(([value, label, Icon]) => <div key={label}><span className="review-stat-icon"><Icon size={17} /></span><span>{label}</span><strong>{value}</strong></div>)}
    </div></section><section className="review-tip"><span><Zap size={19} /></span><h2>Nhớ trước, xem sau</h2><p>Đọc từ và câu ví dụ, tự nhớ nghĩa rồi mới mở đáp án. Chọn mức độ đúng với cảm nhận của bạn.</p><div className="review-tip-rule" /><p>Một ít mỗi ngày sẽ giúp bạn tiến xa hơn.</p></section></aside></div>
  </main>;
}
