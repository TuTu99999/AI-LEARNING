import { needsPolling } from "./evaluation.js";

export function abortableDelay(milliseconds, signal) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) { reject(new DOMException("Cancelled", "AbortError")); return; }
    const aborted = () => { clearTimeout(timer); reject(new DOMException("Cancelled", "AbortError")); };
    const timer = setTimeout(() => { signal?.removeEventListener("abort", aborted); resolve(); }, milliseconds);
    signal?.addEventListener("abort", aborted, { once: true });
  });
}

export async function pollEvaluation(fetchJob, { signal, onProgress = () => {}, scoreOnly = false } = {}) {
  for (let attempt = 0; attempt < 240; attempt += 1) {
    if (signal?.aborted) throw new DOMException("Cancelled", "AbortError");
    const job = await fetchJob();
    if (signal?.aborted) throw new DOMException("Cancelled", "AbortError");
    onProgress(job);
    if (["FAILED", "REJECTED", "CANCELLED"].includes(job.status) || job.result?.status === "REJECTED") {
      throw new Error(job.errorMessage || job.result?.rejection_reason || "The submission could not be evaluated.");
    }
    if (!needsPolling(job, { scoreOnly })) return job;
    await abortableDelay(1500, signal);
  }
  throw new Error("Evaluation is taking longer than expected. Open history to check again.");
}

