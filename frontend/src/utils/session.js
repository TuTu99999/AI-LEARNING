import axios from "axios";
import jwtDecode from "jwt-decode";
import { DJANGO_BASE_URL } from "./config.js";

export const SESSION_EVENT = "easyenglish-session";
const authTransport = axios.create({ baseURL: DJANGO_BASE_URL, timeout: 30000 });
let refreshInFlight = null;

export function readSession() {
  try { return JSON.parse(localStorage.getItem("authTokens")) || null; }
  catch { return null; }
}

export function userFromSession(session) {
  if (!session?.accessToken && !session?.token) return null;
  try {
    const claims = jwtDecode(session.accessToken || session.token);
    return { userId: session.userId, fullName: session.fullName, role: session.role,
      username: claims.sub, scope: claims.scope, exp: claims.exp };
  } catch { return null; }
}

export function saveSession(result, previous = {}) {
  const accessToken = result.accessToken || result.token;
  if (!accessToken || result.requires2fa) throw new Error("Complete sign-in before saving the session.");
  const session = { ...previous, ...result, accessToken, token: accessToken };
  if (!userFromSession(session)) throw new Error("The server returned an invalid access token.");
  localStorage.setItem("authTokens", JSON.stringify(session));
  localStorage.setItem("user", JSON.stringify(userFromSession(session)));
  window.dispatchEvent(new CustomEvent(SESSION_EVENT, { detail: session }));
  return session;
}

export function clearSession() {
  localStorage.removeItem("authTokens");
  localStorage.removeItem("user");
  window.dispatchEvent(new CustomEvent(SESSION_EVENT, { detail: null }));
}

export function accessExpiresSoon(session) {
  const user = userFromSession(session);
  return !user || !user.exp || user.exp * 1000 <= Date.now() + 30000;
}

export async function refreshSession(expectedAccessToken) {
  const current = readSession();
  if (!current?.refreshToken) throw new Error("Your session has expired. Please sign in again.");
  if (expectedAccessToken && (current.accessToken || current.token) !== expectedAccessToken) return current;
  if (!refreshInFlight) {
    const refreshToken = current.refreshToken;
    refreshInFlight = authTransport.post("/auth/refresh", { token: refreshToken })
      .then(({ data }) => {
        if (readSession()?.refreshToken !== refreshToken) throw new Error("The session changed while refreshing. Please retry.");
        return saveSession(data.result, current);
      })
      .catch((error) => {
        if ([400, 401, 403].includes(error.response?.status) && readSession()?.refreshToken === refreshToken) clearSession();
        throw error;
      })
      .finally(() => { refreshInFlight = null; });
  }
  return refreshInFlight;
}
