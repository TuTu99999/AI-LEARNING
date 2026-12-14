import { useEffect, useId, useRef, useState } from "react";
import { Alert, Button, Form, Modal, Spinner } from "react-bootstrap";
import { BookOpen, Edit2, Headphones, MessageCircle, Plus, RefreshCw, RotateCcw, Search, Trash2, Upload, Volume2 } from "react-feather";
import { useParams } from "react-router-dom";
import { learningRequest as api } from "../../services/learningService.js";
import http from "../../utils/http.js";
import { DJANGO_BASE_URL } from "../../utils/config.js";
import ListPagination from "../../components/layout/ListPagination";
import "../../styles/learning-workspace.css";
import "./LearningResources.css";

const kinds = { dictation: { label: "Nghe chép chính tả", icon: Headphones }, stories: { label: "Truyện song ngữ", icon: BookOpen }, conversation: { label: "Tình huống giao tiếp", icon: MessageCircle } };
const levels = { EASY: "Dễ", MEDIUM: "Vừa", HARD: "Khó", BEGINNER: "Sơ cấp", INTERMEDIATE: "Trung cấp", ADVANCED: "Nâng cao" };
const errorText = error => error.response?.data?.message || error.message || "Chưa thực hiện được. Hãy thử lại.";
const sentence = () => ({ text: "", translation: "", audio: null });
function blank(type) {
  if (type === "stories") return { title: "", titleVi: "", summary: "", content: "", translation: "", level: "BEGINNER", imageUrl: "" };
  return { id: "", title: "", description: "", ...(type === "dictation" ? { topic: "", level: "EASY", sentences: [sentence()] } : { role: "", opening: "", objectives: [{ id: "task-1", label: "" }] }) };
}
function Field({ label, value, onChange, multiline = false, ...props }) {
  const id = useId();
  return <Form.Group className="lr-field" controlId={id}><Form.Label>{label}</Form.Label>{multiline ? <Form.Control as="textarea" rows={3} value={value || ""} onChange={e => onChange(e.target.value)} {...props} /> : <Form.Control value={value || ""} onChange={e => onChange(e.target.value)} {...props} />}</Form.Group>;
}
export default function LearningResources() {
  const { type } = useParams();
  return kinds[type] ? <ResourceScreen key={type} type={type} /> : <Alert variant="warning">Không tìm thấy loại tài nguyên.</Alert>;
}
function ResourceScreen({ type }) {
  const config = kinds[type], Icon = config.icon;
  const [data, setData] = useState({ content: [], totalElements: 0 });
  const [page, setPage] = useState(1), [search, setSearch] = useState(""), [query, setQuery] = useState(""), [archived, setArchived] = useState(false);
  const [revision, reload] = useState(0), [loading, setLoading] = useState(true), [error, setError] = useState(""), [notice, setNotice] = useState("");
  const [editor, setEditor] = useState(null), [form, setForm] = useState(null), [published, setPublished] = useState(false), [busy, setBusy] = useState(false), [formError, setFormError] = useState("");
  const [deleting, setDeleting] = useState(null), [uploading, setUploading] = useState(null), [preview, setPreview] = useState("");
  const mutation = useRef(false);
  useEffect(() => { const timer = setTimeout(() => { setQuery(search.trim()); setPage(1); }, 250); return () => clearTimeout(timer); }, [search]);
  useEffect(() => {
    const controller = new AbortController(); setLoading(true); setError("");
    const path = type === "stories" ? "/admin/learning/stories" : `/admin/learning/resources/${type}`;
    api("get", `${path}?page=${page-1}&size=10&search=${encodeURIComponent(query)}&archived=${archived}`, null, controller.signal)
      .then(value => { if (!controller.signal.aborted) { setData(value); if (page > Math.max(1,value.totalPages)) setPage(Math.max(1,value.totalPages)); } })
      .catch(failure => { if (!controller.signal.aborted) setError(errorText(failure)); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [type,page,query,archived,revision]);
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview); }, [preview]);
  async function open(row = null) {
    setFormError(""); setPreview("");
    try {
      let value = row?.content;
      if (row && type === "stories") { const full = await api("get", `/stories/${row.id}`); value = { ...full.story, content: full.content, translation: full.translation }; delete value.id; }
      setEditor(row || { fresh: true, version: 0 }); setForm(structuredClone(value || blank(type))); setPublished(row?.published || false);
    } catch (failure) { setError(errorText(failure)); }
  }
  function patch(field,value) { setForm(old => ({ ...old, [field]: value })); }
  function nested(field,index,key,value) { setForm(old => ({ ...old, [field]: old[field].map((row,i) => i===index?{...row,[key]:value}:row) })); }
  async function submit(event) {
    event.preventDefault(); if (mutation.current || uploading !== null) return;
    mutation.current = true; setBusy(true); setFormError("");
    try {
      if (type === "stories") await api(editor.fresh?"post":"put", `/stories${editor.fresh?"":`/${editor.id}`}`, form);
      else await api(editor.fresh?"post":"put", `/admin/learning/resources/${type}${editor.fresh?"":`/${editor.id}`}`, { content: form, published, version: editor.version });
      setEditor(null); setForm(null); setNotice("Đã lưu tài nguyên."); reload(value => value+1);
    } catch (failure) { setFormError(errorText(failure)); }
    finally { mutation.current=false; setBusy(false); }
  }
  async function remove() {
    if (!deleting || mutation.current) return; mutation.current=true; setBusy(true);
    try {
      await api("delete", type === "stories" ? `/stories/${deleting.id}` : `/admin/learning/resources/${type}/${deleting.id}?version=${deleting.version}`);
      setDeleting(null); setNotice("Đã xóa khỏi danh sách học."); reload(value => value+1);
    } catch (failure) { setError(errorText(failure)); setDeleting(null); }
    finally { mutation.current=false; setBusy(false); }
  }
  async function restore(row) {
    try { await api("post", `/admin/learning/resources/${type}/${row.id}/restore?version=${row.version}`); setNotice("Đã khôi phục vào bản nháp."); reload(value => value+1); }
    catch (failure) { setError(errorText(failure)); }
  }
  async function upload(index,file) {
    if (!file) return; setUploading(index); setFormError("");
    try {
      const body=new FormData(); body.append("file",file);
      const result=await api("post","/admin/learning/audio",body);
      nested("sentences",index,"audio",result.audio);
    } catch (failure) { setFormError(errorText(failure)); }
    finally { setUploading(null); }
  }
  async function listen(index) {
    try {
      const filename=form.sentences[index].audio;
      const path=filename?`/admin/learning/audio/${filename}`:`/dictation/audio/${editor.id}/${index}`;
      const result=await http.get(`${DJANGO_BASE_URL}${path}`,{responseType:"blob"});
      setPreview(URL.createObjectURL(result.data));
    } catch (failure) { setFormError(errorText(failure)); }
  }
  return <div className="lr-page">
    <header className="lr-header"><div><span className="lr-eyebrow">TÀI NGUYÊN HỌC TẬP</span><h1><Icon size={26} />{config.label}</h1></div><Button onClick={() => open()}><Plus size={17} />Thêm tài nguyên</Button></header>
    {error && <Alert variant="danger" dismissible onClose={()=>setError("")}>{error}</Alert>}{notice && <Alert variant="success" dismissible onClose={()=>setNotice("")}>{notice}</Alert>}
    <section className="lr-panel"><div className="lr-toolbar"><label><Search size={17} /><input aria-label="Tìm tài nguyên" placeholder="Tìm tài nguyên…" value={search} maxLength={160} onChange={e=>setSearch(e.target.value)} /></label><div>{type!=="stories" && <Form.Select aria-label="Trạng thái tài nguyên" value={String(archived)} onChange={e=>{setArchived(e.target.value==="true");setPage(1);}}><option value="false">Đang quản lý</option><option value="true">Đã xóa / Ẩn</option></Form.Select>}<Button variant="light" aria-label="Tải lại tài nguyên" onClick={()=>reload(v=>v+1)} disabled={loading}><RefreshCw size={17}/></Button></div></div>
      {loading ? <div className="lr-empty" role="status"><Spinner animation="border" size="sm"/>Đang tải tài nguyên…</div> : <div className="lr-table-wrap"><table className="lr-table"><thead><tr><th>Tài nguyên</th><th>{type==="conversation"?"Nhiệm vụ":"Trình độ"}</th><th>Trạng thái</th><th><span className="visually-hidden">Thao tác</span></th></tr></thead><tbody>{data.content.map(row=>{const item=type==="stories"?row:row.content;return <tr key={row.id}><td><strong>{item.title}</strong><small>{type==="stories"?item.titleVi:type==="dictation"?`${item.topic} · ${item.sentences.length} câu`:item.role}</small></td><td>{type==="conversation"?`${item.objectives.length} nhiệm vụ`:levels[item.level]}</td><td><span className={`lr-status ${row.archived?"archived":type==="stories"||row.published?"published":"draft"}`}>{row.archived?"Đã ẩn":type==="stories"||row.published?"Đã xuất bản":"Bản nháp"}</span></td><td><div className="lr-row-actions">{row.archived?<Button variant="light" onClick={()=>restore(row)} aria-label={`Khôi phục ${item.title}`}><RotateCcw size={17}/></Button>:<><Button variant="light" onClick={()=>open(row)} aria-label={`Sửa ${item.title}`}><Edit2 size={17}/></Button><Button variant="light" className="lr-delete" onClick={()=>setDeleting(row)} aria-label={`Xóa ${item.title}`}><Trash2 size={17}/></Button></>}</div></td></tr>;})}</tbody></table>{!data.content.length && <div className="lr-empty"><Icon size={30}/><p>Chưa có tài nguyên phù hợp.</p></div>}</div>}
      <ListPagination total={data.totalElements} page={page} size={10} onPage={setPage} busy={loading}/>
    </section>
    <Modal show={!!editor} onHide={()=>{if(!busy&&uploading===null)setEditor(null);}} centered size="lg" className="learning-modal lr-modal lr-editor" backdrop="static"><Form onSubmit={submit}><Modal.Header closeButton={!busy}><Modal.Title>{editor?.fresh?"Thêm":"Chỉnh sửa"} {config.label.toLowerCase()}</Modal.Title></Modal.Header><Modal.Body>
      {formError && <Alert variant="danger">{formError}</Alert>}
      {editor && form && <><div className="lr-form-grid">{type!=="stories" && <Field label="Mã tài nguyên" value={form.id} onChange={v=>patch("id",v)} required disabled={!editor.fresh} pattern={type==="conversation"?"[a-z0-9\\-]{1,30}":"[a-z0-9\\-]{1,80}"} maxLength={type==="conversation"?30:80}/>}<Field label={type==="stories"?"Tiêu đề tiếng Anh":"Tiêu đề"} value={form.title} onChange={v=>patch("title",v)} required maxLength={160}/>
        {type==="stories" && <Field label="Tiêu đề tiếng Việt" value={form.titleVi} onChange={v=>patch("titleVi",v)} required maxLength={160}/>}
        {type==="dictation" && <Field label="Chủ đề" value={form.topic} onChange={v=>patch("topic",v)} required maxLength={80}/>}
        {type!=="conversation" && <Form.Group className="lr-field"><Form.Label>Trình độ</Form.Label><Form.Select aria-label="Trình độ" value={form.level} onChange={e=>patch("level",e.target.value)}>{(type==="stories"?["BEGINNER","INTERMEDIATE","ADVANCED"]:["EASY","MEDIUM","HARD"]).map(key=><option value={key} key={key}>{levels[key]}</option>)}</Form.Select></Form.Group>}
      </div>
      <Field label="Mô tả ngắn" value={type==="stories"?form.summary:form.description} onChange={v=>patch(type==="stories"?"summary":"description",v)} multiline maxLength={500}/>
      {type==="stories" && <><Field label="Nội dung tiếng Anh" value={form.content} onChange={v=>patch("content",v)} required multiline maxLength={24000}/><Field label="Bản dịch tiếng Việt" value={form.translation} onChange={v=>patch("translation",v)} required multiline maxLength={24000}/><Field label="Ảnh bìa (URL, không bắt buộc)" value={form.imageUrl} onChange={v=>patch("imageUrl",v)} type="url" maxLength={2048}/></>}
      {type==="dictation" && <><div className="lr-section-title"><h3>Các câu nghe</h3><Button size="sm" variant="outline-primary" disabled={form.sentences.length>=20} onClick={()=>patch("sentences",[...form.sentences,sentence()])}><Plus size={16}/>Thêm câu</Button></div>{form.sentences.map((item,i)=><fieldset className="lr-sentence" key={i}><legend>Câu {i+1}<button type="button" aria-label={`Xóa câu ${i+1}`} disabled={form.sentences.length<=1} onClick={()=>patch("sentences",form.sentences.filter((_,n)=>n!==i))}><Trash2 size={16}/></button></legend><Field label={`Câu tiếng Anh ${i+1}`} value={item.text} onChange={v=>nested("sentences",i,"text",v)} required maxLength={1000}/><Field label={`Bản dịch câu ${i+1}`} value={item.translation} onChange={v=>nested("sentences",i,"translation",v)} required maxLength={1500}/><div className="lr-audio-row"><label className="lr-upload"><Upload size={16}/>{uploading===i?"Đang tải…":"Tải audio WAV"}<input type="file" aria-label={`Audio câu ${i+1}`} accept=".wav,audio/wav" disabled={uploading!==null||busy} onChange={e=>upload(i,e.target.files?.[0])}/></label><small>{item.audio?"Đã có audio mới":editor.fresh?"Chưa có audio":"Audio hiện tại"}</small>{(item.audio||!editor.fresh)&&<Button size="sm" variant="light" onClick={()=>listen(i)}><Volume2 size={16}/>Nghe câu {i+1}</Button>}</div></fieldset>)}<small className="lr-helper">WAV tối đa 2 MB / 60 giây mỗi câu. Bài đã có lượt học cần tạo bản mới nếu đổi câu tiếng Anh.</small>{preview&&<audio controls src={preview} className="lr-audio-preview"/>}</>}
      {type==="conversation" && <><Field label="Vai trò của bot (tiếng Anh)" value={form.role} onChange={v=>patch("role",v)} required maxLength={160}/><Field label="Câu mở đầu (tiếng Anh)" value={form.opening} onChange={v=>patch("opening",v)} required multiline maxLength={700}/><div className="lr-section-title"><h3>Nhiệm vụ người học</h3><Button size="sm" variant="outline-primary" disabled={form.objectives.length>=3} onClick={()=>patch("objectives",[...form.objectives,{id:`task-${form.objectives.length+1}`,label:""}])}><Plus size={16}/>Thêm nhiệm vụ</Button></div>{form.objectives.map((item,i)=><fieldset className="lr-sentence" key={i}><legend>Nhiệm vụ {i+1}<button type="button" aria-label={`Xóa nhiệm vụ ${i+1}`} disabled={form.objectives.length<=1} onClick={()=>patch("objectives",form.objectives.filter((_,n)=>n!==i))}><Trash2 size={16}/></button></legend><div className="lr-form-grid"><Field label={`Mã nhiệm vụ ${i+1}`} value={item.id} onChange={v=>nested("objectives",i,"id",v)} required pattern="[a-z0-9\\-]{1,30}" maxLength={30}/><Field label={`Nội dung nhiệm vụ ${i+1}`} value={item.label} onChange={v=>nested("objectives",i,"label",v)} required maxLength={160}/></div></fieldset>)}</>}
      {type!=="stories" && <Form.Check type="switch" id="resource-published" label="Xuất bản cho người học" checked={published} onChange={e=>setPublished(e.target.checked)}/>}</>}
    </Modal.Body><Modal.Footer><Button variant="light" disabled={busy||uploading!==null} onClick={()=>setEditor(null)}>Hủy</Button><Button type="submit" disabled={busy||uploading!==null}>{busy?"Đang lưu…":"Lưu tài nguyên"}</Button></Modal.Footer></Form></Modal>
    <Modal show={!!deleting} onHide={()=>!busy&&setDeleting(null)} centered className="learning-modal lr-modal"><Modal.Header closeButton><Modal.Title>Xóa tài nguyên?</Modal.Title></Modal.Header><Modal.Body>Tài nguyên sẽ ngừng hiển thị trong danh sách học. Lịch sử đã lưu được giữ lại.</Modal.Body><Modal.Footer><Button variant="light" onClick={()=>setDeleting(null)} disabled={busy}>Giữ lại</Button><Button variant="danger" onClick={remove} disabled={busy}>{busy?"Đang xóa…":"Xóa tài nguyên"}</Button></Modal.Footer></Modal>
  </div>;
}
