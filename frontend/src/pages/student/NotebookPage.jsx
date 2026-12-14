import ListPagination from "../../components/layout/ListPagination";
import { pageInfo } from "../../utils/pagination";
import { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Alert, Button, Dropdown, Modal, Spinner } from "react-bootstrap";
import { ArrowRight, BookOpen, Check, Cloud, DownloadCloud, Edit3, MoreHorizontal, Plus, Search, Trash2, UploadCloud, Type } from "react-feather";
import LearningHeader from "../../components/layout/LearningHeader";
import { useAuth } from "../../context/AuthContext";
import { dirty, preview, readContent, status } from "../../utils/notebookModel.js";
import { NOTEBOOK_EVENT, deleteFromNotebook, downloadNotebook, notebookItems, persistNote, resolveNotebookConflict, saveToAccount, syncNotebook, syncVocabulary } from "../../services/notebookService.js";
import "../../styles/notebook.css";

const tabs = [{ key: "NOTE", label: "Ghi chú", icon: Edit3 }, { key: "HIGHLIGHT", label: "Highlight", icon: BookOpen }, { key: "VOCABULARY", label: "Từ vựng", icon: Type }];
const errorText = (error) => error.response?.data?.message || error.message || "Chưa mở được sổ tay. Hãy thử lại.";
const dateText = (time) => new Date(time).toLocaleString("vi-VN", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });

function NoteEditor({ item, current, onPersist, onSave, onClose }) {
  const [title, setTitle] = useState(item.title || "");
  const [text, setText] = useState(readContent(item).text || "");
  const [saved, setSaved] = useState(!!item.time);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const latest = useRef({ id: item.id, title, text });
  const lastSaved = useRef(JSON.stringify(latest.current));
  const persist = useRef(onPersist); persist.current = onPersist;
  latest.current = { id: item.id, title, text };
  const flush = useCallback(async () => {
    const draft = latest.current;
    if (!draft.title.trim() && !draft.text.trim() && !item.time) return null;
    const row = await persist.current(draft);
    lastSaved.current = JSON.stringify(draft); setSaved(JSON.stringify(latest.current) === lastSaved.current); return row;
  }, [item.time]);
  useEffect(() => {
    if (JSON.stringify(latest.current) === lastSaved.current) return;
    setSaved(false);
    const timer = window.setTimeout(() => { flush().catch((failure) => setError(errorText(failure))); }, 350);
    return () => window.clearTimeout(timer);
  }, [title, text, flush]);
  // A route change still submits the last draft to IndexedDB; network upload remains explicit.
  useEffect(() => () => {
    if (JSON.stringify(latest.current) !== lastSaved.current) persist.current(latest.current).catch(() => {});
  }, []);
  async function act(upload) {
    if (busy) return;
    setBusy(true); setError("");
    try { const row = await flush(); if (upload && row) await onSave(row); else onClose(); }
    catch (failure) { setError(errorText(failure)); }
    finally { setBusy(false); }
  }
  return <Modal show centered size="lg" fullscreen="sm-down" onHide={() => !busy && act(false)} className="notebook-modal">
    <Modal.Header><Modal.Title><Edit3 size={20} /> {item.time ? "Chỉnh sửa ghi chú" : "Ghi chú mới"}</Modal.Title>
      <Button variant="link" disabled={busy} onClick={() => act(false)}>{busy ? "Đang lưu…" : "Xong"}</Button></Modal.Header>
    <Modal.Body className="notebook-editor">
      {error && <Alert variant="danger">{error}</Alert>}
      <span className="notebook-local-status"><Check size={15} /> {!item.time && !title && !text ? "Ghi chú mới" : saved ? "Đã lưu trên thiết bị" : "Đang lưu trên thiết bị…"}</span>
      <input aria-label="Tiêu đề ghi chú" placeholder="Tiêu đề ghi chú" value={title} maxLength={200} disabled={busy} onChange={(event) => setTitle(event.target.value)} />
      <textarea aria-label="Nội dung ghi chú" placeholder="Bạn muốn ghi lại điều gì?" value={text} maxLength={25000} disabled={busy} onChange={(event) => setText(event.target.value)} />
    </Modal.Body>
    <Modal.Footer className="notebook-editor-footer"><span><Cloud size={19} /> {current ? status(current) : "Chỉ trên thiết bị này"}</span>
      <Button disabled={busy || (!title.trim() && !text.trim()) || !!current?.pending || !!current?.conflict} onClick={() => act(true)}><UploadCloud size={17} /> Lưu lên tài khoản</Button></Modal.Footer>
  </Modal>;
}

