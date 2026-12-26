import assert from 'node:assert/strict';
import { test } from 'node:test';
import { KEYS, TOKEN, world } from './kit.js';

const ROUTES = [['GET', '/v1/health'], ['GET', '/v1/config'], ['POST', '/v1/devices'], ['DELETE', '/v1/devices/phone-0001'], ['POST', '/v1/test-push'],
  ['GET', '/v1/events'], ['GET', '/v1/live/12657'], ['GET', '/v1/board/MS'], ['GET', '/v1/coach/12657'], ['POST', '/v1/pnr'], ['GET', '/v1/seats'], ['GET', '/v1/fare'],
  ['GET', '/v1/schedule/12657'], ['GET', '/v1/between'], ['GET', '/'], ['OPTIONS', '/v1/health']];

test('every address refuses a missing or wrong token, without a word of detail', async () => {
  for (const [method, path] of ROUTES) {
    for (const token of [null, 'wrong', TOKEN + 'x', TOKEN.slice(0, -1), '']) {
      const w = world({ env: KEYS });
      const r = await w.ask(path, { method, token });
      assert.equal(r.status, 401, `${method} ${path}`);
      assert.deepEqual(r.json, { ok: false, serverTime: '2026-12-27T10:00:00+05:30' });
      assert.equal(w.calls.length, 0);
      assert.equal(w.db.queries, 0, 'a stranger must not cost database work');
    }
  }
});

test('with no APP_TOKEN saved, nobody gets in', async () => {
  const w = world({ env: { APP_TOKEN: undefined } });
  assert.equal((await w.ask('/v1/health', { token: '' })).status, 401);
  assert.equal((await w.ask('/v1/health', { token: 'undefined' })).status, 401);
});

test('a line end or byte-order mark saved with a secret does no harm', async () => {
  const w = world({ env: { APP_TOKEN: `\uFEFF${TOKEN}\r\n`, FIREBASE_CLIENT: '\uFEFF{"projectId":"p","senderId":"1","appId":"a","apiKey":"k"}\r\n' } });
  assert.equal((await w.ask('/v1/config')).status, 200);
  assert.equal((await world({ env: { APP_TOKEN: ' \r\n' } }).ask('/v1/health', { token: '' })).status, 401);
});

test('other ways of sending the token do not count', async () => {
  const w = world();
  assert.equal((await w.ask('/v1/health', { token: null, headers: { authorization: `Basic ${TOKEN}` } })).status, 401);
  assert.equal((await w.ask(`/v1/health?token=${TOKEN}`, { token: null })).status, 401);
});

test('answers are never cached and carry no cross-site permission', async () => {
  const w = world();
  const r = await w.ask('/v1/health', { headers: { origin: 'https://evil.example' } });
  assert.equal(r.status, 200);
  assert.equal(r.headers.get('cache-control'), 'no-store');
  assert.equal(r.headers.get('access-control-allow-origin'), null);
});

test('a stranger who keeps guessing is slowed down', async () => {
  const w = world(), headers = { 'cf-connecting-ip': '203.0.113.9' };
  let last;
  for (let i = 0; i < 25; i++) last = await w.ask('/v1/health', { token: 'guess', headers });
  assert.equal(last.status, 429);
  assert.equal((await w.ask('/v1/health', { headers })).status, 200, 'the right token still works');
});

test('more than 120 requests in a minute are refused, and the next minute is fresh', async () => {
  const w = world();
  for (let i = 0; i < 120; i++) assert.equal((await w.ask('/v1/config')).status, 501);
  const r = await w.ask('/v1/config');
  assert.equal(r.status, 429);
  assert.equal(r.json.error, 'quota');
  w.time += 60_000;
  assert.equal((await w.ask('/v1/config')).status, 501);
});
