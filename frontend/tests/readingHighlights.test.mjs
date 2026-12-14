import test from "node:test";
import assert from "node:assert/strict";
import { highlightSegments, selectedPhrase } from "../src/utils/readingHighlights.js";
test("highlight ranges preserve the exact text and ignore stale positions", () => {
  const content = "An umbrella is blue.";
  const mark = { id: 1, startOffset: 3, endOffset: 11, selectedText: "umbrella" };
  const pieces = highlightSegments(content, [mark, { ...mark, id: 2, startOffset: 1 }]);
  assert.equal(pieces.map(part => part.text).join(""), content);
  assert.equal(pieces.filter(part => part.highlight).length, 1);
});
test("selection offsets use UTF-16 and permit a word or a short phrase only", () => {
  assert.deepEqual(selectedPhrase("☂️ blue umbrella", 3, 16), { startOffset: 3, endOffset: 16, selectedText: "blue umbrella" });
  assert.equal(selectedPhrase("one two three four five six", 0, 27), null);
  assert.equal(selectedPhrase("Hi.", 0, 3), null);
});
