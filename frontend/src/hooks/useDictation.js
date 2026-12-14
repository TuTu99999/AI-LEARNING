import { useCallback, useEffect, useRef, useState } from "react";
import catalog from "../data/dictationCatalog.json";
import * as store from "../services/dictationService.js";

export default function useDictation(owner) {
  const [lessons, setLessons] = useState(catalog);
  const [attempts, setAttempts] = useState([]);
  const [active, setActive] = useState(null);
  const [message, setMessage] = useState("");
  const activeRef = useRef(null);
  const timer = useRef(null);
  const mounted = useRef(false);
  const refresh = useCallback(async (replaceConflicts = false) => {
    try {
      await store.sync(owner);
      const rows = await store.downloadProgress(owner, replaceConflicts);
      if (mounted.current) setAttempts(rows);
    } catch (error) {
      if (mounted.current) setMessage(error.response?.data?.message || "Tiến độ đã lưu trên trình duyệt. Sẽ đồng bộ lại khi có mạng.");
    }
  }, [owner]);
  useEffect(() => {
    mounted.current = true;
    const controller = new AbortController();
    store.cachedCatalog(owner).then(rows => { if (rows && !controller.signal.aborted) setLessons(rows); }).catch(() => {});
    store.attempts(owner).then(rows => { if (!controller.signal.aborted) setAttempts(rows); }).catch(() => setMessage("Chưa đọc được tiến độ trên trình duyệt."));
    store.refreshCatalog(owner, controller.signal).then(rows => { if (!controller.signal.aborted) setLessons(rows); }).catch(() => {});
    refresh();
    const online = () => refresh();
    window.addEventListener("online", online);
    return () => { mounted.current = false; controller.abort(); clearTimeout(timer.current); window.removeEventListener("online", online); store.sync(owner).catch(() => {}); };
  }, [owner, refresh]);
  function select(row) { activeRef.current = row; setActive(row); setMessage(""); }
  function save(row) {
    select(row);
    setAttempts(previous => [row, ...previous.filter(item => item.id !== row.id)].slice(0, 50));
    store.saveDraft(owner, row).catch(() => { if (mounted.current) setMessage("Chưa lưu được trên trình duyệt. Đừng đóng bài trước khi thử lại."); });
    clearTimeout(timer.current);
    timer.current = setTimeout(() => refresh(), 650);
  }
  function update(transform) {
    if (activeRef.current) save(transform(activeRef.current));
  }
  return { lessons, attempts, active, message, setMessage, select, save, update, refresh };
}
