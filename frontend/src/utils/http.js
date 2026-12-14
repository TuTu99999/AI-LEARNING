import axios from "axios";
import { DJANGO_BASE_URL } from "./config.js";
import { accessExpiresSoon, readSession, refreshSession } from "./session.js";
import { mediaUrl } from "./evaluation.js";

function normalizeMedia(value) {
  if (!value || typeof value !== "object") return;
  if (Array.isArray(value)) { value.forEach(normalizeMedia); return; }
  for (const key of Object.keys(value)) {
    if (["audioUrl", "imageUrl"].includes(key)) value[key] = mediaUrl(value[key], DJANGO_BASE_URL);
    else if (typeof value[key] === "object") normalizeMedia(value[key]);
  }
}

function isBackendRequest(config) {
  const url = new URL(axios.getUri(config), window.location.origin);
  const api = new URL(DJANGO_BASE_URL, window.location.origin);
  return url.origin === api.origin && url.pathname.startsWith(`${api.pathname}/`);
}

function isAuthRequest(config) {
  return /\/auth\/(login|login-2fa|refresh|logout|introspect)(?:[/?]|$)/.test(config.url);
}

function configure(client) {
  client.interceptors.request.use(async (config) => {
    if (!isBackendRequest(config) || isAuthRequest(config)) return config;
    let session = readSession();
    if (session?.refreshToken && accessExpiresSoon(session)) session = await refreshSession(session.accessToken || session.token);
    if (session?.accessToken || session?.token) config.headers.Authorization = `Bearer ${session.accessToken || session.token}`;
    return config;
  });
  client.interceptors.response.use((response) => {
    if (isBackendRequest(response.config)) normalizeMedia(response.data);
    return response;
  }, async (error) => {
    const config = error.config;
    if (error.response?.status !== 401 || !config || config._sessionRetry ||
        !isBackendRequest(config) || isAuthRequest(config) || !readSession()?.refreshToken) return Promise.reject(error);
    config._sessionRetry = true;
    const failedToken = String(config.headers?.Authorization || "").replace(/^Bearer /, "");
    const session = await refreshSession(failedToken);
    config.headers.Authorization = `Bearer ${session.accessToken}`;
    return client.request(config);
  });
  return client;
}

// Existing service modules import axios directly; apply the same contract once.
configure(axios);
export function createBackendClient() {
  return configure(axios.create({ baseURL: DJANGO_BASE_URL, timeout: 180000 }));
}
export default axios;
