import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { LIMITS, passOf, question } from '../src/installs.js';
import { reserve } from '../src/quota.js';
import { railradar } from '../src/sources/index.js';
import { HOUR, MINUTE } from '../src/time.js';
import { fixture, google, json, KEYS, list, row, serviceAccount, TOKEN, world } from './kit.js';

const LIST = '*/15 * * * *', TICK = '3,8,13,18,23,28,33,38,43,48,53,58 * * * *', NIGHT = '37 * * * *';
const who = (n) => String(n).padStart(64, '0');
const hello = async (w) => (await w.ask('/v1/hello', { token: null })).json.data.challenge;
const guest = async (w, n = 1) => w.ask('/v1/join', { method: 'POST', token: null, body: { challenge: await hello(w), phone: who(n) } });
/** A phone that is already let in, as a given kind. */
const inside = (w, kind, n = 1) => {
  const id = (kind === 'guest' ? 'g' : 'h') + String(n).padStart(24, '0');
  w.db.all('INSERT INTO installs(id, kind, made_at, made_day, seen_at) VALUES (?1, ?2, ?3, ?4, ?3)', id, kind, w.time, '2026-12-01');
  return passOf(w.env, id);
};

test('an app lets itself in: a question, an answer, a pass that works', async () => {
  const w = world({ env: KEYS }), r = await guest(w);
  assert.equal(r.status, 200);
  assert.equal(r.json.data.kind, 'guest');
  assert.equal((await w.ask('/v1/events', { token: r.json.data.pass })).status, 200);
  // The same phone again, after a reinstall: the same pass, no second place taken.
  assert.equal((await guest(w)).json.data.pass, r.json.data.pass);
  assert.equal(w.db.all('SELECT * FROM installs').length, 1);
  assert.notEqual((await guest(w, 2)).json.data.pass, r.json.data.pass);
});

test("only this server's own question, answered within ten minutes, counts", async () => {
  const w = world(), c = await hello(w), send = (body) => w.ask('/v1/join', { method: 'POST', token: null, body });
  for (const challenge of [undefined, '', 'x', c + '0', c.replace(/.$/, (x) => (x === '0' ? '1' : '0')), c.replace('.', 'z.')]) assert.equal((await send({ challenge, phone: who(1) })).status, 400);
  for (const phone of [undefined, '', 'abc', who(1) + '0', who(1).toUpperCase() + 'Z']) assert.equal((await send({ challenge: c, phone })).status, 400);
  w.time += 9 * MINUTE;
  assert.equal((await send({ challenge: c, phone: who(1) })).status, 200);
  w.time += 2 * MINUTE;
  assert.equal((await send({ challenge: c, phone: who(1) })).status, 400);
  assert.equal((await world({ env: { APP_TOKEN: 'another-server-altogether' } }).ask('/v1/join', { method: 'POST', token: null, body: { challenge: c, phone: who(1) } })).status, 400);
});

test('a made-up or altered pass costs no database work', async () => {
  const w = world(), pass = inside(w, 'phone');
  for (const bad of [pass + '0', pass.slice(0, -1), pass.replace('p1.h', 'p1.g'), pass.replace(/.$/, (x) => (x === '0' ? '1' : '0')), 'p1.x.y', passOf({ APP_TOKEN: 'another-server-altogether' }, `h${'0'.repeat(24)}`)]) {
    w.db.queries = 0;
    assert.equal((await w.ask('/v1/events', { token: bad })).status, 401, bad);
    assert.equal(w.db.queries, 0);
  }
});

test('a phone that cannot prove itself still gets in, as a guest', async () => {
  const w = world(), send = async (chain) => (await w.ask('/v1/join', { method: 'POST', token: null, body: { challenge: await hello(w), phone: who(5), chain } })).json.data;
  const real = readFileSync(new URL('./fixtures/attest/caiman-TEE_EC_RKP.pem', import.meta.url), 'utf8').match(/-----BEGIN CERTIFICATE-----[^-]+/g).map((c) => c.replace(/-----[A-Z ]+-----|\s/g, ''));
  for (const [chain, why] of [[undefined, 'none'], [[], 'none'], [['%%'], 'none'], [['AAAA', 'BBBB'], 'der'], [real, 'challenge']]) {
    const d = await send(chain);
    assert.deepEqual([d.kind, d.why], ['guest', why]);
  }
});

