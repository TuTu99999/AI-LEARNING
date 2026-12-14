export const NOTEBOOK_TYPES = ["NOTE", "HIGHLIGHT", "VOCABULARY"];
export const dirty = (row) => !row.version || row.title !== row.savedTitle || row.content !== row.savedContent;
export const readContent = (row) => { try { return JSON.parse(row.content); } catch { return {}; } };
export function preview(row) {
  const content = readContent(row);
  return row.type === "NOTE" ? content.text || "" : row.type === "VOCABULARY"
    ? [content.meaning, content.example].filter(Boolean).join(" · ")
    : (content.ranges || []).map((range) => range.selectedText).join(" · ");
}
export function status(row) {
  if (row.conflict) return "Cần kiểm tra bản lưu";
  if (row.pending || row.deletePending) return "Đang chờ lưu";
  if (!row.version) return "Chỉ trên thiết bị này";
  return dirty(row) ? "Có thay đổi trên thiết bị" : "Đã lưu lên tài khoản";
}
export function mergeDownloaded(local, remote, replace = false) {
  if (local && remote.version < local.version) return local;
  if (remote.deleted) {
    if (local && !local.deleted && dirty(local) && !replace) return { ...local, version: remote.version, conflict: true, pending: null };
    return { ...remote, title: "", content: "", deleted: true, pending: null, deletePending: false, conflict: false };
  }
  if (local?.deleted && (local.deletePending || remote.version <= local.version)) return local;
  if (local && !replace && (remote.version < local.version ||
    ((dirty(local) || local.pending) && (local.title !== remote.title || local.content !== remote.content)))) return local;
  return { ...remote, savedTitle: remote.title, savedContent: remote.content, conflict: false, pending: null, deletePending: false };
}
export function acknowledge(local, sent, remote) {
  if (local.deleted) return { ...local, version: remote.version, pending: null, deletePending: true };
  const same = JSON.stringify(local.pending) === JSON.stringify(sent);
  return { ...local, version: remote.version, savedTitle: sent.title, savedContent: sent.content,
    pending: same ? null : local.pending ? { ...local.pending, version: remote.version } : null, conflict: false };
}
export function deletedItem(row) {
  return { ...row, title: "", content: "", savedTitle: null, savedContent: null, deleted: true,
    deletePending: !!(row.version || row.pending || row.deletePending), pending: null, conflict: false, time: new Date().toISOString() };
}
