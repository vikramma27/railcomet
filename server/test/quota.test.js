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

test('a service that says its month is spent is left alone until the month ends', async () => {
  const w = world({ env: rr, replies: [['railradar', json({ success: false, error: { code: 'TOO_MANY_REQUESTS' } }, 429, { 'x-ratelimit-remaining-month': '0' })]] });
  await w.ask('/v1/coach/12952');
  w.time += 3 * DAY;
  assert.match((await w.ask('/v1/coach/12952')).json.message, /this month are used up/);
  assert.equal(w.calls.length, 1);
  w.time = Date.parse('2027-01-01T00:01:00+05:30');
  w.replies = [['railradar', json(fixture('railradar-coach'))]];
  assert.equal((await w.ask('/v1/coach/12952')).status, 200);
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
