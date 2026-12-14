import { useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Alert, Button, Form, Modal, Spinner } from "react-bootstrap";
import { ArrowLeft, ArrowRight, BookOpen, Check, Coffee, Feather, Key, Layers, Search, Sun, Umbrella } from "react-feather";
import LearningHeader from "../../components/layout/LearningHeader";
import { learningRequest as api } from "../../services/learningService.js";
import { highlightSegments, selectedPhrase } from "../../utils/readingHighlights.js";
import { useAuth } from "../../context/AuthContext";
import { persistHighlight, persistVocabulary } from "../../services/notebookService.js";
import "./BilingualReadingPage.css";
const errorMessage = (error) => error.response?.data?.message || error.message;
const levelLabels = { BEGINNER: "Cơ bản", INTERMEDIATE: "Trung cấp", ADVANCED: "Nâng cao" };
const coverIcons = [Umbrella, Coffee, Key, Sun, Feather, BookOpen];

export default function BilingualReadingPage() {
  const { user } = useAuth();
  const { id } = useParams();
  const [level, setLevel] = useState(""); const [stories, setStories] = useState([]);
  const [search, setSearch] = useState("");
  const [story, setStory] = useState(null); const [marks, setMarks] = useState([]);
  const [translation, setTranslation] = useState(true); const [pen, setPen] = useState(true);
  const [selected, setSelected] = useState(null); const [meaning, setMeaning] = useState(null);
  const [loading, setLoading] = useState(true); const [busy, setBusy] = useState(false); const [error, setError] = useState(null);
  const english = useRef(null); const controller = useRef(null);
  useEffect(() => {
    const abort = new AbortController(); controller.current = abort;
    setLoading(true); setBusy(false); setError(null); setStory(null); setSelected(null); setMeaning(null); setMarks([]);
    const task = id ? Promise.all([api("get", `/stories/${id}`, null, abort.signal), api("get", `/learning/stories/${id}/highlights`, null, abort.signal)]).then(([value, highlights]) => {
      if (!abort.signal.aborted) { setStory(value); setMarks(highlights); }
    }) : api("get", `/stories${level ? `?level=${level}` : ""}`, null, abort.signal).then((values) => { if (!abort.signal.aborted) setStories(values); });
    task.catch((failure) => { if (!abort.signal.aborted) setError(errorMessage(failure)); }).finally(() => { if (!abort.signal.aborted) setLoading(false); });
    return () => abort.abort();
  }, [id, level]);
  function selectText() {
    if (!pen || !story || busy) return;
    const selection = window.getSelection();
    if (!selection?.rangeCount || selection.isCollapsed) { setSelected(null); return; }
    const range = selection.getRangeAt(0);
    if (!english.current?.contains(range.startContainer) || !english.current.contains(range.endContainer)) return;
    const prefix = range.cloneRange(); prefix.selectNodeContents(english.current); prefix.setEnd(range.startContainer, range.startOffset);
    setSelected(selectedPhrase(story.content, prefix.toString().length, prefix.toString().length + range.toString().length));
  }
  async function lookup() {
    if (!selected || busy) return;
    setBusy(true); setError(null);
    try {
      const highlight = await api("post", "/learning/lookup", { storyId: Number(id), ...selected }, controller.current.signal);
      setMarks((values) => [...values.filter((value) => value.id !== highlight.id), highlight]); setMeaning(highlight); setSelected(null); window.getSelection()?.removeAllRanges();
      await persistHighlight(user.username, Number(id), story.story.title, { start: highlight.startOffset, end: highlight.endOffset, selectedText: highlight.selectedText });
    } catch (failure) { if (!controller.current.signal.aborted) setError(errorMessage(failure)); }
    finally { if (!controller.current.signal.aborted) setBusy(false); }
  }
  async function save() {
    setBusy(true); setError(null);
    try { await api("post", `/learning/cards/${meaning.cardId}/activate`, null, controller.current.signal); setMeaning((value) => ({ ...value, savedForReview: true })); setMarks(await api("get", `/learning/stories/${id}/highlights`, null, controller.current.signal));
      await persistVocabulary(user.username, { term: meaning.selectedText, meaning: meaning.meaning, explanation: meaning.explanation }); }
    catch (failure) { if (!controller.current.signal.aborted) setError(errorMessage(failure)); }
    finally { if (!controller.current.signal.aborted) setBusy(false); }
  }
  const shown = stories.filter((item) => `${item.title} ${item.titleVi} ${item.summary}`.toLocaleLowerCase("vi").includes(search.toLocaleLowerCase("vi")));
  return <main className="learning-page stories-page">
    <LearningHeader title={id ? "Một câu chuyện, hai ngôn ngữ" : "Đọc một chút, học thêm nhiều"} label="Đọc song ngữ" icon={BookOpen} subtitle={id ? "Đọc, khám phá từ mới và lưu những câu bạn thích." : "Khám phá những câu chuyện ngắn theo trình độ của bạn."}><Button as={Link} to="/review" variant="outline-primary"><Layers size={16} /> Ôn từ vựng</Button></LearningHeader>
    {error && <Alert variant="danger">{error}</Alert>}
    {!id && <>
      <section className="stories-banner"><div><span className="learning-eyebrow">THƯ VIỆN SONG NGỮ</span><h2>Mở một trang sách.<br />Mở thêm một góc nhìn.</h2><p>Đọc tiếng Anh, hiểu qua bản dịch và ghi nhớ từ mới.</p><span className="stories-banner-tag"><BookOpen size={14} /> Anh · Việt</span></div><div className="stories-banner-art" aria-hidden="true"><div className="stories-book stories-book-back" /><div className="stories-book stories-book-front"><span>little stories,<br /><b>big discoveries.</b></span><BookOpen size={38} strokeWidth={1.3} /><small>EASYENGLISH READS</small></div><span className="stories-art-dot" /></div></section>
      <div className="stories-toolbar"><label className="stories-search"><Search size={17} /><input aria-label="Tìm truyện" placeholder="Tìm câu chuyện bạn thích…" value={search} onChange={(event) => setSearch(event.target.value)} /></label><Form.Select aria-label="Trình độ truyện" value={level} onChange={(event) => setLevel(event.target.value)}><option value="">Tất cả trình độ</option>{Object.entries(levelLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</Form.Select></div>
      <div className="stories-section-heading"><h2>Chọn câu chuyện tiếp theo</h2><span>{loading ? "Đang tải…" : `${shown.length} câu chuyện`}</span></div>
      {loading ? <div className="learning-loading"><Spinner animation="border" size="sm" role="status" /><span>Đang mở thư viện…</span></div> : <div className="stories-grid">{shown.map((item, index) => {
        const Icon = coverIcons[index % coverIcons.length];
        return <article className="story-card" key={item.id}><Link to={`/stories/${item.id}`} className={`story-cover story-cover-${index % 6}`} tabIndex={-1} aria-hidden="true"><span className="story-cover-number">{String(index + 1).padStart(2, "0")}</span><Icon size={52} strokeWidth={1.2} /><span className="story-cover-word">A LITTLE STORY</span></Link><div className="story-card-content"><span className={`story-level ${item.level.toLowerCase()}`}>{levelLabels[item.level] || item.level}</span><h3><Link to={`/stories/${item.id}`}>{item.title}</Link></h3><p className="story-vietnamese-title">{item.titleVi}</p><p className="story-summary">{item.summary}</p><Link className="story-read-link" to={`/stories/${item.id}`} aria-label={`Đọc truyện ${item.title}`}>Đọc truyện <ArrowRight size={16} /></Link></div></article>;
      })}</div>}
      {!loading && !shown.length && <div className="stories-empty learning-panel"><Search size={30} /><h3>Chưa tìm thấy câu chuyện</h3><p>Thử tên khác hoặc chọn trình độ khác nhé.</p></div>}
    </>}
    {id && loading && <div className="learning-loading"><Spinner animation="border" role="status" /><span>Đang mở truyện…</span></div>}
    {story && <>
      <div className="story-reader-toolbar"><Link to="/stories"><ArrowLeft size={16} /> Thư viện truyện</Link><div><Form.Check type="switch" id="story-translation" label="Bản dịch" checked={translation} onChange={(event) => setTranslation(event.target.checked)} /><button className="story-pen" aria-label="Bật hoặc tắt bút tô vàng" title="Bút tô vàng" aria-pressed={pen} onClick={() => { setPen(!pen); setSelected(null); }}><Feather size={17} /> Bút tô</button></div></div>
      <div className={`story-reader-grid ${translation ? "bilingual" : ""}`}><article className="story-reading-panel"><div className="story-language-label">ENGLISH <span>BẢN GỐC</span></div><h2>{story.story.title}</h2>
        <div ref={english} onMouseUp={selectText} onKeyUp={selectText} className="story-reader-text">
          {highlightSegments(story.content, marks).map((part, index) => part.highlight ? <mark key={index}><button onClick={() => { if (window.getSelection()?.isCollapsed) setMeaning(part.highlight); }}>{part.text}</button></mark> : <span key={`text-${index}`}>{part.text}</span>)}
        </div></article>{translation && <article className="story-reading-panel story-translation-panel"><div className="story-language-label">TIẾNG VIỆT <span>BẢN DỊCH</span></div><h2>{story.story.titleVi}</h2><div className="story-reader-text">{story.translation}</div></article>}</div>
      <div className="story-lookup-bar"><span><Feather size={14} /> Chọn 1–5 từ trong bản gốc để tra nghĩa.</span><Button disabled={!pen || !selected || busy} onMouseDown={(event) => event.preventDefault()} onClick={lookup}><Search size={16} />{busy ? "Đang tra…" : selected ? `Tra nghĩa: ${selected.selectedText}` : "Tra nghĩa & tô vàng"}</Button></div>
    </>}
    <Modal show={!!meaning} onHide={() => { if (!busy) setMeaning(null); }} centered className="learning-modal story-meaning-modal"><Modal.Header closeButton><Modal.Title>{meaning?.selectedText}</Modal.Title></Modal.Header><Modal.Body><div className="story-definition"><span>NGHĨA TRONG NGỮ CẢNH</span><strong>{meaning?.meaning}</strong></div><p>{meaning?.explanation}</p>{error && <Alert variant="danger">{error}</Alert>}</Modal.Body><Modal.Footer><Button variant="light" disabled={busy} onClick={() => setMeaning(null)}>Đóng</Button><Button disabled={busy || meaning?.savedForReview} onClick={save}>{meaning?.savedForReview ? <Check size={16} /> : <Layers size={16} />}{meaning?.savedForReview ? "Đã lưu để ôn" : busy ? "Đang lưu…" : "Lưu để ôn"}</Button></Modal.Footer></Modal>
  </main>;
}
