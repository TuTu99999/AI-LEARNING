import { createContext, useContext, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import axios from "../utils/http";
import { DJANGO_BASE_URL } from "../utils/config";
import { clearSession, readSession, saveSession, SESSION_EVENT, userFromSession } from "../utils/session";
import LoadingContext from "./layout/LoadingContext";
import NotificationContext from "./layout/NotificationContext";

const AuthContext = createContext();
const message = (error) => error.response?.data?.message || error.message || "Cannot connect to the server.";

export function AuthProvider({ children }) {
  const navigate = useNavigate();
  const [, setLoading] = useContext(LoadingContext);
  const [, setNotification] = useContext(NotificationContext);
  const [authTokens, setAuthTokens] = useState(readSession);
  const [user, setUser] = useState(() => userFromSession(readSession()));
  const [loginError, setLoginError] = useState(null);
  const [registrationError, setRegistrationError] = useState(null);
  const [twoFactorChallenge, setTwoFactorChallenge] = useState(null);
  const [loginBusy, setLoginBusy] = useState(false);

  useEffect(() => {
    const changed = (event) => {
      const session = event.type === "storage" ? readSession() : event.detail;
      setAuthTokens(session);
      setUser(userFromSession(session));
    };
    window.addEventListener(SESSION_EVENT, changed);
    window.addEventListener("storage", changed);
    return () => {
      window.removeEventListener(SESSION_EVENT, changed);
      window.removeEventListener("storage", changed);
    };
  }, []);

  function completeLogin(result, success) {
    saveSession(result);
    setTwoFactorChallenge(null);
    success?.();
    navigate("/");
  }

  async function loginUser(values, success) {
    setLoginBusy(true);
    setLoginError(null);
    try {
      const { data } = await axios.post(`${DJANGO_BASE_URL}/auth/login`, {
        username: values.email, password: values.password,
      });
      if (data.result?.requires2fa) {
        if (!data.result.tempToken) throw new Error("Missing two-factor challenge.");
        setTwoFactorChallenge(data.result.tempToken);
        return;
      }
      completeLogin(data.result, success);
    } catch (error) { setLoginError(message(error)); }
    finally { setLoginBusy(false); }
  }

  async function verifyTwoFactor(code) {
    setLoginBusy(true);
    setLoginError(null);
    try {
      const { data } = await axios.post(`${DJANGO_BASE_URL}/auth/login-2fa`, {
        tempToken: twoFactorChallenge, code,
      });
      completeLogin(data.result);
    } catch (error) { setLoginError(message(error)); }
    finally { setLoginBusy(false); }
  }

  async function logoutUser() {
    const session = readSession();
    try {
      if (session) await axios.post(`${DJANGO_BASE_URL}/auth/logout`, {
        accessToken: session.accessToken || session.token, refreshToken: session.refreshToken,
      });
    } catch {
      // Local sign-out remains available if the backend is unreachable.
    } finally {
      clearSession();
      setTwoFactorChallenge(null);
      navigate("/login");
    }
  }

  async function registerUser(values, success) {
    setLoading(true);
    setRegistrationError(null);
    try {
      const dob = values.dob ? String(values.dob).slice(0, 10).replace(/-/g, "/") : "2000/01/01";
      const { data } = await axios.post(`${DJANGO_BASE_URL}/users`, {
        username: values.email, password: values.password1,
        fullName: `${values.first_name} ${values.last_name}`.trim(),
        phoneNumber: values.phoneNumber, email: values.email, gender: values.gender || "OTHER", dob,
      });
      success?.();
      if (data.result?.enabled) {
        setNotification({ title: "Account created", message: "You can sign in now.", color: "success" });
        navigate("/login");
      } else {
        navigate(`/verify-email?email=${encodeURIComponent(values.email)}`);
      }
    } catch (error) { setRegistrationError(message(error)); }
    finally { setLoading(false); }
  }

  return <AuthContext.Provider value={{ user, authTokens, setUser, setAuthTokens,
    loginError, loginBusy, registrationError, loginUser, logoutUser, registerUser,
    twoFactorChallenge, verifyTwoFactor,
    cancelTwoFactor: () => { setTwoFactorChallenge(null); setLoginError(null); },
    loginUserWithToken: (result) => completeLogin(result),
  }}>{children}</AuthContext.Provider>;
}

export const useAuth = () => useContext(AuthContext);
export default AuthContext;
