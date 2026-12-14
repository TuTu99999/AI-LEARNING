import test from "node:test";
import assert from "node:assert/strict";
import axios from "axios";

const store = new Map();
globalThis.localStorage = {
  getItem: (key) => store.get(key) ?? null,
  setItem: (key, value) => store.set(key, value),
  removeItem: (key) => store.delete(key),
};
globalThis.window = new EventTarget();
window.location = { origin: "http://localhost:5173" };
globalThis.CustomEvent ??= class extends Event { constructor(type, options) { super(type); this.detail = options.detail; } };
const expires = Math.floor(Date.now() / 1000) + 3600;
const token = (subject) => `e30.${Buffer.from(JSON.stringify({ sub: subject, exp: expires })).toString("base64url")}.signature`;
let refreshCalls = 0;
let protectedCalls = 0;
axios.defaults.adapter = async (config) => {
  if (config.url.endsWith("/auth/refresh")) {
    refreshCalls += 1;
    await new Promise((resolve) => setTimeout(resolve, 10));
    assert.deepEqual(JSON.parse(config.data), { token: "refresh-old" });
    return { config, status: 200, headers: {}, data: { result: { accessToken: token("new"), refreshToken: "refresh-new" } } };
  }
  protectedCalls += 1;
  assert.equal(config.headers.Authorization, `Bearer ${token("new")}`);
  return { config, status: 200, headers: {}, data: {} };
};
const { saveSession, readSession, clearSession, refreshSession } = await import("../src/utils/session.js");
const { createBackendClient } = await import("../src/utils/http.js");

test("concurrent refresh rotates once and preserves user metadata", async () => {
  saveSession({ accessToken: token("old"), refreshToken: "refresh-old", userId: 1, fullName: "Test" });
  const responses = await Promise.all(Array.from({ length: 10 }, () => refreshSession(token("old"))));
  assert.equal(refreshCalls, 1);
  assert.equal(readSession().refreshToken, "refresh-new");
  assert.equal(readSession().userId, 1);
  assert.ok(responses.every((session) => session.accessToken === token("new")));
});

test("relative backend requests attach the current token", async () => {
  await createBackendClient().get("/users/my-info");
  assert.equal(protectedCalls, 1);
});

test("a two-factor challenge cannot be saved as a signed-in session", () => {
  assert.throws(() => saveSession({ requires2fa: true, tempToken: "pending" }));
  clearSession();
  assert.equal(readSession(), null);
});
