import { useCallback, useEffect, useRef, useState } from "react";
import { Alert, Button, Form, Modal, Spinner } from "react-bootstrap";
import { useSearchParams } from "react-router-dom";
import { CheckCircle, ChevronLeft, ChevronRight, Clock, Eye, Lock, RefreshCw, Search, Shield, Unlock, Users } from "react-feather";
import { listManagedUsers, getManagedUser, setAccountLock } from "../../services/adminUserService";
import { useAuth } from "../../context/AuthContext";
import { accountStatus, canManageAccount } from "../../utils/adminUsers";
import "./UsersManagement.css";

const errorText = (error) => error.response?.data?.message || "Chưa thực hiện được. Vui lòng thử lại.";
const dateText = (time) => time ? new Date(time).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit" }) : "—";
function Status({ user }) {
  const value = accountStatus(user);
  return <span className={`au-status ${value.tone}`}><span />{value.label}</span>;
}

export default function UsersManagement() {
  const { user: current } = useAuth();
  const [params] = useSearchParams();
  const [search, setSearch] = useState(() => (params.get("search") || "").slice(0, 100));
  const [query, setQuery] = useState(() => (params.get("search") || "").slice(0, 100));
  const [status, setStatus] = useState("ALL");
  const [page, setPage] = useState(1);
  const [data, setData] = useState({ items: [], totalElements: 0, totalPages: 0 });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState("");
  const [change, setChange] = useState(null);
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [changeError, setChangeError] = useState("");
  const [revision, setRevision] = useState(0);
  const request = useRef(null);
  const changing = useRef(false);

  useEffect(() => { const timer = setTimeout(() => { setQuery(search.trim()); setPage(1); }, 300); return () => clearTimeout(timer); }, [search]);
  useEffect(() => {
    const abort = new AbortController();
    setLoading(true); setError("");
    listManagedUsers({ page, search: query, status, signal: abort.signal }).then((value) => {
      if (!abort.signal.aborted) {
        if (page > Math.max(1, value.totalPages)) setPage(Math.max(1, value.totalPages));
        else setData(value);
      }
    }).catch((failure) => { if (!abort.signal.aborted) setError(errorText(failure)); })
      .finally(() => { if (!abort.signal.aborted) setLoading(false); });
    return () => abort.abort();
  }, [page, query, status, revision]);
  useEffect(() => () => request.current?.abort(), []);

  const closeDetail = useCallback(() => { request.current?.abort(); setDetail(null); setDetailError(""); setDetailLoading(false); }, []);
  async function openDetail(row) {
    request.current?.abort(); const abort = new AbortController(); request.current = abort;
    setDetail({ user: row, history: [] }); setDetailLoading(true); setDetailError("");
    try { const value = await getManagedUser(row.id, abort.signal); if (!abort.signal.aborted) setDetail(value); }
    catch (failure) { if (!abort.signal.aborted) setDetailError(errorText(failure)); }
    finally { if (!abort.signal.aborted) setDetailLoading(false); }
  }
  function askChange(row) {
    setChange(row); setReason(""); setChangeError(""); setNotice("");
  }
  async function confirmChange(event) {
    event.preventDefault();
    if (changing.current || !change || !reason.trim()) return;
    changing.current = true; setSaving(true); setChangeError("");
    try {
      const value = await setAccountLock(change.id, !change.locked, reason.trim());
      setData((old) => ({ ...old, items: old.items.map((row) => row.id === value.user.id ? value.user : row) }));
      setDetail((old) => old?.user.id === value.user.id ? value : old);
      setNotice(value.user.locked ? "Đã khóa tài khoản và vô hiệu hóa các phiên đăng nhập cũ." : "Đã mở khóa. Người dùng cần đăng nhập lại để tiếp tục.");
      setChange(null); setRevision((v) => v + 1);
    } catch (failure) { setChangeError(errorText(failure)); }
    finally { changing.current = false; setSaving(false); }
  }

  return <div className="au-page">
    <div className="au-page-heading"><div><span className="au-eyebrow">QUẢN TRỊ · TÀI KHOẢN</span><h1>Người dùng</h1><p>Theo dõi thông tin và quản lý quyền truy cập tài khoản.</p></div><Button variant="outline-primary" onClick={() => setRevision((v) => v + 1)} disabled={loading}><RefreshCw size={16} />Làm mới</Button></div>
    {notice && <Alert variant="success" dismissible onClose={() => setNotice("")}>{notice}</Alert>}
    <div className="au-toolbar"><label className="au-search"><Search size={18} /><input aria-label="Tìm người dùng" maxLength={100} placeholder="Tìm theo tên, tài khoản hoặc email…" value={search} onChange={(e) => setSearch(e.target.value)} /></label><Form.Select aria-label="Trạng thái tài khoản" value={status} onChange={(e) => { setStatus(e.target.value); setPage(1); }}><option value="ALL">Tất cả trạng thái</option><option value="ACTIVE">Hoạt động</option><option value="LOCKED">Đã khóa</option><option value="UNVERIFIED">Chờ xác minh</option></Form.Select></div>
    <section className="au-list"><div className="au-list-heading"><h2><Users size={18} />Danh sách tài khoản</h2><span>{data.totalElements} kết quả</span>{loading && <Spinner animation="border" size="sm" role="status"><span className="visually-hidden">Đang tải</span></Spinner>}</div>
      {error ? <div className="au-empty"><Alert variant="danger">{error}</Alert><Button variant="outline-primary" onClick={() => setRevision((v) => v + 1)}>Thử lại</Button></div> : <>
        <div className="au-table-wrap" aria-busy={loading}><table className="au-table"><thead><tr><th>Người dùng</th><th>Trạng thái</th><th>Vai trò</th><th>MFA</th><th>Thao tác</th></tr></thead><tbody>{data.items.map((row) => <tr key={row.id}><td><div className="au-person"><span className="au-avatar">{(row.fullName || row.username || "U").charAt(0).toUpperCase()}</span><div><button className="au-name" onClick={() => openDetail(row)}>{row.fullName || row.username}</button><span className="au-username">@{row.username}</span><small>{row.email}</small></div></div></td><td><Status user={row} /></td><td><span className={`au-role ${row.roles.includes("ADMIN") ? "admin" : ""}`}>{row.roles.includes("ADMIN") ? "Quản trị viên" : "Học viên"}</span></td><td><span className={`au-mfa ${row.mfaEnabled ? "enabled" : ""}`}><Shield size={14} />{row.mfaEnabled ? "Đã bật" : "Chưa bật"}</span></td><td><div className="au-row-actions"><Button variant="light" onClick={() => openDetail(row)} aria-label={`Xem thông tin ${row.username}`}><Eye size={16} />Chi tiết</Button>{canManageAccount(current, row) && <Button variant="link" className={row.locked ? "au-unlock" : "au-lock"} onClick={() => askChange(row)} aria-label={`${row.locked ? "Mở khóa" : "Khóa"} ${row.username}`}>{row.locked ? <Unlock size={15} /> : <Lock size={15} />}{row.locked ? "Mở khóa" : "Khóa"}</Button>}</div></td></tr>)}</tbody></table></div>
        {!data.items.length && !loading && <div className="au-empty"><Users size={32} /><h3>Không tìm thấy tài khoản</h3><p>Thử từ khóa hoặc trạng thái khác.</p></div>}
        <div className="au-pagination"><span>Trang {page} / {Math.max(1, data.totalPages)}</span><div><button aria-label="Trang trước" disabled={loading || page === 1} onClick={() => setPage((v) => v - 1)}><ChevronLeft size={17} /></button><button aria-label="Trang sau" disabled={loading || page >= data.totalPages} onClick={() => setPage((v) => v + 1)}><ChevronRight size={17} /></button></div></div>
      </>}
    </section>

    <Modal show={!!detail} onHide={closeDetail} centered scrollable size="lg" className="au-modal"><Modal.Header closeButton><Modal.Title>Thông tin tài khoản</Modal.Title></Modal.Header><Modal.Body>
      {detail && <><div className="au-detail-person"><span className="au-avatar">{(detail.user.fullName || detail.user.username).charAt(0).toUpperCase()}</span><div><h2>{detail.user.fullName || detail.user.username}</h2><p>@{detail.user.username}</p></div><Status user={detail.user} /></div>
        {detailLoading ? <div className="au-empty"><Spinner animation="border" size="sm" /></div> : detailError ? <Alert variant="danger">{detailError}<Button variant="link" onClick={() => openDetail(detail.user)}>Thử lại</Button></Alert> : <><dl className="au-detail-grid">{[["Mã người dùng", detail.user.id], ["Email", detail.user.email], ["Số điện thoại", detail.user.phoneNumber], ["Ngày sinh", detail.user.dob], ["Giới tính", ({ MALE: "Nam", FEMALE: "Nữ", OTHER: "Khác" })[detail.user.gender]], ["Mục tiêu IELTS", detail.user.bandsTarget], ["Xác minh email", detail.user.verified ? "Đã xác minh" : "Chờ xác minh"], ["Xác thực MFA", detail.user.mfaEnabled ? "Đã bật" : "Chưa bật"], ["Vai trò", detail.user.roles.join(", ")], ["Ngày tạo", dateText(detail.user.createdAt)]].map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value ?? "Chưa cập nhật"}</dd></div>)}</dl>
        <section className="au-history"><h3><Clock size={16} />Lịch sử khóa / mở khóa</h3>{!detail.history.length ? <p>Chưa có thay đổi trạng thái tài khoản.</p> : <ol>{detail.history.map((item, index) => <li key={index}><span className={item.action === "LOCK" ? "locked" : "active"}>{item.action === "LOCK" ? <Lock size={14} /> : <Unlock size={14} />}</span><div><strong>{item.action === "LOCK" ? "Đã khóa" : "Đã mở khóa"}</strong><p>{item.reason}</p><small>{item.actor} · {dateText(item.time)}</small></div></li>)}</ol>}</section></>}
      </>}
    </Modal.Body><Modal.Footer><Button variant="light" onClick={closeDetail}>Đóng</Button>{detail && !detailLoading && !detailError && canManageAccount(current, detail.user) && <Button variant={detail.user.locked ? "primary" : "outline-danger"} onClick={() => { const row = detail.user; closeDetail(); askChange(row); }}>{detail.user.locked ? <Unlock size={16} /> : <Lock size={16} />}{detail.user.locked ? "Mở khóa tài khoản" : "Khóa tài khoản"}</Button>}</Modal.Footer></Modal>

    <Modal show={!!change} onHide={() => !saving && setChange(null)} centered className="au-modal au-confirm"><Modal.Header closeButton={!saving}><Modal.Title>{change?.locked ? "Mở khóa tài khoản?" : "Khóa tài khoản?"}</Modal.Title></Modal.Header><Form onSubmit={confirmChange}><Modal.Body><div className={`au-confirm-icon ${change?.locked ? "unlock" : ""}`}>{change?.locked ? <Unlock size={25} /> : <Lock size={25} />}</div><h3>{change?.fullName || change?.username}</h3><p>{change?.locked ? "Người dùng có thể đăng nhập lại. Các phiên cũ vẫn bị vô hiệu hóa." : "Người dùng sẽ không thể đăng nhập hoặc tiếp tục sử dụng các phiên cũ. Dữ liệu học tập được giữ nguyên."}</p><Form.Label htmlFor="account-lock-reason">Lý do {change?.locked ? "mở khóa" : "khóa"} <span>*</span></Form.Label><Form.Control as="textarea" id="account-lock-reason" rows={3} maxLength={500} autoFocus required disabled={saving} placeholder="Nhập lý do để lưu vào lịch sử quản trị…" value={reason} onChange={(e) => setReason(e.target.value)} /><small className="au-reason-count">{reason.length}/500</small>{changeError && <Alert variant="danger">{changeError}</Alert>}</Modal.Body><Modal.Footer><Button variant="light" disabled={saving} onClick={() => setChange(null)}>Hủy</Button><Button type="submit" variant={change?.locked ? "primary" : "danger"} disabled={saving || !reason.trim()}>{saving ? <Spinner animation="border" size="sm" /> : change?.locked ? <CheckCircle size={16} /> : <Lock size={16} />}{saving ? "Đang xử lý…" : change?.locked ? "Xác nhận mở khóa" : "Xác nhận khóa"}</Button></Modal.Footer></Form></Modal>
  </div>;
}
