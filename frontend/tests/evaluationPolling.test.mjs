import test from "node:test";
import assert from "node:assert/strict";
import { pollEvaluation } from "../src/utils/evaluationPolling.js";

const provisional = { status: "COMPLETED", result: { overall_band: 6.5, score_status: "PROVISIONAL" } };
const final = { status: "COMPLETED", result: { overall_band: 7, score_status: "FINAL" } };

test("initial scoring returns the provisional band after one fetch", async () => {
  let calls = 0;
  const result = await pollEvaluation(async () => { calls++; return provisional; }, { scoreOnly: true });
  assert.equal(calls, 1);
  assert.equal(result.result.overall_band, 6.5);
});

test("background review publishes a changed final band", async () => {
  const seen = [];
  let calls = 0;
  const result = await pollEvaluation(async () => ++calls === 1 ? provisional : final, {
    onProgress: (job) => seen.push(job.result.overall_band),
  });
  assert.deepEqual(seen, [6.5, 7]);
  assert.equal(result.result.score_status, "FINAL");
});

test("leaving the screen suppresses an in-flight response", async () => {
  const abort = new AbortController();
  let release;
  let updates = 0;
  const polling = pollEvaluation(() => new Promise((resolve) => { release = resolve; }), {
    signal: abort.signal, onProgress: () => updates++,
  });
  abort.abort();
  release(final);
  await assert.rejects(polling, { name: "AbortError" });
  assert.equal(updates, 0);
});

test("leaving during the polling delay prevents another request", async () => {
  const abort = new AbortController();
  let calls = 0;
  const polling = pollEvaluation(async () => { calls++; return provisional; }, {
    signal: abort.signal, onProgress: () => abort.abort(),
  });
  await assert.rejects(polling, { name: "AbortError" });
  assert.equal(calls, 1);
});

test("review failure retains the provisional score without polling forever", async () => {
  const job = { ...provisional, result: { ...provisional.result, review_error: { code: "Timeout" } } };
  assert.equal(await pollEvaluation(async () => job), job);
});
