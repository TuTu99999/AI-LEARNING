import test from 'node:test';
import assert from 'node:assert/strict';
import { acknowledge, deletedItem, dirty, mergeDownloaded, preview, readContent, status } from '../src/utils/notebookModel.js';

const note = { id: 'n', type: 'NOTE', title: 'Goal', content: '{"schemaVersion":1,"text":"Study daily"}', version: 2 };
const saved = { ...note, savedTitle: note.title, savedContent: note.content };
test('new draft is local and all three content types have readable previews', () => {
  assert.equal(status({ ...note, version: 0 }), 'Chỉ trên thiết bị này');
  assert.equal(preview(note), 'Study daily');
  assert.equal(preview({ type: 'VOCABULARY', content: '{"meaning":"gọi món","example":"Order tea"}' }), 'gọi món · Order tea');
  assert.equal(preview({ type: 'HIGHLIGHT', content: '{"ranges":[{"selectedText":"under a tree"}]}' }), 'under a tree');
  assert.deepEqual(readContent({ content: 'bad json' }), {});
});
test('deleting a local-only note does not schedule a server request', () => {
  const deleted = deletedItem({ ...note, version: 0 });
  assert.equal(deleted.deleted, true); assert.equal(deleted.deletePending, false);
  assert.equal(deleted.content, ''); assert.equal(deleted.title, '');
});
test('saved items and pending uploads queue deletion and remove old plaintext', () => {
  for (const row of [saved, { ...note, version: 0, pending: note }]) {
    const deleted = deletedItem(row);
    assert.equal(deleted.deletePending, true); assert.equal(deleted.pending, null);
    assert.equal(deleted.savedContent, null); assert.equal(deleted.content, '');
  }
});
test('remote downloads cannot recreate a locally deleted item', () => {
  const deleted = deletedItem(saved);
  assert.deepEqual(mergeDownloaded(deleted, note), deleted);
});
test('a remote deletion removes a clean copy but retains dirty changes as a conflict', () => {
  const remote = { ...note, title: '', content: '', deleted: true, version: 3 };
  assert.equal(mergeDownloaded(saved, remote).deleted, true);
  const edited = { ...saved, title: 'My change' };
  const conflict = mergeDownloaded(edited, remote);
  assert.equal(conflict.title, 'My change'); assert.equal(conflict.conflict, true);
  assert.equal(mergeDownloaded(edited, remote, true).deleted, true);
});
test('upload acknowledgement preserves newer edits and a queued deletion', () => {
  const sent = { ...note };
  const ack = acknowledge({ ...saved, content: 'newer', pending: sent }, sent, { version: 3 });
  assert.equal(ack.content, 'newer'); assert.equal(dirty(ack), true);
  const deleted = acknowledge(deletedItem({ ...saved, pending: sent }), sent, { version: 3 });
  assert.equal(deleted.deleted, true); assert.equal(deleted.deletePending, true); assert.equal(deleted.content, '');
});
test('download preserves local edits, version ordering, and independently queued uploads', () => {
  const edited = { ...saved, content: 'edited' };
  assert.deepEqual(mergeDownloaded(edited, { ...note, content: 'other', version: 3 }), edited);
  assert.deepEqual(mergeDownloaded(saved, { ...note, version: 1 }), saved);
  const next = { ...note, content: 'next' };
  const ack = acknowledge({ ...saved, pending: next }, note, { version: 3 });
  assert.equal(ack.pending.content, 'next'); assert.equal(ack.pending.version, 3);
});