test("a proved phone: the owner's places first, only while they are open, and never more than five", async () => {
  const w = world({ env: { OWNER_UNTIL: '2026-12-31' } });
  // The proof itself is tested in attest.test.js. Here the answer is taken as given.
  const { join, hello: ask } = await import('../src/installs.js');
  const ctx = { env: w.env, db: w.db, now: () => w.time, fetch: async () => new Response('{"entries":{}}'), random: () => 0.5, prove: async () => ({ why: null, serials: ['cd34'] }) };
  const go = (n) => join(ctx, { challenge: ask(ctx).challenge, phone: who(n), chain: ['AAAA'] });
  const kinds = [];
  for (let n = 1; n <= 7; n++) kinds.push((await go(n)).kind);
  assert.deepEqual(kinds, ['owner', 'owner', 'owner', 'owner', 'owner', 'phone', 'phone']);
  assert.equal((await go(3)).kind, 'owner', 'the same phone keeps its place after a reinstall');
  w.db.all("DELETE FROM installs WHERE kind = 'owner'");
  w.time = Date.parse('2027-01-02T10:00:00+05:30');
  assert.equal((await go(8)).kind, 'phone', 'the places are closed now');
  ctx.fetch = async () => new Response('{"entries":{"ab12":{"status":"REVOKED"}}}');
  ctx.prove = async () => ({ why: null, serials: ['cd34', 'ab12'] });
  assert.deepEqual(await go(9).then((r) => [r.kind, r.why]), ['guest', 'leaked']);
});

test('a switched-off phone stays out, and a forgotten one is told to join again', async () => {
  const w = world(), pass = inside(w, 'phone');
  w.db.all('DELETE FROM installs');
  assert.equal((await w.ask('/v1/events', { token: pass })).status, 401);
  const g = (await guest(w)).json.data;
  w.db.all("UPDATE installs SET kind = 'off'");
  assert.equal((await w.ask('/v1/events', { token: g.pass })).status, 401);
  const again = await guest(w);
  assert.deepEqual([again.status, again.json.error], [403, 'off']);
});

test('no more than 300 new guests a day; those who are in stay in', async () => {
  const w = world();
  w.db.sql.exec('BEGIN');
  for (let n = 0; n < 300; n++) w.db.all("INSERT INTO installs(id, kind, made_at, made_day, seen_at) VALUES (?1, 'guest', 1, '2026-12-27', 1)", 'g' + String(n).padStart(24, '0'));
  w.db.sql.exec('COMMIT');
  assert.equal((await guest(w)).status, 429);
  w.time += 24 * HOUR;
  const r = await guest(w);
  assert.equal(r.status, 200);
  assert.equal((await guest(w)).status, 200);
});

test('the free server never takes in more phones than it can carry', async () => {
  const w = world();
  w.db.sql.exec('BEGIN');
  for (let n = 0; n < 100; n++) w.db.all("INSERT INTO installs(id, kind, made_at, made_day, seen_at) VALUES (?1, 'guest', 1, '2026-12-01', ?2)", 'g' + String(n).padStart(24, '0'), w.time - n * MINUTE);
  w.db.sql.exec('COMMIT');
  const full = await guest(w);
  assert.equal(full.status, 429);
  assert.match(full.json.message, /full at the moment/);
  // One that has not been seen for two weeks makes room, and whoever is in stays in.
  w.db.all("UPDATE installs SET seen_at = ?1 WHERE id = ?2", w.time - 15 * 24 * HOUR, 'g' + '0'.repeat(24));
  assert.equal((await guest(w)).status, 200);
  assert.equal((await guest(w)).status, 200);
  assert.equal((await guest(w, 2)).status, 429);
});

test('someone who keeps knocking is slowed down', async () => {
  const w = world(), headers = { 'cf-connecting-ip': '203.0.113.9' };
  let last;
  for (let i = 0; i < 25; i++) last = await w.ask('/v1/hello', { token: null, headers });
  assert.equal(last.status, 429);
});

