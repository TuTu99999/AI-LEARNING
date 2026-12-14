import { learningRequest as api } from "./learningService.js";
import { listCached, getCached, putCached } from "./notebookCache.js";
import { acknowledge, deletedItem, mergeDownloaded, NOTEBOOK_TYPES, readContent } from "../utils/notebookModel.js";
import { readSession, userFromSession } from "../utils/session.js";

export const NOTEBOOK_EVENT = "easyenglish-notebook-changed";
let writes = Promise.resolve();
const syncing = new Map();
function ownerIsCurrent(owner) { return !!owner && userFromSession(readSession())?.username === owner; }
function checkOwner(owner) { if (!ownerIsCurrent(owner)) throw new Error("Tài khoản đã thay đổi. Hãy mở lại sổ tay."); }
function write(owner, operation) {
  const result = writes.catch(() => {}).then(async () => { checkOwner(owner); return operation(); });
  writes = result;
  return result.then((value) => { window.dispatchEvent(new CustomEvent(NOTEBOOK_EVENT, { detail: owner })); return value; });
}
export async function notebookItems(owner) {
  await writes.catch(() => {}); checkOwner(owner);
  return (await listCached(owner)).filter((row) => !row.deleted).sort((a, b) => new Date(b.time) - new Date(a.time));
}
export function persistNote(owner, draft) {
  return write(owner, async () => {
    const old = await getCached(owner, draft.id);
    if (old?.deleted) throw new Error("Ghi chú này đã được xóa.");
    const row = { ...old, id: draft.id, type: "NOTE", title: draft.title.trim().slice(0, 200) || "Ghi chú mới",
      content: JSON.stringify({ schemaVersion: 1, text: draft.text.slice(0, 25000) }), version: old?.version || 0,
      time: new Date().toISOString() };
    await putCached(owner, row); return row;
  });
}
export async function persistVocabulary(owner, word) {
  const normalized = word.term.trim().toLocaleLowerCase("en");
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(normalized));
  const key = "vocab-web:" + Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
  const row = await write(owner, async () => {
    const matching = (await listCached(owner)).find((row) => row.type === "VOCABULARY" && !row.deleted && readContent(row).term?.trim().toLocaleLowerCase("en") === normalized);
    const old = matching || await getCached(owner, key);
    const row = { ...old, id: old?.id || key, type: "VOCABULARY", title: word.term.slice(0, 200),
      content: JSON.stringify({ schemaVersion: 1, term: word.term, meaning: word.meaning || "", example: word.example || "", explanation: word.explanation || "" }),
      version: old?.version || 0, deleted: false, deletePending: false, pending: old?.deleted ? null : old?.pending, time: new Date().toISOString() };
    row.pending = { id: row.id, type: row.type, title: row.title, content: row.content, version: row.version };
    await putCached(owner, row); return row;
  });
  await syncVocabulary(owner);
  return row;
}
export function persistHighlight(owner, storyId, storyTitle, range) {
  return write(owner, async () => {
    const id = `highlight:${storyId}`;
    const old = await getCached(owner, id);
    const previous = old && !old.deleted ? readContent(old).ranges || [] : [];
    const ranges = [...previous.filter((value) => value.start !== range.start || value.end !== range.end), range].sort((a, b) => a.start - b.start);
    const row = { ...old, id, type: "HIGHLIGHT", title: storyTitle.slice(0, 200),
      content: JSON.stringify({ schemaVersion: 1, storyId, storyTitle, ranges }), version: old?.version || 0,
      deleted: false, deletePending: false, pending: old?.deleted ? null : old?.pending, time: new Date().toISOString() };
    await putCached(owner, row); return row;
  });
}
export async function saveToAccount(owner, id) {
  await write(owner, async () => {
    const row = await getCached(owner, id);
    if (!row || row.deleted) throw new Error("Mục này không còn trong sổ tay.");
    if (row.conflict) throw new Error("Hãy tải từ tài khoản để kiểm tra bản lưu trước.");
    if (row.content.length > 30000) throw new Error("Nội dung quá dài. Hãy chia thành các ghi chú nhỏ hơn.");
    const pending = { id: row.id, type: row.type, title: row.title, content: row.content, version: row.version || 0 };
    await putCached(owner, { ...row, pending });
  });
  await syncNotebook(owner);
}
export async function deleteFromNotebook(owner, id) {
  await write(owner, async () => { const row = await getCached(owner, id); if (row) await putCached(owner, deletedItem(row)); });
  await syncNotebook(owner);
}
export async function downloadNotebook(owner, resolveId) {
  checkOwner(owner);
  const rows = await api("get", "/learning/notebook?includeDeleted=true");
  const remote = resolveId ? rows.find((row) => row.id === resolveId) : null;
  if (resolveId) {
    if (!remote) throw new Error("Không tìm thấy bản lưu trên tài khoản.");
    return remote;
  }
  await write(owner, async () => {
    for (const row of rows) if (NOTEBOOK_TYPES.includes(row.type)) {
      if (row.type === "VOCABULARY" && row.id.startsWith("vocab-card:")) {
        await mergeVocabulary(owner, row); continue;
      }
      await putCached(owner, mergeDownloaded(await getCached(owner, row.id), row));
    }
  });
  return rows;
}
function normalizedTerm(term) { return (term || "").normalize("NFKC").trim().toLowerCase().replace(/’/g, "'").replace(/\s+/g, " "); }
async function mergeVocabulary(owner, remote) {
  const local = await getCached(owner, remote.id);
  if (local?.deletePending || (local?.version || 0) > remote.version) return;
  if (!remote.deleted) for (const alias of await listCached(owner)) {
    if (alias.type === "VOCABULARY" && alias.id !== remote.id && normalizedTerm(alias.title) === normalizedTerm(remote.title))
      await putCached(owner, { ...alias, deleted: true, pending: null, deletePending: false });
  }
  await putCached(owner, mergeDownloaded(local, remote, true));
}
/** Vocabulary syncs automatically; personal notes and highlights keep explicit cloud saving. */
export async function syncVocabulary(owner) {
  if (!ownerIsCurrent(owner) || !navigator.onLine) return;
  await write(owner, async () => {
    for (const row of await listCached(owner)) if (row.type === "VOCABULARY" && !row.deleted && !row.id.startsWith("vocab-card:") && !row.pending) {
      await putCached(owner, { ...row, pending: { id: row.id, type: row.type, title: row.title, content: row.content, version: row.version || 0 } });
    }
  });
  await syncNotebook(owner);
  const remote = await api("get", "/learning/notebook?includeDeleted=true");
  await write(owner, async () => {
    for (const row of remote) if (row.type === "VOCABULARY") await mergeVocabulary(owner, row);
  });
}
export function resolveNotebookConflict(owner, remote, keepLocal) {
  return write(owner, async () => {
    const local = await getCached(owner, remote.id);
    const merged = keepLocal && local ? { ...local, version: remote.version, savedTitle: remote.title, savedContent: remote.content, conflict: false, pending: null }
      : mergeDownloaded(local, remote, true);
    await putCached(owner, merged);
  });
}
export function syncNotebook(owner) {
  if (syncing.has(owner)) return syncing.get(owner);
  const task = (async () => {
    if (!ownerIsCurrent(owner) || !navigator.onLine) return;
    for (let count = 0; count < 100; count++) {
      await writes.catch(() => {}); checkOwner(owner);
      const row = (await listCached(owner)).find((item) => item.deletePending || (!item.deleted && item.pending));
      if (!row) return;
      try {
        if (row.deletePending) {
          const remote = await api("delete", `/learning/notebook/${encodeURIComponent(row.id)}`);
          await write(owner, async () => {
            const latest = await getCached(owner, row.id);
            if (latest) {
              const version = Math.max(latest.version || 0, remote.version);
              await putCached(owner, { ...latest, version, deletePending: false,
                pending: latest.pending ? { ...latest.pending, version } : null });
            }
          });
        } else {
          const sent = row.pending;
          const remote = await api("put", "/learning/notebook", sent);
          await write(owner, async () => {
            const latest = await getCached(owner, row.id);
            if (!latest) return;
            if (sent.type === "VOCABULARY" && remote.id !== sent.id) {
              await putCached(owner, { ...latest, deleted: true, pending: null, deletePending: false });
              await putCached(owner, { ...mergeDownloaded(null, remote, true), deleted: !!latest.deleted, deletePending: !!latest.deleted });
            } else await putCached(owner, acknowledge(latest, sent, remote));
          });
        }
      } catch (error) {
        if (!error.response) return; // Keep the durable queue for reconnect/reopen.
        if (error.response?.status === 409 && !row.deletePending) {
          await write(owner, async () => { const latest = await getCached(owner, row.id); if (latest && !latest.deleted) await putCached(owner, { ...latest, pending: null, conflict: true }); });
          continue;
        }
        throw error;
      }
    }
  })().finally(() => syncing.delete(owner));
  syncing.set(owner, task); return task;
}
