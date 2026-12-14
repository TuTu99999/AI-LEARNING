import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { ArrowLeft, ArrowRight, BookOpen, Check, Eye, EyeOff, Headphones, Lock, Mic, PenTool, Shield, User } from "react-feather";
import { useAuth } from "../../context/AuthContext";
import { loginErrorText, loginNotice, loginValidation } from "../../utils/loginForm";
import "./LoginPage.css";

export default function LoginPage() {
  const { user, loginUser, loginError, loginBusy, twoFactorChallenge, verifyTwoFactor, cancelTwoFactor } = useAuth();
  const navigate = useNavigate();
  const { search } = useLocation();
  const notice = loginNotice(search);
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [visible, setVisible] = useState(false);
  const [errors, setErrors] = useState({});
  const [code, setCode] = useState("");
  const usernameInput = useRef(null), passwordInput = useRef(null), codeInput = useRef(null);
  useEffect(() => { document.title = "Đăng nhập | EasyEnglish"; }, []);
  useEffect(() => { if (user) navigate("/dashboard", { replace: true }); }, [user, navigate]);
  useEffect(() => { if (twoFactorChallenge) { setCode(""); codeInput.current?.focus(); } }, [twoFactorChallenge]);
  async function submit(event) {
    event.preventDefault();
    if (loginBusy) return;
    const invalid = loginValidation(username, password);
    setErrors(invalid);
    if (invalid.username) { usernameInput.current?.focus(); return; }
    if (invalid.password) { passwordInput.current?.focus(); return; }
    await loginUser({ email: username.trim(), password });
  }
  const serverError = loginErrorText(loginError);
  return <main className="eng-login-page">
    <div className="eng-login-shell">
      <section className="eng-login-story" aria-label="Học IELTS cùng EasyEnglish">
        <Link className="eng-login-brand" to="/"><span><BookOpen size={23} /></span>EasyEnglish<span className="eng-login-brand-dot">.</span></Link>
        <div className="eng-login-story-main"><span className="eng-login-kicker">MỖI NGÀY MỘT BƯỚC TIẾN</span><h2>Tiến gần hơn<br />đến mục tiêu <em>IELTS.</em></h2><p>Luyện tập theo cách của bạn.<br />Nhìn thấy tiến bộ qua từng bài làm.</p>
          <div className="eng-login-art" aria-hidden="true"><div className="eng-login-orbit orbit-one" /><div className="eng-login-orbit orbit-two" /><div className="eng-login-art-book"><BookOpen size={62} strokeWidth={1.4} /></div><span className="eng-login-art-icon art-headphones"><Headphones size={23} /></span><span className="eng-login-art-icon art-mic"><Mic size={23} /></span><span className="eng-login-art-icon art-pen"><PenTool size={23} /></span><span className="eng-login-art-note"><i><Check size={13} /></i>Tiến bộ từng ngày</span></div>
        </div><div className="eng-login-story-footer"><span>Listening</span><i /><span>Reading</span><i /><span>Writing</span><i /><span>Speaking</span></div>
      </section>
      <section className="eng-login-form-panel" aria-labelledby="login-title">
        <Link className="eng-login-home" to="/"><ArrowLeft size={14} />Trang chủ</Link>
        <div className="eng-login-form-content"><span className="eng-login-form-mark">{twoFactorChallenge ? <Shield size={24} /> : <User size={24} />}</span>
          <header><span className="eng-login-form-kicker">{twoFactorChallenge ? "BẢO VỆ TÀI KHOẢN" : "CHÀO MỪNG BẠN TRỞ LẠI"}</span><h1 id="login-title">{twoFactorChallenge ? "Xác thực đăng nhập" : "Đăng nhập"}</h1><p>{twoFactorChallenge ? "Nhập mã 6 số từ ứng dụng xác thực của bạn." : "Tiếp tục hành trình học tiếng Anh của bạn."}</p></header>
          {notice && !twoFactorChallenge && <div className={`eng-login-notice ${notice.tone}`} role="status">{notice.tone === "success" ? <Check size={16} /> : <Lock size={16} />}<span>{notice.text}</span></div>}
          {twoFactorChallenge ? <form noValidate onSubmit={event => { event.preventDefault(); if (!loginBusy && code.length === 6) verifyTwoFactor(code); }}>
            <label htmlFor="login-code">Mã xác thực</label><div className="eng-login-input"><Shield size={18} /><input ref={codeInput} id="login-code" value={code} onChange={event => setCode(event.target.value.replace(/\D/g, "").slice(0, 6))} inputMode="numeric" autoComplete="one-time-code" disabled={loginBusy} placeholder="000000" /></div>
            {serverError && <div className="eng-login-error" role="alert">{serverError}</div>}
            <button type="submit" className="eng-login-submit" disabled={loginBusy || code.length !== 6}>{loginBusy ? "Đang xác thực…" : "Xác thực"}<ArrowRight size={17} /></button><button type="button" className="eng-login-back" disabled={loginBusy} onClick={cancelTwoFactor}>Quay lại đăng nhập</button>
          </form> : <form noValidate onSubmit={submit} aria-busy={loginBusy}>
            <label htmlFor="login-username">Tên đăng nhập hoặc email</label><div className={`eng-login-input ${errors.username ? "invalid" : ""}`}><User size={18} /><input ref={usernameInput} id="login-username" name="username" value={username} disabled={loginBusy} autoComplete="username" autoCapitalize="none" spellCheck={false} aria-invalid={!!errors.username} aria-describedby={errors.username ? "login-username-error" : undefined} placeholder="Nhập tên đăng nhập hoặc email" onChange={event => { setUsername(event.target.value); setErrors(current => ({ ...current, username: "" })); }} /></div>
            {errors.username && <p className="eng-login-field-error" id="login-username-error" role="alert">{errors.username}</p>}
            <div className="eng-login-password-label"><label htmlFor="login-password">Mật khẩu</label><Link to="/reset/">Quên mật khẩu?</Link></div><div className={`eng-login-input ${errors.password ? "invalid" : ""}`}><Lock size={18} /><input ref={passwordInput} id="login-password" name="password" type={visible ? "text" : "password"} value={password} disabled={loginBusy} autoComplete="current-password" aria-invalid={!!errors.password} aria-describedby={errors.password ? "login-password-error" : undefined} placeholder="Nhập mật khẩu" onChange={event => { setPassword(event.target.value); setErrors(current => ({ ...current, password: "" })); }} /><button type="button" className="eng-login-visibility" aria-label={visible ? "Ẩn mật khẩu" : "Hiện mật khẩu"} aria-pressed={visible} disabled={loginBusy} onClick={() => setVisible(!visible)}>{visible ? <EyeOff size={18} /> : <Eye size={18} />}</button></div>
            {errors.password && <p className="eng-login-field-error" id="login-password-error" role="alert">{errors.password}</p>}
            {serverError && <div className="eng-login-error" role="alert">{serverError}</div>}
            <button type="submit" className="eng-login-submit" disabled={loginBusy}>{loginBusy ? <><span className="eng-login-spinner" />Đang đăng nhập…</> : <>Đăng nhập<ArrowRight size={17} /></>}</button>
            <p className="eng-login-register">Chưa có tài khoản? <Link to="/register/">Tạo tài khoản<ArrowRight size={13} /></Link></p>
          </form>}
          <div className="eng-login-bottom"><span /><BookOpen size={14} /><span /></div><p className="eng-login-footnote">Học đều đặn. Tiến bộ mỗi ngày.</p>
        </div>
      </section>
    </div>
  </main>;
}
