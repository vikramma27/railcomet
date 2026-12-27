// What happens when something stands still: Cloudflare's timer, the cancelled list, or the watch on GitHub.
import test from 'node:test';
import assert from 'node:assert/strict';
import { world, json, KEYS, list, row, phone, T0 } from './kit.js';
import { HOUR, MINUTE, ist } from '../src/time.js';

const TICK = '3,8,13,18,23,28,33,38,43,48,53,58 * * * *';
/** Asks, and waits for whatever the server still does afterwards. */
async function ask(w, path, options = {}) { const after = [], r = await w.ask(path, { ...options, after }); await Promise.all(after); return { ...r, jobs: after.length }; }
const beaten = (w) => Number(w.db.one("SELECT value FROM kv WHERE key = 'beat'")?.value ?? 0);
const irctc = (trains = []) => ['irctc.dev', json(list(trains))];

test('the feed says when the server last looked, so a phone can tell quiet from asleep', async () => {
  const w = world();
  assert.deepEqual([(await w.ask('/v1/events')).json.data.looked, (await w.ask('/v1/events')).json.data.posts], [null, null]);
  await w.cron(TICK);
  w.db.all("INSERT INTO x_accounts(id, handle, newest, last_ok) VALUES ('3300204362', 'GMSRailway', 1, ?)", w.time - MINUTE);
  const d = (await w.ask('/v1/events?since=0')).json.data;
  assert.deepEqual([d.looked, d.posts], [ist(w.time), ist(w.time - MINUTE)]);
});

test('when the timer stands still, the next phone that asks sets off the round', async () => {
  const w = world(); await w.cron(TICK); const first = beaten(w);
  w.time += 6 * MINUTE; assert.equal((await ask(w, '/v1/events')).jobs, 0, 'one round is late, that happens'); assert.equal(beaten(w), first);
  w.time += 4 * MINUTE; const r = await ask(w, '/v1/events');
  assert.deepEqual([r.status, r.jobs, r.json.data.looked], [200, 1, ist(first)], 'the answer does not wait for it');
  assert.equal(beaten(w), w.time, 'the round went through');
  assert.equal((await ask(w, '/v1/events')).jobs, 0, 'and nothing more is due');
});

test('the public address wakes it too, and a hundred visitors start one round', async () => {
  const w = world(); w.time += MINUTE;
  const after = [], all = await Promise.all(Array.from({ length: 100 }, () => w.ask('/v1/up', { token: null, after }))); await Promise.all(after);
  assert.equal(all[0].status, 503); assert.equal(beaten(w), w.time);
  w.db.all("UPDATE kv SET value = '0' WHERE key = 'beat'"); w.time += 2 * MINUTE; await ask(w, '/v1/events'); assert.equal(beaten(w), 0, 'never twice within four minutes');
  w.time += 3 * MINUTE; await ask(w, '/v1/events'); assert.equal(beaten(w), w.time);
});

test('a missed cancelled list is fetched as well, and phones are told', async () => {
  const w = world({ env: KEYS, replies: [irctc([row('12637')])] }); await ask(w, '/v1/events'); assert.equal(w.to('irctc.dev').length, 0, 'the round for posts goes first');
  w.time += 5 * MINUTE; await w.cron(TICK); await ask(w, '/v1/events'); assert.equal(w.to('irctc.dev').length, 1);
  assert.deepEqual((await w.events()).map((e) => e.trainNo), ['12637']);
  w.time += 5 * MINUTE; await w.cron(TICK); assert.equal((await ask(w, '/v1/events')).jobs, 0, 'it is fresh now');
});

