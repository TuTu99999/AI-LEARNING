import { useEffect, useState } from "react";
import { createBackendClient } from "../utils/http";

const client = createBackendClient();
const endpoints = { profile: "/users/myInfo", exams: "/userexams/my-exams", history: "/userexams/test-history?limit=5", events: "/schedule", leaderboard: "/userexams/leaderboard?limit=5" };

export default function useDashboardData(owner) {
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState({ owner: null, values: {}, errors: {}, loading: true });
  useEffect(() => {
    const controller = new AbortController();
    setState(current => current.owner === owner ? { ...current, loading: true } : { owner, values: {}, errors: {}, loading: true });
    const entries = Object.entries(endpoints);
    Promise.allSettled(entries.map(async ([, path]) => {
      const { data } = await client.get(path, { signal: controller.signal });
      // Older schedule responses use code 0 in a successful HTTP 200 envelope.
      if (![0, 200].includes(data.code) || data.result == null) throw new Error("Chưa tải được dữ liệu. Hãy thử lại.");
      return data.result;
    })).then(results => {
      if (controller.signal.aborted) return;
      const values = {}, errors = {};
      results.forEach((result, index) => {
        const key = entries[index][0];
        if (result.status === "fulfilled") values[key] = result.value;
        else errors[key] = result.reason.response?.data?.message || result.reason.message;
      });
      setState({ owner, values, errors, loading: false });
    });
    const changed = () => setRevision(value => value + 1);
    window.addEventListener("scheduleCreated", changed);
    return () => { controller.abort(); window.removeEventListener("scheduleCreated", changed); };
  }, [owner, revision]);
  const current = state.owner === owner ? state : { values: {}, errors: {}, loading: true };
  return { ...current, reload: () => setRevision(value => value + 1) };
}
