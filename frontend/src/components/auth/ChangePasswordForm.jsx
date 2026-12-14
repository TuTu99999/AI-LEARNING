import { useEffect, useRef, useState } from "react";
import { Alert, Button, Form, Spinner } from "react-bootstrap";
import { Check, Eye, EyeOff, Lock } from "react-feather";
import { updatePassword } from "../../services/accountService";
import { accountError, validatePassword } from "../../utils/accountForms";

const blank = { oldPassword: "", newPassword: "", confirmPassword: "" };
const fields = [["oldPassword", "Mật khẩu hiện tại", "current-password"], ["newPassword", "Mật khẩu mới", "new-password"], ["confirmPassword", "Nhập lại mật khẩu mới", "new-password"]];

export default function ChangePasswordForm() {
  const [draft, setDraft] = useState(blank);
  const [visible, setVisible] = useState({});
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState(false);
  const pending = useRef(false);
  const controller = useRef(null);
  useEffect(() => () => controller.current?.abort(), []);
  async function submit(event) {
    event.preventDefault(); if (pending.current) return;
    const invalid = validatePassword(draft); setErrors(invalid); setSuccess(false); setError("");
    if (Object.keys(invalid).length) return;
    const abort = new AbortController(); controller.current = abort;
    pending.current = true; setBusy(true);
    try { await updatePassword(draft, abort.signal); if (!abort.signal.aborted) { setDraft(blank); setVisible({}); setSuccess(true); } }
    catch (failure) { if (!abort.signal.aborted) setError(accountError(failure)); }
    finally { pending.current = false; if (!abort.signal.aborted) setBusy(false); }
  }
  return <Form noValidate onSubmit={submit} className="account-form account-security-form">
    <div className="account-section-heading"><span><Lock size={19} /></span><div><h2>Đổi mật khẩu</h2><p>Sử dụng mật khẩu riêng cho tài khoản EasyEnglish.</p></div></div>
    {error && <Alert variant="danger" role="alert">{error}</Alert>}
    {success && <div className="account-success" role="status"><Check size={16} />Đã đổi mật khẩu thành công.</div>}
    <div className="account-password-fields">{fields.map(([key, label, autocomplete]) => <Form.Group controlId={`account-${key}`} key={key}><Form.Label>{label}</Form.Label><div className="account-password-input"><Form.Control type={visible[key] ? "text" : "password"} name={key} autoComplete={autocomplete} value={draft[key]} disabled={busy} isInvalid={!!errors[key]} required onChange={(e) => { setDraft((old) => ({ ...old, [key]: e.target.value })); setErrors((old) => ({ ...old, [key]: undefined })); setError(""); setSuccess(false); }} /><button type="button" disabled={busy} aria-label={`${visible[key] ? "Ẩn" : "Hiện"} ${label.toLowerCase()}`} aria-pressed={!!visible[key]} onClick={() => setVisible((old) => ({ ...old, [key]: !old[key] }))}>{visible[key] ? <EyeOff size={17} /> : <Eye size={17} />}</button></div>{errors[key] && <div className="account-field-error">{errors[key]}</div>}{key === "newPassword" && !errors[key] && <small className="account-field-note">Ít nhất 8 ký tự, gồm chữ hoa, chữ thường, số và ký tự đặc biệt.</small>}</Form.Group>)}</div>
    <footer className="account-form-footer"><span>Không chia sẻ mật khẩu với người khác.</span><Button type="submit" disabled={busy}>{busy ? <Spinner animation="border" size="sm" /> : <Lock size={16} />}{busy ? "Đang cập nhật…" : "Cập nhật mật khẩu"}</Button></footer>
  </Form>;
}
