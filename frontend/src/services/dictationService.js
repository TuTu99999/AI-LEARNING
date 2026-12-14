import { learningRequest as api } from "./learningService.js";
import http from "../utils/http.js";
import { DJANGO_BASE_URL } from "../utils/config.js";
import { readSession, userFromSession } from "../utils/session.js";
import { mergeRemote } from "../utils/dictation.js";

let database;
let writes = Promise.resolve();
const syncing = new Map();
function current(owner) {
  if (!owner || userFromSession(readSession())?.username !== owner) throw new Error("Tài khoản đã thay đổi. Hãy mở lại bài nghe.");
}
function db() {
  if (!database) database = new Promise((resolve, reject) => {
    const request = indexedDB.open("easyenglish-dictation", 1);
    request.onupgradeneeded = () => {
      const store = request.result.createObjectStore("items", { keyPath: ["owner", "kind", "id"] });
      store.createIndex("ownerKind", ["owner", "kind"]);
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => { database = null; reject(new Error("Chưa mở được bộ nhớ bài nghe.")); };
  });
  return database;
}
async function transaction(mode, operation) {
  const database = await db();
  return new Promise((resolve, reject) => {
    const tx = database.transaction("items", mode);
    const request = operation(tx.objectStore("items"));
    let result;
    request.onsuccess = () => { result = request.result; };
    tx.oncomplete = () => resolve(result);
    tx.onerror = () => reject(tx.error || new Error("Chưa lưu được bài nghe."));
    tx.onabort = () => reject(tx.error || new Error("Việc lưu đã bị gián đoạn."));
  });
}
const get = async (owner, kind, id) => (await transaction("readonly", store => store.get([owner, kind, id])))?.value;
const put = (owner, kind, id, value) => transaction("readwrite", store => store.put({ owner, kind, id, value }));
function write(owner, operation) {
  const job = writes.catch(() => {}).then(() => { current(owner); return operation(); });
  writes = job;
  return job;
}
export async function attempts(owner) {
  await writes.catch(() => {}); current(owner);
  return (await transaction("readonly", store => store.index("ownerKind").getAll([owner, "attempt"])))
    .map(row => row.value).sort((a, b) => new Date(b.updatedAt) - new Date(a.updatedAt)).slice(0, 50);
}
export const saveDraft = (owner, row) => write(owner, async () => {
  const old = await get(owner, "attempt", row.id);
  if (!old || row.state.revision >= old.state.revision)
    await put(owner, "attempt", row.id, { ...row, syncedRevision: Math.max(row.syncedRevision || 0, old?.syncedRevision || 0) });
});
export async function cachedCatalog(owner) { current(owner); return get(owner, "catalog", "v1"); }
export async function refreshCatalog(owner, signal) {
  current(owner); const rows = await api("get", "/dictation/lessons?includeArchived=true", null, signal); current(owner);
  await put(owner, "catalog", "v1", rows); return rows;
}
export function sync(owner) {
  if (syncing.has(owner)) return syncing.get(owner);
  const job = (async () => {
    for (const sent of await attempts(owner)) {
      if (sent.conflict || sent.state.revision <= (sent.syncedRevision || 0)) continue;
      current(owner);
      try {
        const remote = await api("put", `/dictation/sessions/${sent.id}`, sent.state);
        await write(owner, async () => {
          const latest = await get(owner, "attempt", sent.id);
          if (latest) await put(owner, "attempt", sent.id, { ...latest, syncedRevision: Math.max(latest.syncedRevision || 0, remote.state.revision) });
        });
      } catch (error) {
        if (error.response?.status !== 409) throw error;
        await write(owner, async () => {
          const latest = await get(owner, "attempt", sent.id);
          if (latest) await put(owner, "attempt", sent.id, { ...latest, conflict: true });
        });
      }
    }
  })().finally(() => syncing.delete(owner));
  syncing.set(owner, job); return job;
}
export async function downloadProgress(owner, replaceConflicts = false) {
  current(owner); const rows = await api("get", "/dictation/sessions"); current(owner);
  for (const remote of rows) await write(owner, async () => {
    const old = await get(owner, "attempt", remote.id);
    const next = replaceConflicts && old?.conflict ? { ...remote, syncedRevision: remote.state.revision, conflict: false } : mergeRemote(old, remote);
    await put(owner, "attempt", remote.id, next);
  });
  return attempts(owner);
}
export async function audioBlob(owner, lessonId, index, signal) {
  current(owner); const id = `${lessonId}:${index}`;
  const cached = await get(owner, "audio", id);
  if (cached) return cached;
  const response = await http.get(`${DJANGO_BASE_URL}/dictation/audio/${encodeURIComponent(lessonId)}/${index}`, { responseType: "blob", signal, timeout: 30000 });
  current(owner);
  if (response.data.size < 45 || response.data.size > 2_000_000) throw new Error("Audio không hợp lệ.");
  await put(owner, "audio", id, response.data); return response.data;
}