test('a source that never answers does not stop the server from catching up', async () => {
  // What the real server did on its first trial: nine accounts one after the other took longer than the time it has after an answer.
  const text = 'Train No. 12635 is cancelled on 28.12.2026', post = { type: 'status', id: '2005000000000000000', text, created_timestamp: T0 / 1000 - 60, author: { id: '3300204362', screen_name: 'GMSRailway' } };
  const w = world({ env: { SOURCE_XPOSTS: 'on' }, within: 60, replies: [['id:3300204362/', json({ code: 200, results: [post], cursor: {} })], ['api.fxtwitter.com', () => new Promise(() => {})]] });
  const from = Date.now(); await ask(w, '/v1/events'); assert.ok(Date.now() - from < 1500, 'it does not wait for the others');
  assert.equal(beaten(w), w.time, 'the round went through'); assert.equal(w.to('api.fxtwitter.com').length, 5, 'four side by side, and one more in the place that became free');
  assert.equal(w.db.one("SELECT last_ok FROM x_accounts WHERE id = '3300204362'").last_ok, w.time, 'what had come is kept');
  assert.equal(w.db.all('SELECT id FROM x_accounts').length, 1, 'the others are still due');
});

test('an answer that comes too late is not taken for read', async () => {
  const of = (id, name, n) => json({ code: 200, results: [{ type: 'status', id: String(2005000000000000000n + BigInt(n)), text: `Train No. 1263${n} is cancelled on 28.12.2026`, created_timestamp: T0 / 1000 - 60, author: { id, screen_name: name } }], cursor: {} });
  let late; const w = world({ env: { SOURCE_XPOSTS: 'on' }, within: 40, replies: [['id:3300204362/', of('3300204362', 'GMSRailway', 5)], ['api.fxtwitter.com', (c) => new Promise((r) => { late ??= () => r(of(c.url.match(/id:(\d+)/)[1], 'Another', 7)()); })]] });
  const batch = w.db.batch.bind(w.db); w.db.batch = async (l) => { late?.(); await new Promise((r) => setTimeout(r, 20)); return batch(l); };
  await ask(w, '/v1/events'); await new Promise((r) => setTimeout(r, 40));
  assert.deepEqual(w.db.all('SELECT id FROM x_accounts').map((r) => r.id), ['3300204362']); assert.equal(w.db.one('SELECT COUNT(*) AS n FROM posts').n, 1);
});

test('at night nobody asks for the list', async () => {
  const w = world({ env: KEYS, at: Date.parse('2026-12-28T01:30:00+05:30'), replies: [irctc()] }); await w.cron(TICK);
  assert.equal((await ask(w, '/v1/events')).jobs, 0); assert.equal(w.to('irctc.dev').length, 0);
});

test('catching up never spoils the answer', async () => {
  const w = world(), prepare = w.db.prepare.bind(w.db);
  w.db.prepare = (q) => { if (q.includes("'round'")) throw new Error('D1 is away'); return prepare(q); };
  assert.equal((await ask(w, '/v1/events')).status, 200); assert.equal((await ask(w, '/v1/up', { token: null })).status, 503);
});

test('the watch on GitHub is watched too', async () => {
  const w = world({ env: KEYS }), look = () => w.ask('/v1/up?by=github', { token: null }), part = async () => (await w.ask('/v1/up', { token: null })).json.parts.watch, note = async () => w.health('watch');
  await w.cron(TICK); assert.equal((await part()).state, 'late'); assert.equal((await note()).state, 'stale');
  w.time += MINUTE; await look(); const seen = w.time; w.time += MINUTE; assert.deepEqual(await part(), { state: 'ok', since: ist(seen) }); assert.deepEqual([(await note()).state, (await note()).lastSuccess], ['ok', ist(seen)]);
  const before = w.db.written.length; for (let i = 0; i < 30; i++) await look(); assert.equal(w.db.written.length, before, 'a stranger who says the same writes nothing');
  w.time += 3 * HOUR; assert.equal((await part()).state, 'late');
  assert.equal((await note()).state, 'needs_attention', 'the owner hears of it'); assert.match((await note()).message, /has not looked/i);
});

test('a phone that is not the owner\'s is not asked to look after GitHub', async () => {
  const w = world({ env: KEYS }); await w.ask('/v1/up?by=github', { token: null }); w.time = T0 + 4 * HOUR;
  const { health } = await import('../src/health.js');
  for (const [kind, state] of [['owner', 'needs_attention'], ['phone', 'stale'], ['guest', 'stale']]) {
    const h = await health({ db: w.db, env: w.env, now: () => w.time, who: { id: 'a', kind } }); assert.equal(h.sources.find((s) => s.id === 'watch').state, state, kind);
  }
});
