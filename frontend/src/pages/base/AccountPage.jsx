import { useEffect, useRef, useState } from "react";
import { Alert, Button, Spinner } from "react-bootstrap";
import { ArrowRight, CheckCircle, Shield, Target, User } from "react-feather";
import { Link } from "react-router-dom";
import AccountSettingForm from "../../components/auth/AccountSettingForm";
import ChangePasswordForm from "../../components/auth/ChangePasswordForm";
import TwoFactorSettings from "../../components/auth/TwoFactorSettings";
import LearningHeader from "../../components/layout/LearningHeader";
import { getAccount } from "../../services/accountService";
import { accountError } from "../../utils/accountForms";
import { useAuth } from "../../context/AuthContext";
import { hasAdminAccess } from "../../utils/adminUsers";
import { readSession, saveSession, userFromSession } from "../../utils/session";
import "./AccountPage.css";

export default function AccountPage() {
  const { user } = useAuth();
  const owner = user?.username;
  const activeOwner = useRef(owner); activeOwner.current = owner;
  const [state, setState] = useState({ owner: null, profile: null });
  const [tab, setTab] = useState("profile");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  const profile = state.owner === owner ? state.profile : null;
  useEffect(() => { document.title = "Tài khoản của bạn | EasyEnglish"; }, []);
  useEffect(() => {
    const abort = new AbortController(); setLoading(true); setError("");
    getAccount(abort.signal).then((value) => { if (!abort.signal.aborted) setState({ owner, profile: value }); })
      .catch((failure) => { if (!abort.signal.aborted) setError(accountError(failure)); })
      .finally(() => { if (!abort.signal.aborted) setLoading(false); });
    return () => abort.abort();
  }, [owner, revision]);
  function saved(value) {
    if (activeOwner.current !== owner) return;
    setState({ owner, profile: { ...profile, ...value, name: value.fullName } });
    const session = readSession();
    if (userFromSession(session)?.username === owner) saveSession({ ...session, fullName: value.fullName });
  }
  const name = profile?.name || profile?.fullName || user?.fullName || owner || "";
  return <main className="learning-page account-page"><LearningHeader title="Tài khoản của bạn" label="Tài khoản" icon={User} subtitle="Quản lý hồ sơ, mục tiêu học tập và bảo mật." />
    {loading ? <div className="learning-panel learning-loading" role="status"><Spinner animation="border" size="sm" /><span>Đang tải hồ sơ của bạn…</span></div> : error ? <Alert variant="danger">{error}<Button variant="link" onClick={() => setRevision((v) => v + 1)}>Thử lại</Button></Alert> : profile && <div className="account-workspace" key={owner}>
      <aside className="account-sidebar"><section className="account-summary"><span className="account-avatar">{name.charAt(0).toUpperCase()}</span><h2>{name}</h2><p>@{owner}</p><span className="account-role"><CheckCircle size={12} />{hasAdminAccess(user) ? "Quản trị viên" : "Học viên EasyEnglish"}</span><div className="account-summary-target"><Target size={17} /><span>Mục tiêu IELTS</span><strong>{profile.bandsTarget == null ? "—" : Number(profile.bandsTarget).toFixed(1)}</strong></div></section>
        <div className="account-tabs" role="tablist" aria-label="Cài đặt tài khoản" aria-orientation="vertical"><button id="account-profile-tab" role="tab" aria-selected={tab === "profile"} aria-controls="account-profile-panel" onClick={() => setTab("profile")}><User size={17} />Thông tin cá nhân<ArrowRight size={14} /></button><button id="account-security-tab" role="tab" aria-selected={tab === "security"} aria-controls="account-security-panel" onClick={() => setTab("security")}><Shield size={17} />Mật khẩu & bảo mật<ArrowRight size={14} /></button></div>
        <Link to="/dashboard" className="account-back-link">Về góc học tập <ArrowRight size={14} /></Link>
      </aside><div className="account-content"><section role="tabpanel" id="account-profile-panel" aria-labelledby="account-profile-tab" hidden={tab !== "profile"}><AccountSettingForm profile={profile} onSaved={saved} /></section><section role="tabpanel" id="account-security-panel" aria-labelledby="account-security-tab" hidden={tab !== "security"}><ChangePasswordForm /><TwoFactorSettings enabled={!!profile.is2FA} onChanged={enabled => setState(current => ({ ...current, profile: { ...current.profile, is2FA: enabled } }))} /></section></div>
    </div>}
  </main>;
}
