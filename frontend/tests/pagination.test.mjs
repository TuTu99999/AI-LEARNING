import test from "node:test";
import assert from "node:assert/strict";
import { pageInfo, pageNumbers } from "../src/utils/pagination.js";

test("empty lists have one navigable page and no invalid range", () => {
  assert.deepEqual(pageInfo(0, 4, 12), { page: 1, pages: 1, start: 0, end: 0 });
});
test("the last page retains its remaining records", () => {
  assert.deepEqual(pageInfo(25, 3, 12), { page: 3, pages: 3, start: 24, end: 25 });
});
test("deleting the last record or filtering clamps a stale page", () => {
  assert.equal(pageInfo(24, 3, 12).page, 2);
  assert.equal(pageInfo(2, 15, 20).page, 1);
});
test("changing size cannot produce a page outside the new range", () => {
  assert.deepEqual(pageInfo(100, 9, 50), { page: 2, pages: 2, start: 50, end: 100 });
});
test("long page lists show endpoints and neighbors with unique ellipses", () => {
  assert.deepEqual(pageNumbers(10, 20), [1, "gap-9", 9, 10, 11, "gap-20", 20]);
  assert.deepEqual(pageNumbers(1, 1), [1]);
  assert.deepEqual(pageNumbers(1, 2), [1, 2]);
});
