export function highlightSegments(content, highlights) {
  const valid = highlights.filter((h) => Number.isInteger(h.startOffset) && h.startOffset >= 0 && h.endOffset > h.startOffset && h.endOffset <= content.length && content.slice(h.startOffset, h.endOffset) === h.selectedText).sort((a, b) => a.startOffset - b.startOffset);
  const result = []; let cursor = 0;
  for (const highlight of valid) {
    if (highlight.startOffset < cursor) continue;
    if (cursor < highlight.startOffset) result.push({ text: content.slice(cursor, highlight.startOffset) });
    result.push({ text: highlight.selectedText, highlight }); cursor = highlight.endOffset;
  }
  if (cursor < content.length) result.push({ text: content.slice(cursor) });
  return result;
}
export function selectedPhrase(content, start, end) {
  if (start < 0 || end > content.length || end <= start) return null;
  while (start < end && /\s/.test(content[start])) start++;
  while (end > start && /\s/.test(content[end - 1])) end--;
  const selectedText = content.slice(start, end);
  return /^[A-Za-z][A-Za-z’'\- ]{0,79}$/.test(selectedText) && selectedText.split(/\s+/).length <= 5 ? { startOffset: start, endOffset: end, selectedText } : null;
}
