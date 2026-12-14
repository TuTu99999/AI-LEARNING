import { useEffect, useRef, useState } from "react";
import { Alert, Button, Form, Modal, Spinner } from "react-bootstrap";
import { CheckCircle, Copy, Key, Shield } from "react-feather";
import { learningRequest as api } from "../../services/learningService.js";

export default function TwoFactorSettings({ enabled, onChanged }) {
  const [mode, setMode] = useState(null);
  const [setup, setSetup] = useState(null);
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const request = useRef(null);
  const pending = useRef(false);
  useEffect(() => () => request.current?.abort(), []);
  function close() { if (!pending.current) { setMode(null); setSetup(null); setCode(""); setPassword(""); setError(""); } }
  async function run(operation) {
    if (pending.current) return;
    pending.current = true; setBusy(true); setError("");
    const abort = new AbortController(); request.current = abort;
    try { await operation(abort.signal); }
    catch (failure) { if (!abort.signal.aborted) setError(failure.response?.data?.message || "Chưa cập nhật được 2FA. Hãy kiểm tra mã và thử lại."); }
    finally { pending.current = false; if (!abort.signal.aborted) setBusy(false); }
  }
  function open() {
    setNotice(""); setCode(""); setPassword(""); setError("");
    if (enabled) { setMode("disable"); return; }
    setMode("enable"); setSetup(null);
    run(async signal => { setSetup(await api("post", "/2fa/setup", null, signal)); });
  }
  function confirm(event) {
    event.preventDefault();
    if (!/^\d{6}$/.test(code) || (mode === "disable" && !password)) return;
    run(async signal => {
      await api("post", mode === "enable" ? "/2fa/verify-enable" : "/2fa/disable",
        mode === "enable" ? { code } : { code, password }, signal);
      const value = mode === "enable";
      setMode(null); setSetup(null); setCode(""); setPassword("");
      setNotice(value ? "Đã bật xác thực hai bước cho tài khoản." : "Đã tắt xác thực hai bước.");
      onChanged(value);
    });
  }
  return <section className="account-mfa-panel">
    <div className="account-section-heading"><span><Shield size={20} /></span><div><h2>Xác thực hai bước</h2><p>Thêm mã từ ứng dụng xác thực khi đăng nhập trên app hoặc web.</p></div></div>
    {notice && <Alert variant="success" role="status">{notice}</Alert>}
    <div className="account-mfa-summary"><span className={`account-mfa-badge ${enabled ? "enabled" : ""}`}>{enabled ? <CheckCircle size={17} /> : <Key size={17} />}{enabled ? "Đang bảo vệ bằng 2FA" : "Chưa bật 2FA"}</span><Button variant={enabled ? "outline-secondary" : "primary"} onClick={open}>{enabled ? "Tắt 2FA" : "Bật xác thực hai bước"}</Button></div>
    <Modal show={!!mode} onHide={close} centered className="learning-modal account-mfa-modal" backdrop={busy ? "static" : true} keyboard={!busy}>
      <Modal.Header closeButton={!busy}><Modal.Title>{mode === "enable" ? "Thiết lập xác thực hai bước" : "Tắt xác thực hai bước"}</Modal.Title></Modal.Header>
      <Form onSubmit={confirm}><Modal.Body>
        {error && <Alert variant="danger" role="alert">{error}</Alert>}
        {mode === "enable" && !setup ? <div role="status"><Spinner animation="border" size="sm" /> Đang tạo khóa xác thực…{!busy && <Button variant="link" onClick={open}>Thử lại</Button>}</div> : <>
          {mode === "enable" ? <><p>Mở Google Authenticator hoặc Microsoft Authenticator, chọn <strong>Nhập khóa thiết lập</strong>.</p><div className="account-mfa-key"><small>KHÓA THIẾT LẬP · THEO THỜI GIAN</small><code>{setup?.secretKey}</code><Button variant="light" type="button" onClick={async () => { try { await navigator.clipboard.writeText(setup.secretKey); } catch { setError("Hãy chọn và sao chép khóa thủ công."); } }}><Copy size={15} />Sao chép khóa</Button></div><p>Đặt tên tài khoản là <strong>EasyEnglish</strong>, rồi nhập mã sáu số đang hiển thị trong ứng dụng.</p></>
            : <><p>Nhập mật khẩu hiện tại và mã trong ứng dụng xác thực để xác nhận.</p><Form.Group controlId="mfa-disable-password" className="mb-3"><Form.Label>Mật khẩu hiện tại</Form.Label><Form.Control type="password" autoComplete="current-password" value={password} disabled={busy} onChange={e=>setPassword(e.target.value)} required /></Form.Group></>}
          <Form.Group controlId="mfa-code"><Form.Label>Mã xác thực 6 số</Form.Label><Form.Control autoComplete="one-time-code" inputMode="numeric" pattern="[0-9]{6}" maxLength={6} value={code} disabled={busy} onChange={e=>setCode(e.target.value.replace(/\D/g,""))} placeholder="000000" required /></Form.Group>
        </>}
      </Modal.Body><Modal.Footer><Button variant="light" disabled={busy} onClick={close}>Để sau</Button><Button type="submit" disabled={busy || code.length !== 6 || (mode === "enable" && !setup) || (mode === "disable" && !password)}>{busy ? "Đang xác nhận…" : mode === "enable" ? "Xác nhận bật 2FA" : "Xác nhận tắt 2FA"}</Button></Modal.Footer></Form>
    </Modal>
  </section>;
}