export default function NotebookPage() {
  const { user } = useAuth();
  const [params] = useSearchParams();
  const owner = user?.username;
  const [data, setData] = useState({ owner: null, rows: [] });
  const rows = data.owner === owner ? data.rows : [];
  const [type, setType] = useState(() => ({ vocabulary: "VOCABULARY", highlight: "HIGHLIGHT" })[params.get("tab")] || "NOTE"); const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(12);
  const [editor, setEditor] = useState(null); const [detail, setDetail] = useState(null);
  const [removing, setRemoving] = useState(null); const [conflict, setConflict] = useState(null);
  const [busy, setBusy] = useState(false); const [loading, setLoading] = useState(true);
  const [error, setError] = useState(""); const [notice, setNotice] = useState("");
  const activeOwner = useRef(owner); activeOwner.current = owner;
  const refresh = useCallback(async () => {
    if (!owner) return;
    const value = await notebookItems(owner);
    if (activeOwner.current === owner) { setData({ owner, rows: value }); setLoading(false); }
  }, [owner]);
  useEffect(() => {
    setPage(1); setEditor(null); setDetail(null); setRemoving(null); setConflict(null); setLoading(true); setError("");
    refresh().catch((failure) => { setError(errorText(failure)); setLoading(false); });
    const reloadVocabulary = () => syncVocabulary(owner).catch((failure) => { if (activeOwner.current === owner) setError(errorText(failure)); });
    reloadVocabulary();
    window.addEventListener("focus", reloadVocabulary); window.addEventListener("online", reloadVocabulary);
    const changed = (event) => { if (event.detail === owner) refresh().catch((failure) => setError(errorText(failure))); };
    window.addEventListener(NOTEBOOK_EVENT, changed);
    return () => { window.removeEventListener(NOTEBOOK_EVENT, changed); window.removeEventListener("focus", reloadVocabulary); window.removeEventListener("online", reloadVocabulary); };
  }, [owner, refresh]);
  async function action(task, message) {
    if (busy) return;
    setBusy(true); setError(""); setNotice("");
    try { await task(); await refresh(); if (message) setNotice(message); }
    catch (failure) { setError(errorText(failure)); }
    finally { setBusy(false); }
  }
  async function save(row) {
    if (row.conflict) { setConflict(await downloadNotebook(owner, row.id)); return; }
    await saveToAccount(owner, row.id); await refresh();
  }
  async function persist(draft) { const row = await persistNote(owner, draft); await refresh(); return row; }
  const shown = rows.filter((row) => row.type === type && `${row.title} ${preview(row)}`.toLocaleLowerCase("vi").includes(search.toLocaleLowerCase("vi")));
  const pagination = pageInfo(shown.length, page, size);
  const content = detail && readContent(detail);
  const newNote = () => setEditor({ id: crypto.randomUUID(), type: "NOTE", title: "", content: '{"schemaVersion":1,"text":""}', version: 0 });
  return <main className="learning-page notebook-page">
    <LearningHeader title="Sổ tay của bạn" label="Sổ tay" icon={BookOpen} subtitle="Một nơi cho những điều bạn muốn ghi nhớ.">
      <Button variant="outline-primary" disabled={busy || loading} onClick={() => action(() => downloadNotebook(owner), "Đã tải bản lưu. Các thay đổi chưa lưu trên thiết bị được giữ lại.")}><DownloadCloud size={17} /> {busy ? "Đang xử lý…" : "Tải từ tài khoản"}</Button>
    </LearningHeader>
    {error && <Alert variant="danger" dismissible onClose={() => setError("")}>{error}<Button variant="link" onClick={() => action(async () => { await syncNotebook(owner); await refresh(); })}>Thử lại</Button></Alert>}
    {notice && <Alert variant="success" dismissible onClose={() => setNotice("")}>{notice}</Alert>}
    <div className="notebook-overview">{tabs.map(({ key, label, icon: Icon }) => <div key={key} className={`notebook-overview-item ${key.toLowerCase()}`}><span className="notebook-overview-icon"><Icon size={20} /></span><div><strong>{rows.filter((row) => row.type === key).length}</strong><span>{label} đã lưu</span></div></div>)}</div>
    <section className="notebook-toolbar"><div className="notebook-tabs" role="tablist" aria-label="Loại mục sổ tay">{tabs.map((tab) => <button role="tab" aria-selected={type === tab.key} key={tab.key} onClick={() => { setType(tab.key); setPage(1); }}>{tab.label}<span>{rows.filter((row) => row.type === tab.key).length}</span></button>)}</div>
      <label className="notebook-search"><Search size={18} /><input aria-label="Tìm trong sổ tay" placeholder="Tìm trong sổ tay" value={search} onChange={(event) => { setSearch(event.target.value); setPage(1); }} /></label>
      {type === "NOTE" && <Button disabled={loading} onClick={newNote}><Plus size={18} /> Ghi chú mới</Button>}</section>
    <div className="notebook-section-heading"><h2>{tabs.find((tab) => tab.key === type).label} của bạn</h2><span>{shown.length} mục</span></div>
    {loading ? <div className="notebook-empty"><Spinner animation="border" /><p>Đang mở sổ tay…</p></div> : !shown.length ? <div className="notebook-empty learning-panel"><div className="notebook-empty-art"><BookOpen size={42} strokeWidth={1.5} /><span><Plus size={14} /></span></div><h2>{search ? "Chưa tìm thấy mục phù hợp" : "Bắt đầu một trang mới"}</h2><p>{search ? "Thử một từ khóa khác nhé." : type === "NOTE" ? "Ghi lại ý tưởng, mục tiêu và những điều bạn vừa học." : "Tải từ tài khoản để xem những mục đã lưu trên app."}</p>{!search && type === "NOTE" && <Button variant="outline-primary" onClick={newNote}>Viết ghi chú đầu tiên <ArrowRight size={16} /></Button>}</div> : <div className="notebook-grid">{shown.slice(pagination.start, pagination.end).map((row) => <article className={`notebook-card notebook-card-${row.type.toLowerCase()}`} key={row.id}>
      <div className="notebook-card-head"><button className="notebook-card-title" onClick={() => row.type === "NOTE" ? setEditor(row) : setDetail(row)}>{row.title}</button><Dropdown align="end"><Dropdown.Toggle as="button" className="notebook-more" aria-label={`Tùy chọn ${row.title}`}><MoreHorizontal size={21} /></Dropdown.Toggle><Dropdown.Menu>
        <Dropdown.Item onClick={() => row.type === "NOTE" ? setEditor(row) : setDetail(row)}>{row.type === "NOTE" ? "Mở ghi chú" : "Xem chi tiết"}</Dropdown.Item>
        {!row.pending && (dirty(row) || row.conflict) && <Dropdown.Item onClick={() => action(() => save(row))}>{row.conflict ? "Kiểm tra bản lưu" : "Lưu lên tài khoản"}</Dropdown.Item>}
        <Dropdown.Divider /><Dropdown.Item className="text-danger" onClick={() => setRemoving(row)}><Trash2 size={15} /> Xóa</Dropdown.Item>
      </Dropdown.Menu></Dropdown></div><p className="notebook-preview">{preview(row) || "Chưa có nội dung."}</p>
      <footer><time>{dateText(row.time)}</time><span className={`notebook-status ${row.conflict ? "warning" : !dirty(row) ? "saved" : ""}`}>{status(row)}</span></footer>
      {dirty(row) && !row.pending && <button className="notebook-save-link" disabled={busy} onClick={() => action(() => save(row))}><UploadCloud size={16} /> {row.conflict ? "Kiểm tra bản lưu" : "Lưu lên tài khoản"}</button>}
    </article>)}</div>}
    {!loading && <ListPagination total={shown.length} page={pagination.page} size={size} onPage={setPage} onSize={value => { setSize(value); setPage(1); }} />}
    {editor && <NoteEditor key={editor.id} item={editor} current={rows.find((row) => row.id === editor.id)} onPersist={persist} onSave={save} onClose={() => setEditor(null)} />}
    <Modal show={!!detail} onHide={() => setDetail(null)} centered className="notebook-modal"><Modal.Header closeButton><Modal.Title>{detail?.title}</Modal.Title></Modal.Header><Modal.Body>
      <div className="notebook-definition"><small>{detail?.type === "VOCABULARY" ? "Nghĩa" : "Đoạn đã tô"}</small><p>{detail?.type === "VOCABULARY" ? content?.meaning : content?.ranges?.map((range) => range.selectedText).join("\n\n")}</p></div>
      {content?.example && <section className="notebook-example"><strong>Ví dụ</strong><p>{content.example}</p></section>}{content?.explanation && <section className="notebook-explanation"><strong>Ghi nhớ</strong><p>{content.explanation}</p></section>}
    </Modal.Body><Modal.Footer><Button onClick={() => setDetail(null)}>Đóng</Button></Modal.Footer></Modal>
    <Modal show={!!removing} onHide={() => !busy && setRemoving(null)} centered className="notebook-modal"><Modal.Header closeButton={!busy}><Modal.Title>Xóa mục này?</Modal.Title></Modal.Header><Modal.Body><h4>{removing?.title}</h4><p>{removing?.version || removing?.pending ? "Mục này sẽ được xóa trên thiết bị và tài khoản. Thiết bị khác cập nhật khi tải lại dữ liệu." : "Mục này chỉ có trên thiết bị và sẽ được xóa khỏi sổ tay."}</p>{removing?.type === "VOCABULARY" && <small>Từ này cũng được bỏ khỏi Ôn từ. Tiến độ cũ được giữ nếu bạn lưu lại từ này.</small>}</Modal.Body><Modal.Footer><Button variant="light" disabled={busy} onClick={() => setRemoving(null)}>Giữ lại</Button><Button variant="danger" disabled={busy} onClick={() => action(async () => { await deleteFromNotebook(owner, removing.id); setRemoving(null); }, "Đã xóa mục khỏi sổ tay. Nếu mất mạng, bản trên tài khoản sẽ được cập nhật khi kết nối lại.")}><Trash2 size={16} /> Xóa</Button></Modal.Footer></Modal>
    <Modal show={!!conflict} onHide={() => setConflict(null)} centered className="notebook-modal"><Modal.Header closeButton><Modal.Title>Kiểm tra bản lưu</Modal.Title></Modal.Header><Modal.Body><p>{conflict?.deleted ? "Mục này đã được xóa trên tài khoản. Bạn muốn xóa bản trên thiết bị hay giữ lại bản vừa chỉnh sửa?" : "Có thay đổi trên thiết bị và trên tài khoản. Chọn bản bạn muốn giữ."}</p><p>Bản trên tài khoản: <strong>{conflict?.deleted ? "Đã xóa" : conflict?.title}</strong></p></Modal.Body><Modal.Footer><Button variant="outline-primary" disabled={busy} onClick={() => action(async () => { await resolveNotebookConflict(owner, conflict, false); setConflict(null); })}>Dùng bản tài khoản</Button><Button disabled={busy} onClick={() => action(async () => { await resolveNotebookConflict(owner, conflict, true); setConflict(null); }, "Đã giữ bản trên thiết bị. Bấm Lưu lên tài khoản để cập nhật.")}>Giữ bản trên thiết bị</Button></Modal.Footer></Modal>
  </main>;
}
