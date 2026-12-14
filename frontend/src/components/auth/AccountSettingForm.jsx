import { useEffect, useRef, useState } from "react";
import { Alert, Button, Form, Spinner } from "react-bootstrap";
import { Check, Save, Target, User } from "react-feather";
import { updateAccount } from "../../services/accountService";
import { accountError, profileDraft, todayInVietnam, validateProfile } from "../../utils/accountForms";

export default function AccountSettingForm({ profile, onSaved }) {
  const [draft, setDraft] = useState(() => profileDraft(profile));
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState(false);
  const controller = useRef(null);
  const pending = useRef(false);
  const baseline = profileDraft(profile);
  const dirty = JSON.stringify(draft) !== JSON.stringify(baseline);
  useEffect(() => { setDraft(profileDraft(profile)); }, [profile]);
  useEffect(() => () => controller.current?.abort(), []);
  function change(event) {
    const { name, value } = event.target;
    setDraft((old) => ({ ...old, [name]: value }));
    setErrors((old) => ({ ...old, [name]: undefined })); setSuccess(false); setError("");
  }
  async function submit(event) {
    event.preventDefault(); if (pending.current) return;
    const invalid = validateProfile(draft); setErrors(invalid);
    if (Object.keys(invalid).length || !dirty) return;
    const abort = new AbortController(); controller.current = abort;
    pending.current = true; setBusy(true); setError(""); setSuccess(false);
    try {
      const saved = await updateAccount(draft, abort.signal);
      if (!abort.signal.aborted) { onSaved(saved); setSuccess(true); }
    } catch (failure) { if (!abort.signal.aborted) setError(accountError(failure)); }
    finally { pending.current = false; if (!abort.signal.aborted) setBusy(false); }
  }
  return <Form noValidate onSubmit={submit} className="account-form">
    <div className="account-section-heading"><span><User size={19} /></span><div><h2>Thông tin cá nhân</h2><p>Thông tin cơ bản trong hồ sơ của bạn.</p></div></div>
    {error && <Alert variant="danger" role="alert">{error}</Alert>}
    {success && <div className="account-success" role="status"><Check size={16} />Đã lưu thay đổi của bạn.</div>}
    <div className="account-field-grid">
      <Form.Group className="account-wide" controlId="profile-full-name"><Form.Label>Họ và tên</Form.Label><Form.Control name="fullName" value={draft.fullName} maxLength={100} autoComplete="name" disabled={busy} onChange={change} isInvalid={!!errors.fullName} required /><Form.Control.Feedback type="invalid">{errors.fullName}</Form.Control.Feedback></Form.Group>
      <Form.Group controlId="profile-email"><Form.Label>Email</Form.Label><Form.Control type="email" value={profile.email || ""} readOnly autoComplete="email" /><small className="account-field-note">Email đăng nhập</small></Form.Group>
      <Form.Group controlId="profile-phone"><Form.Label>Số điện thoại</Form.Label><Form.Control type="tel" value={profile.phoneNumber || ""} placeholder="Chưa cập nhật" readOnly autoComplete="tel" /><small className="account-field-note">Thông tin đăng ký</small></Form.Group>
      <Form.Group controlId="profile-dob"><Form.Label>Ngày sinh</Form.Label><Form.Control type="date" name="dob" value={draft.dob} max={todayInVietnam()} disabled={busy} onChange={change} isInvalid={!!errors.dob} required /><Form.Control.Feedback type="invalid">{errors.dob}</Form.Control.Feedback></Form.Group>
      <Form.Group controlId="profile-gender"><Form.Label>Giới tính</Form.Label><Form.Select name="gender" value={draft.gender} disabled={busy} onChange={change} isInvalid={!!errors.gender} required><option value="">Chọn giới tính</option><option value="MALE">Nam</option><option value="FEMALE">Nữ</option><option value="OTHER">Khác</option></Form.Select><Form.Control.Feedback type="invalid">{errors.gender}</Form.Control.Feedback></Form.Group>
    </div>
    <div className="account-target"><span><Target size={23} /></span><div><h3>Mục tiêu IELTS</h3><p>Band điểm bạn đang hướng tới.</p></div><Form.Group controlId="profile-band"><Form.Label className="visually-hidden">Mục tiêu IELTS</Form.Label><Form.Select name="bandsTarget" value={draft.bandsTarget} disabled={busy} onChange={change} isInvalid={!!errors.bandsTarget} required><option value="">Chọn band</option>{Array.from({ length: 19 }, (_, i) => i / 2).map((value) => <option value={value} key={value}>{value.toFixed(1)} Band</option>)}</Form.Select><Form.Control.Feedback type="invalid">{errors.bandsTarget}</Form.Control.Feedback></Form.Group></div>
    <footer className="account-form-footer"><span>{busy ? "Đang lưu thay đổi…" : dirty ? "Bạn có thay đổi chưa lưu" : "Hồ sơ đã được cập nhật"}</span><div><Button variant="light" disabled={busy || !dirty} onClick={() => { setDraft(baseline); setErrors({}); setError(""); setSuccess(false); }}>Hoàn tác</Button><Button type="submit" disabled={busy || !dirty}>{busy ? <Spinner animation="border" size="sm" /> : <Save size={16} />}{busy ? "Đang lưu…" : "Lưu thay đổi"}</Button></div></footer>
  </Form>;
}
