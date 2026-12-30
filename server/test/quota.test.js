import assert from 'node:assert/strict';
import { test } from 'node:test';
import { DAY, HOUR, MINUTE } from '../src/time.js';
import { dead, fixture, json, KEYS, T0, world } from './kit.js';

const FIRST = Date.parse('2027-01-01T06:00:00+05:30');
const rc = { RAILCORE_KEY: 'k' }, rr = { RAILRADAR_KEY: 'k' }, ir = { IRCTCDEV_KEY: 'k' };
const railcore = () => ['railcore', json(fixture('railcore-coach'))];
const set = (w, id, cols) => w.db.sql.exec(`UPDATE sources SET ${Object.entries(cols).map(([k, v]) => `${k}=${typeof v === 'string' ? `'${v}'` : v}`).join(',')} WHERE id='${id}'`);
const fresh = (w) => w.db.sql.exec('DELETE FROM cache');

test('a call is counted before it is made', async () => {
  const w = world({ env: rr, replies: [['railradar', () => { assert.equal(w.source('railradar').month_used, 1); return json(fixture('railradar-coach'))(); }]] });
  await w.ask('/v1/coach/12952');
  assert.equal(w.calls.length, 1);
});

test('two requests at once cannot both take the last one', async () => {
  const w = world({ env: rr, at: FIRST, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(w, 'railradar', { month_key: '2027-01-01', month_used: 499, day_key: '2026-12-31' });
  w.env.SOURCE_RAILRADAR = 'on';
  // Without pacing in the way: the automatic share is what is left here.
  const { reserve } = await import('../src/quota.js');
  const { railradar } = await import('../src/sources/index.js');
  const row = w.source('railradar');
  const both = await Promise.all([reserve(w.db, w.env, railradar, row, FIRST, false), reserve(w.db, w.env, railradar, row, FIRST, false)]);
  assert.equal(both.filter((r) => r === null).length, 1);
  assert.equal(both.find((r) => r !== null).scope, 'month');
  assert.equal(w.source('railradar').month_used, 500);
});

test('the month runs out in plain words, and starts again on its first day', async () => {
  const w = world({ env: rr, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(w, 'railradar', { month_key: '2026-12-01', month_used: 500 });
  const r = await w.ask('/v1/coach/12952');
  assert.equal(r.status, 429);
  assert.equal(r.json.error, 'quota');
  assert.equal(r.json.message, "RailRadar's free requests for this month are used up until 1 Jan 2027.");
  assert.equal(w.calls.length, 0);
  const h = await w.health('railradar');
  assert.equal(h.state, 'quota');
  assert.deepEqual([h.quota.used, h.quota.limit, h.quota.resetAt], [500, 500, '2027-01-01T00:00:00+05:30']);
  w.time = Date.parse('2026-12-31T23:59:59+05:30');
  assert.equal((await w.ask('/v1/coach/12952')).status, 429);
  w.time = Date.parse('2027-01-01T00:00:00+05:30');
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
  assert.equal(w.source('railradar').month_used, 1);
});

test('the month can start on the sign-up day', async () => {
  const w = world({ env: { ...rr, RAILRADAR_MONTH_START: '27' }, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(w, 'railradar', { month_key: '2026-11-27', month_used: 500 });
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
  assert.equal((await w.health('railradar')).quota.resetAt, '2027-01-27T00:00:00+05:30');
});

test("RailCore's day limit ends at midnight in India", async () => {
  const w = world({ env: rc, at: Date.parse('2026-12-27T23:59:00+05:30'), replies: [railcore()] });
  set(w, 'railcore', { day_key: '2026-12-27', day_used: 100, day_user: 100, month_key: '2026-12-01', month_used: 100 });
  const r = await w.ask('/v1/coach/12656');
  assert.match(r.json.message, /share for today is used up; it opens again at midnight/);
  assert.equal((await w.health('railcore')).state, 'quota');
  w.time += MINUTE;
  assert.equal((await w.ask('/v1/coach/12656')).status, 200);
});

test('the per-minute limit holds', async () => {
  const w = world({ env: rr, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(w, 'railradar', { min_key: Math.floor(T0 / MINUTE), min_used: 30 });
  assert.match((await w.ask('/v1/coach/12952')).json.message, /too often this minute/);
  w.time += MINUTE;
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
});

test('pacing: greedy phones never use up the month, and the eight daily sweeps always run', async () => {
  const { allowance, reserve } = await import('../src/quota.js');
  const { railradar } = await import('../src/sources/index.js');
  const w = world({ env: rr, at: FIRST });
  let least = 1e9, most = 0;
  for (let d = 0; d < 31; d++) {
    const now = FIRST + d * DAY;
    let mine = 0;
    for (let i = 0; i < 60; i++) if (await reserve(w.db, w.env, railradar, w.source('railradar'), now + i * MINUTE, true) === null) mine++;
    for (let i = 0; i < 8; i++) assert.equal(await reserve(w.db, w.env, railradar, w.source('railradar'), now + (2 + i) * HOUR, false), null, `sweep ${i} on day ${d + 1}`);
    least = Math.min(least, mine); most = Math.max(most, mine);
  }
  const used = w.source('railradar').month_used;
  assert.ok(used <= 500, `${used} used`);
  assert.ok(used > 480, `${used} used: the allowance is not wasted either`);
  assert.ok(least >= 1, `some requests on every day (least ${least})`);
  assert.ok(most <= 17, `no day takes too much (most ${most})`);
  assert.equal(allowance(w.env, railradar, w.source('railradar'), FIRST + 31 * DAY).monthUsed, 0);
});

test("the service's own count wins when it is higher than ours", async () => {
  const w = world({ env: rr, replies: [['railradar', json(fixture('railradar-coach'), 200, { 'x-ratelimit-remaining-month': '120' })]] });
  await w.ask('/v1/coach/12952');
  assert.equal(w.source('railradar').month_used, 380);
  const v = world({ env: rc, replies: [['railcore', json(fixture('railcore-coach'), 200, { 'x-railcore-credits-remaining': '300', 'x-railcore-ratelimit-day-remaining': '60' })]] });
  await v.ask('/v1/coach/12656');
  assert.deepEqual([v.source('railcore').month_used, v.source('railcore').day_used], [200, 40]);
});

test('failed requests cost nothing at RailCore, and do cost at RailRadar', async () => {
  const a = world({ env: rc, replies: [['railcore', json({}, 503)]] });
  await a.ask('/v1/coach/12656');
  assert.deepEqual([a.source('railcore').month_used, a.source('railcore').day_user], [0, 0]);
  const b = world({ env: rr, replies: [['railradar', json({}, 503)]] });
  await b.ask('/v1/coach/12952');
  assert.equal(b.source('railradar').month_used, 1);
});

test('irctc.dev credits: the list stops early enough to leave some for people', async () => {
  const w = world({ env: ir, replies: [['irctc.dev', json(fixture('irctcdev-fare'))]] });
  set(w, 'irctcdev', { month_key: 'total', month_used: 9500 });
  await w.cron('*/15 * * * *');
  assert.equal(w.calls.length, 0);
  assert.equal((await w.ask('/v1/fare?train=12558&from=ANVT&to=NKE&class=SL')).status, 200);
  set(w, 'irctcdev', { month_used: 10000 });
  assert.match((await w.ask('/v1/fare?train=12558&from=ANVT&to=NKE&class=SL')).json.message, /free credits are used up/);
  assert.equal((await w.health('irctcdev')).state, 'quota');
  w.env.IRCTCDEV_CREDITS = '110000';
  assert.equal((await w.ask('/v1/fare?train=12558&from=ANVT&to=NKE&class=SL')).status, 200);
});

test('a service whose month is spent is asked only every six hours whether it has begun again', async () => {
  const w = world({ env: rr, replies: [['railradar', json({ success: false, error: { code: 'TOO_MANY_REQUESTS' } }, 429, { 'x-ratelimit-remaining-month': '0' })]] });
  await w.ask('/v1/coach/12952');
  assert.equal(w.source('railradar').month_used, 500);
  w.time += 5 * HOUR;
  assert.match((await w.ask('/v1/coach/12952')).json.message, /this month are used up/);
  assert.equal((await w.health('railradar')).state, 'quota');
  assert.equal(w.calls.length, 1, 'left alone');
  w.time += 2 * HOUR;
  await Promise.all([w.ask('/v1/coach/12952'), w.ask('/v1/coach/12953')]);
  assert.equal(w.calls.length, 2, 'one question finds out, not two');
  // Its month begins on another day than ours. The next look finds it open, long before the first of January.
  w.time += 7 * HOUR;
  w.replies = [['railradar', json(fixture('railradar-coach'), 200, { 'x-ratelimit-remaining-month': '499' })]];
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
  assert.equal(w.source('railradar').month_used, 1);
  assert.equal((await w.health('railradar')).state, 'ok');
});

test('a month that began again without a word is noticed from the count in the answer, and from a success alone', async () => {
  const w = world({ env: rr, replies: [['railradar', json(fixture('railradar-coach'), 200, { 'x-ratelimit-remaining-month': '490' })]] });
  set(w, 'railradar', { month_key: '2026-12-01', month_used: 300 });
  await w.ask('/v1/coach/12952');
  assert.equal(w.source('railradar').month_used, 10);
  set(w, 'railradar', { month_used: 22 }); fresh(w);
  await w.ask('/v1/coach/12952');
  assert.equal(w.source('railradar').month_used, 23, 'a few fewer are only answers that crossed');
  const v = world({ env: rr, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(v, 'railradar', { month_key: '2026-12-01', month_used: 500, last_try: T0 - 7 * HOUR });
  assert.equal((await v.ask('/v1/coach/12952')).status, 200);
  assert.equal(v.source('railradar').month_used, 1);
});

test('a journey about to start is still answered when the share of the day is gone, and borrows only so much', async () => {
  const w = world({ env: rr, at: FIRST, replies: [['railradar', json(fixture('railradar-coach'))]] });
  set(w, 'railradar', { month_key: '2027-01-01', month_used: 20, day_key: '2027-01-01', day_used: 20, day_user: 20 });
  assert.equal((await w.ask('/v1/coach/12952')).status, 429);
  assert.equal((await w.ask('/v1/coach/12952?near=1')).status, 200);
  fresh(w);
  assert.equal((await w.ask('/v1/coach/12952?auto=1&near=1')).status, 200, "the app's own look counts as much then");
  // 500 less eight looks of the server and one question for each of the other thirty days.
  set(w, 'railradar', { month_used: 222, day_used: 222, day_user: 222, min_used: 0 }); fresh(w);
  assert.equal((await w.ask('/v1/coach/12952?near=1')).status, 429, 'the rest of the month keeps its part');
});

test("little left for many days: the server's own looks step back before people go without", async () => {
  const { allowance } = await import('../src/quota.js'), { railradar } = await import('../src/sources/index.js');
  const at = Date.parse('2026-12-31T06:00:00+05:30'), of = (used) => allowance({ RAILRADAR_MONTH_START: '27' }, railradar, { month_key: '2026-12-27', month_used: used }, at);
  assert.deepEqual([0, 200, 264, 400, 480].map((n) => of(n).auto), [8, 8, 4, 2, 2]);
  assert.ok(of(264).userDayLimit >= 8, `${of(264).userDayLimit} for people`);
  assert.equal(of(264).resetAt, Date.parse('2027-01-27T00:00:00+05:30'));
  const w = world({ env: { ...rr, RAILRADAR_MONTH_START: '27' }, replies: [['railradar', json({}, 503)]] }); let n = 0;
  for (let h = 0; h < 24; h++) { w.time = Date.parse('2026-12-31T00:07:00+05:30') + h * HOUR; set(w, 'railradar', { month_key: '2026-12-27', month_used: 264, open_until: 0, fails: 0 }); const was = w.to('railradar').length; await w.cron('37 * * * *'); n += w.to('railradar').length - was; }
  assert.equal(n, 4);
});

test('Retry-After is obeyed', async () => {
  const w = world({ env: rc, replies: [['railcore', json({}, 503, { 'retry-after': '600' })]] });
  await w.ask('/v1/coach/12656');
  w.time += 9 * MINUTE;
  await w.ask('/v1/coach/12656');
  assert.equal(w.calls.length, 1);
  w.time += 2 * MINUTE;
  await w.ask('/v1/coach/12656');
  assert.equal(w.calls.length, 2);
});

test('breaker: three failures, then growing pauses, then a clean slate', async () => {
  const w = world({ env: rc, replies: [['railcore', dead()]] });
  for (let i = 0; i < 3; i++) await w.ask('/v1/coach/12656');
  assert.equal(w.calls.length, 3);
  const r = await w.ask('/v1/coach/12656');
  assert.equal(w.calls.length, 3, 'resting');
  assert.equal(r.json.error, 'down');
  const pauses = [];
  for (let i = 0; i < 9; i++) {
    const until = w.source('railcore').open_until;
    pauses.push((until - w.time) / MINUTE);
    w.time = until - 1; await w.ask('/v1/coach/12656');
    const n = w.calls.length;
    w.time = until; await w.ask('/v1/coach/12656');
    assert.equal(w.calls.length, n + 1);
  }
  assert.deepEqual(pauses.map(Math.round), [1, 2, 4, 8, 16, 32, 60, 60, 60]);
  w.random = 0; w.time = w.source('railcore').open_until; await w.ask('/v1/coach/12656');
  assert.equal((w.source('railcore').open_until - w.time) / MINUTE, 45, 'chance shifts the pause by up to a quarter');
  w.replies = [railcore()];
  w.time = w.source('railcore').open_until;
  assert.equal((await w.ask('/v1/coach/12656')).status, 200);
  assert.deepEqual([w.source('railcore').fails, w.source('railcore').open_until], [0, 0]);
});

test('a refused key is not tried again for six hours, but a new key is tried at once', async () => {
  const w = world({ env: rr, replies: [['railradar', json({ success: false, error: { code: 'UNAUTHORIZED' } }, 401)]] });
  await w.ask('/v1/coach/12952');
  w.time += 5 * HOUR;
  assert.match((await w.ask('/v1/coach/12952')).json.message, /your key needs attention/);
  assert.equal(w.calls.length, 1);
  w.env.RAILRADAR_KEY = 'a-new-key';
  w.replies = [['railradar', json(fixture('railradar-coach'))]];
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
  assert.equal((await w.health('railradar')).state, 'ok');
  assert.ok(KEYS);
  fresh(w);
});

test('the free checks are added up by kind', async () => {
  const w = world({ env: { ...rc, ...rr, ...ir } }), day = '2026-12-27';
  set(w, 'railcore', { month_key: day, month_used: 40 }); set(w, 'railradar', { month_key: day, month_used: 33 }); set(w, 'irctcdev', { month_key: 'total', month_used: 300 });
  w.env.RAILCORE_MONTH_START = w.env.RAILRADAR_MONTH_START = '27';
  const all = (await w.ask('/v1/health')).json.data.checks, by = Object.fromEntries(all.map((c) => [c.id, c]));
  assert.deepEqual(all.map((c) => c.id), ['pnr', 'live', 'board', 'seats', 'times', 'alerts', 'sky'], 'no key for live traffic, so it is not promised');
  assert.deepEqual([by.live.used, by.live.limit, by.live.once, by.live.ready], [73, 1000, 0, true]);
  assert.match(by.live.resetAt, /^2027-01-27T00:00/);
  assert.deepEqual([by.board.used, by.board.limit, by.board.once], [373, 11000, 10000]);
  assert.deepEqual([by.pnr.used, by.pnr.limit, by.pnr.once, by.pnr.resetAt], [300, 10000, 10000, null]);
  assert.deepEqual([by.alerts.used, by.alerts.limit], [333, 9000], 'the last credits are kept for people');
  assert.equal(by.sky.daily, true);
});

test('a kind says when it opens again', async () => {
  const w = world({ env: { ...rc, ...rr, RAILCORE_MONTH_START: '27', RAILRADAR_MONTH_START: '27' } });
  for (const id of ['railcore', 'railradar']) set(w, id, { month_key: '2026-12-27', month_used: 500 });
  const live = (await w.ask('/v1/health')).json.data.checks.find((c) => c.id === 'live');
  assert.deepEqual([live.used, live.limit, live.ready], [1000, 1000, false]);
  assert.match(live.opensAt, /^2027-01-27T00:00/);
});

test('the service with far more left is asked first', async () => {
  const w = world({ env: { ...rc, ...rr }, replies: [['railradar', json(fixture('railradar-coach'))], railcore()] });
  set(w, 'railcore', { month_key: '2026-12-01', month_used: 485 });
  const r = (await w.ask('/v1/coach/12952')).json;
  assert.match(r.source.id, /railradar/);
});
