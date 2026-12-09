import test from 'node:test';
import assert from 'node:assert/strict';
import { createSseParser, matchesTopic } from './liveEvents.js';

const collect = () => {
  const events = [];
  return { events, feed: createSseParser((name, data) => events.push([name, data])) };
};

test('parses events split across arbitrary chunks', () => {
  const { events, feed } = collect();
  const text = 'event:ready\ndata:ok\n\n:ping\n\nevent:change\ndata:applications\n\nevent:recheck\ndata:now\n\n';
  for (const ch of text) feed(ch);
  assert.deepEqual(events, [['ready', 'ok'], ['change', 'applications'], ['recheck', 'now']]);
});

test('handles CRLF line endings and a space after the colon', () => {
  const { events, feed } = collect();
  feed('event: change\r\ndata: jobs\r\n\r\n');
  assert.deepEqual(events, [['change', 'jobs']]);
});

test('waits for the blank line before emitting', () => {
  const { events, feed } = collect();
  feed('event:change\ndata:profile\n');
  assert.equal(events.length, 0);
  feed('\n');
  assert.deepEqual(events, [['change', 'profile']]);
});

test('ignores comments and nameless events', () => {
  const { events, feed } = collect();
  feed(':ping\n\ndata:orphan\n\n');
  assert.deepEqual(events, []);
});

test('topic matching includes the reload-everything topic', () => {
  assert.equal(matchesTopic('jobs', ['jobs', 'applications']), true);
  assert.equal(matchesTopic('all', ['jobs']), true);
  assert.equal(matchesTopic('profile', ['jobs']), false);
});
