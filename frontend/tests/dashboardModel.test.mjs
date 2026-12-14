import test from "node:test";
import assert from "node:assert/strict";
import { dashboardStats, upcomingEvents, resultLink, bandText, localDateKey } from "../src/utils/dashboardModel.js";

const part = (skillType, score, submitted = true) => ({ skillType, score, submitted });
test("empty and started attempts do not invent scores or completed tests", () => {
  const stats = dashboardStats([{ parts: [part("WRITING", 8, false), part("SPEAKING", null)] }]);
  assert.equal(stats.assessed, 0); assert.equal(stats.overall, null); assert.equal(stats.completedTests, 0);
  assert.equal(stats.completedParts, 0); assert.ok(stats.skills.every(skill => skill.score === null));
});
test("one speaking result cannot become an overall band of 1.5 or 2", () => {
  const stats = dashboardStats([{ parts: [part("SPEAKING", 7)] }]);
  assert.equal(stats.assessed, 1); assert.equal(stats.overall, null);
  assert.equal(stats.skills.find(skill => skill.key === "SPEAKING").score, 7);
});
test("a real submitted zero is included while invalid and missing scores are excluded", () => {
  const stats = dashboardStats([{ parts: [part("LISTENING", 0), part("READING", "7"), part("WRITING", -1), part("SPEAKING", 10)] }]);
  assert.equal(stats.assessed, 1); assert.equal(stats.skills[0].score, 0); assert.equal(stats.completedParts, 1);
  assert.equal(bandText(0), "0.0"); assert.equal(bandText(null), "—");
});
test("overall is calculated from all raw skill averages before half-band rounding", () => {
  const stats = dashboardStats([{ parts: [part("LISTENING", 6), part("READING", 6.5), part("WRITING", 7), part("SPEAKING", 7.5)] }]);
  assert.equal(stats.overall, 7); assert.equal(stats.completedTests, 1); assert.equal(stats.completedParts, 4);
  const averages = dashboardStats([{ parts: [part("LISTENING", 6), part("READING", 6), part("WRITING", 6), part("SPEAKING", 6)] }, { parts: [part("SPEAKING", 7)] }]);
  assert.equal(averages.overall, 6); assert.equal(averages.skills[3].score, 6.5);
});
test("next schedule excludes completed, past and invalid dates, and sorts future events", () => {
  const now = new Date("2026-11-28T10:00:00");
  const rows = [{ id: 1, scheduledTime: "2026-11-30T10:00:00" }, { id: 2, scheduledTime: "2026-11-29T10:00:00" },
    { id: 3, scheduledTime: "2026-11-28T09:00:00" }, { id: 4, scheduledTime: "2026-11-28T11:00:00", completed: true }, { id: 5, scheduledTime: "bad" }];
  assert.deepEqual(upcomingEvents(rows, now).map(row => row.id), [2, 1]);
  assert.equal(localDateKey("bad"), "");
});
test("history links use the correct full-test or skill attempt identifiers", () => {
  assert.equal(resultLink({ isFullTest: true, userExamId: 4 }), "/ieltstest/fulltest/result/4");
  for (const skill of ["LISTENING", "READING", "WRITING", "SPEAKING"]) assert.equal(resultLink({ skillType: skill, userExamPartId: 12 }), `/ieltstest/${skill.toLowerCase()}/result/12`);
  assert.equal(resultLink({ skillType: "UNKNOWN", userExamPartId: 12 }), "/history");
});
