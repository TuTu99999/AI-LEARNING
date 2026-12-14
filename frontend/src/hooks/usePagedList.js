import { useEffect, useRef, useState } from "react";
import { createBackendClient } from "../utils/http";

const client = createBackendClient();

export default function usePagedList(path, filters = {}, initialSize = 20) {
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(initialSize);
  const [revision, setRevision] = useState(0);
  const [result, setResult] = useState({ items: [], totalElements: 0 });
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const key = JSON.stringify(filters);
  const previous = useRef(key);
  // Filter changes request page one immediately, without first fetching an old page.
  const effectivePage = previous.current === key ? page : 1;
  const contextKey = `${path}|${key}|${size}`;
  const resultKey = `${path}|${key}|${effectivePage}|${size}`;
  useEffect(() => {
    previous.current = key;
    setPage(effectivePage);
    if (!path) { setResult({ items: [], totalElements: 0 }); setBusy(false); return; }
    const controller = new AbortController();
    setBusy(true); setError("");
    client.get(path, { params: { ...JSON.parse(key), page: effectivePage, size }, signal: controller.signal })
      .then(({ data }) => {
        if (controller.signal.aborted) return;
        if (data.code !== 200) throw new Error(data.message || "Chưa tải được danh sách.");
        const last = Math.max(1, data.result.totalPages);
        if (effectivePage > last) { setPage(last); return; }
        setResult({ ...data.result, key: resultKey, contextKey });
      })
      .catch(failure => { if (!controller.signal.aborted) setError(failure.response?.data?.message || failure.message); })
      .finally(() => { if (!controller.signal.aborted) setBusy(false); });
    return () => controller.abort();
  }, [path, key, effectivePage, size, revision, resultKey, contextKey]);
  const current = result.key === resultKey ? result : { items: [],
    totalElements: result.contextKey === contextKey ? result.totalElements : 0,
    totalPages: result.contextKey === contextKey ? result.totalPages : 0 };
  return { ...current, page: effectivePage, size, busy, error, setPage,
    setSize: value => { setPage(1); setSize(value); }, reload: () => setRevision(value => value + 1) };
}