test('one phone cannot use up the free live requests of all', async () => {
  const w = world({ env: { RAILCORE_KEY: 'k' }, replies: [['railcore', () => json(fixture('railcore-live'))()]] });
  const a = inside(w, 'guest', 1), b = inside(w, 'phone', 2), seen = [];
  const live = (token, n) => w.ask(`/v1/live/${12000 + n}`, { token });
  for (let n = 0; n < LIMITS.guest.asks + 1; n++) { seen.push((await live(a, n)).json.error); w.time += 5000; }
  assert.equal(seen.filter((e) => e === 'quota').length > 0, true);
  const mine = await live(a, 900);
  assert.equal(mine.status, 429);
  assert.match(mine.json.message, /This phone's share|share for today/);
  assert.equal((await w.ask('/v1/events', { token: a })).status, 200, 'alerts still arrive');
  assert.equal(w.db.one('SELECT day_asks AS n FROM installs WHERE id = ?', 'h' + '2'.padStart(24, '0')).n, 0);
  assert.ok(b);
  w.time += 24 * HOUR;
  assert.notEqual((await live(a, 901)).status, 429, 'a new day');
});

test("half of a day's requests is kept for the owner's phones", async () => {
  const w = world(), take = async (shared) => reserve(w.db, w.env, railradar, w.source('railradar'), w.time, true, shared);
  let all = 0, own = 0;
  while (all < 500 && !(await take(true))) { all++; w.time += 61_000; }
  while (own < 500 && !(await take(false))) { own++; w.time += 61_000; }
  assert.ok(all > 1, 'everybody gets some');
  assert.ok(Math.abs(all - own) <= 1, `everybody ${all}, then the owner ${own} more`);
});

test('requests per minute and per day are counted for each phone alone', async () => {
  const w = world(), a = inside(w, 'guest', 1), b = inside(w, 'guest', 2);
  for (let i = 0; i < LIMITS.guest.a; i++) assert.equal((await w.ask('/v1/events', { token: a })).status, 200);
  assert.equal((await w.ask('/v1/events', { token: a })).status, 429);
  assert.equal((await w.ask('/v1/events', { token: b })).status, 200);
  w.time += MINUTE;
  assert.equal((await w.ask('/v1/events', { token: a })).status, 200);
  w.db.all('UPDATE installs SET day_used = ?', LIMITS.guest.day);
  assert.equal((await w.ask('/v1/events', { token: a })).status, 429);
  w.time += 24 * HOUR;
  assert.equal((await w.ask('/v1/events', { token: a })).status, 200);
});

test("the owner's timetable goes to the owner's phones only, until the railway allows more", async () => {
  const w = world(), file = '[{"no":"12635","name":"VAIGAI"}]';
  assert.equal((await w.ask('/v1/timetable', { method: 'PUT', body: file })).status, 200);
  const get = async (token) => (await w.ask('/v1/timetable', { token })).json.data;
  assert.equal((await get(inside(w, 'owner', 1))).trains[0].no, '12635');
  for (const kind of ['phone', 'guest']) {
    const pass = inside(w, kind, 2);
    assert.deepEqual(await get(pass), { version: null, trains: null });
    for (const method of ['PUT', 'DELETE']) assert.equal((await w.ask('/v1/timetable', { method, token: pass, body: method === 'PUT' ? file : undefined })).status, 404);
  }
  const own = passOf(w.env, 'h' + '1'.padStart(24, '0'));
  assert.equal((await w.ask('/v1/timetable', { method: 'DELETE', token: own })).status, 404, 'a phone never changes it');
  w.env.TAG_PERMISSION = 'granted';
  assert.equal((await get(passOf(w.env, 'g' + '2'.padStart(24, '0')))).trains[0].no, '12635');
});

test('news: one message each to the owner, one single message to everybody else', async () => {
  const account = await serviceAccount();
  const w = world({ env: { FCM_SERVICE_ACCOUNT: account.json, IRCTCDEV_KEY: 'k' }, replies: [google(), ['fcm', json({ name: 'x' })], ['cancelled', json(list([row('12657')]))]] });
  const reg = async (kind, n) => (await w.ask('/v1/devices', { method: 'POST', token: inside(w, kind, n), body: { token: `push-token-of-phone-${n}-xyz` } })).json.data;
  assert.deepEqual(await reg('owner', 1), { registered: true, topic: null });
  for (let n = 2; n < 40; n++) assert.deepEqual(await reg(n % 2 ? 'phone' : 'guest', n), { registered: true, topic: 'news' });
  await w.cron(LIST); await w.cron(TICK);
  const sent = w.to('fcm.googleapis.com').map((c) => JSON.parse(c.body).message);
  assert.equal(sent.length, 2);
  assert.deepEqual(sent.map((m) => m.token ?? `topic:${m.topic}`).sort(), ['push-token-of-phone-1-xyz', 'topic:news']);
  assert.equal(w.db.written.some((v) => v.includes('push-token-of-phone-2-')), false, "nobody else's address is kept");
});

test('a test message reaches exactly the phone that asked', async () => {
  const account = await serviceAccount();
  const w = world({ env: { FCM_SERVICE_ACCOUNT: account.json }, replies: [google(), ['fcm', json({ name: 'x' })]] }), pass = inside(w, 'guest', 7);
  assert.equal((await w.ask('/v1/test-push', { method: 'POST', token: pass, body: {} })).status, 400);
  assert.equal((await w.ask('/v1/test-push', { method: 'POST', token: pass, body: { token: 'push-token-of-phone-7-xyz' } })).status, 200);
  assert.equal(JSON.parse(w.to('fcm.googleapis.com')[0].body).message.token, 'push-token-of-phone-7-xyz');
});

test('phones not seen for four months are forgotten, the owner never', async () => {
  const w = world({ at: Date.parse('2027-06-01T02:07:00+05:30') });
  for (const [kind, n] of [['owner', 1], ['phone', 2], ['guest', 3]]) inside(w, kind, n);
  w.db.all('UPDATE installs SET seen_at = ?', Date.parse('2027-01-01T00:00:00Z'));
  await w.cron(NIGHT);
  assert.deepEqual(w.db.all('SELECT kind FROM installs').map((r) => r.kind), ['owner']);
});

test('anybody may ask whether the server is up, and learns nothing else', async () => {
  const w = world({ env: KEYS }), up = () => w.ask('/v1/up', { token: null });
  let r = await up();
  assert.deepEqual([r.status, r.json.state], [503, 'down'], 'no round has gone through yet');
  assert.equal(r.headers.get('access-control-allow-origin'), '*');
  await w.cron(TICK);
  w.db.all("INSERT INTO x_accounts(id, handle, newest, last_ok) VALUES ('3300204362', 'GMSRailway', 1, ?)", w.time);
  w.db.all('UPDATE sources SET last_ok = ?', w.time);
  w.env.FCM_SERVICE_ACCOUNT = (await serviceAccount()).json; w.env.SOURCE_XPOSTS = 'on';
  w.time += 30_000; r = await up();
  assert.deepEqual([r.status, r.json.state], [200, 'ok'], JSON.stringify(r.json));
  assert.doesNotMatch(JSON.stringify(r.json), /key|token|phone|@/i);
  const before = w.db.queries;
  for (let i = 0; i < 50; i++) await up();
  assert.equal(w.db.queries, before, 'visitors cost no database work');
  w.time += 16 * MINUTE; assert.equal((await up()).json.state, 'ok');
  w.time += 5 * MINUTE; r = await up();
  assert.deepEqual([r.status, r.json.parts.clock.state], [503, 'down'], 'the clock has stopped');
  await w.cron(TICK); w.time += 3 * HOUR; await w.cron(TICK); w.time += 30_000; r = await up();
  assert.deepEqual([r.status, r.json.state, r.json.parts.posts.state], [200, 'partly', 'down'], 'posts silent for three hours');
  const broken = world(); broken.db.prepare = () => { throw new Error('D1 is away'); };
  assert.deepEqual((await broken.ask('/v1/up', { token: null })).json.parts, { database: { state: 'down', since: null } });
});

test('the PC keeps working with the password', async () => {
  const w = world();
  assert.equal((await w.ask('/v1/events', { token: TOKEN })).status, 200);
});

test("a phone's own looks are paced over the day, share answers, spare the credits that never return and leave people their part", async () => {
  const w = world({ env: { RAILCORE_KEY: 'k', IRCTCDEV_KEY: 'k' }, replies: [['railcore', (c) => json(JSON.parse(JSON.stringify(fixture('railcore-live')).replaceAll('12723', /trains\/(\d{5})/.exec(c.url)[1])))()]] });
  const a = inside(w, 'guest', 1), b = inside(w, 'guest', 2), look = (token, n = 0, auto = '?auto=1') => w.ask(`/v1/live/${12000 + n}${auto}`, { token });
  assert.equal((await look(a)).status, 200); w.time += 20 * MINUTE;
  assert.equal((await look(b)).status, 200); assert.equal(w.to('railcore').length, 1, 'what one phone got twenty minutes ago is good enough for another');
  w.time += 20 * MINUTE; await look(b); assert.equal(w.to('railcore').length, 2);
  let last; for (let n = 1; n < 90; n++) { last = await look(n % 2 ? a : b, n); w.time += 2000; if (last.status !== 200) break; }
  assert.equal(last.status, 429); assert.equal(last.json.error, 'paced', 'it is only early, nothing is used up');
  const used = w.to('railcore').length; assert.ok(used >= 2 && used < 60, String(used));
  assert.equal(w.to('irctc').length, 0, 'credits that never come back are for people');
  assert.equal((await look(a, 500, '')).status, 200, 'a person may still ask');
  w.time += 5 * HOUR; assert.equal((await look(a, 600)).status, 200, 'and later in the day it looks again');
  w.db.all("UPDATE sources SET month_used = 500 WHERE id = 'railcore'"); w.env.IRCTCDEV_KEY = '';
  const none = await look(a, 700); assert.equal(none.json.error, 'quota', 'now it really is used up'); assert.match(none.json.message, /given all they give/);
});

test('at the end of a month what is left is given out, because it would be lost', async () => {
  const { allowance, paced } = await import('../src/quota.js'), s = { id: 'x', quota: { minute: 60, month: 500 } }, at = (d) => Date.parse(`2026-12-${d}T18:00:00+05:30`);
  const first = paced(allowance({}, s, {}, at('01')), at('01')), end = paced(allowance({}, s, { month_key: '2026-12-01', month_used: 245, day_key: '2026-12-30', day_used: 0, day_user: 0 }, at('30')), at('30'));
  assert.ok(first >= 10 && first <= 30, String(first)); assert.ok(end >= 100, String(end));
});

test('the platform of a journey is asked only from services that say "announced"', async () => {
  const board = (c) => json(fixture('railcore-board'))(c);
  const w = world({ env: { RAILCORE_KEY: 'k', RAILRADAR_KEY: 'k', IRCTCDEV_KEY: 'k' }, replies: [['railcore', board]] }), a = inside(w, 'guest', 1), b = inside(w, 'guest', 2), look = (token) => w.ask('/v1/board/NDLS?track=1', { token });
  const r = await look(a); assert.equal(r.status, 200); assert.equal(r.json.source.id, 'railcore'); assert.ok(r.json.data.rows.some((x) => x.platformConfirmed));
  w.time += MINUTE; await look(b); assert.equal(w.to('railcore').length, 1, 'two phones at one station share an answer');
  w.time += 5 * MINUTE; await look(b); assert.equal(w.to('railcore').length, 2, 'but never an old one');
  w.db.all("UPDATE sources SET month_used = 500 WHERE id = 'railcore'"); w.time += 5 * MINUTE; assert.notEqual((await look(a)).status, 200);
  assert.equal(w.to('railradar').length, 0, 'RailRadar knows only the usual platform'); assert.equal(w.to('irctc').length, 0, 'credits that never come back are not for everybody');
  await look(TOKEN); assert.ok(w.to('irctc').length > 0, 'the owner may use them');
});
