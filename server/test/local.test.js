import assert from 'node:assert/strict';
import { test } from 'node:test';
import { CRONS } from '../src/cron.js';
import { LISTS } from '../src/local.js';
import { DAY, HOUR } from '../src/time.js';
import { json, KEYS, world } from './kit.js';

/** Late in a month nothing has been used in, so forty questions fit into a day or two. */
const START = Date.parse('2027-01-29T11:37:00+05:30');
/** A pretend list from RailRadar: made-up local trains and one express between any two stations. */
const between = (n = 4) => ({ url }) => {
  const [, from, to] = /between\/(\w+)\/(\w+)/.exec(url);
  const one = (number, dep, arr) => ({ train: { number, name: 'Made up', type: 'SUB', runDays: ['mon', 'tue'] }, from: { code: from, departure: dep, day: 1 }, to: { code: to, arrival: arr, day: 1 }, duration: 50 });
  const trains = [...Array(n)].map((_, i) => one(`4099${i}`, `1${i}:00`, `1${i}:50`)).concat(one('12999', '09:00', '09:50'));
  return new Response(JSON.stringify({ success: true, data: { from: { code: from }, to: { code: to }, count: trains.length, trains } }));
};
const start = (replies) => { const w = world({ env: KEYS, at: START, replies }); return w; };
const fill = async (w) => { for (let i = 0; i < 60 && (await w.ask('/v1/local', { method: 'POST' })).json.data.left; i++) w.time += 30 * 60_000; };

test('the local timetable is collected by itself, a few lists an hour, and handed out ready made', async () => {
  const w = start([['railradar', between()]]);
  assert.deepEqual((await w.ask('/v1/local')).json.data, { version: null, pairs: null }, 'nothing there yet');
  await w.cron(CRONS.hour);
  assert.equal(w.to('/trains/between/').length, 3);
  await fill(w);
  const got = (await w.ask('/v1/local')).json.data;
  assert.equal(got.pairs.length, LISTS.length);
  const p = got.pairs.find((x) => x.from === 'MSB' && x.to === 'TBM' && !x.sunday);
  assert.deepEqual(p.source, { id: 'railradar', name: 'RailRadar', label: 'third_party' });
  assert.match(p.at, /^2027-01-(29|30)T/);
  assert.deepEqual(p.trains.map((t) => t.no), ['40990', '40991', '40992', '40993'], 'the express is left out');
  assert.deepEqual(Object.keys(p.trains[0]), ['no', 'dep', 'arr', 'days']);
  const days = new Set(w.to('/trains/between/').map((c) => new URL(c.url).searchParams.get('date')));
  assert.deepEqual([...days].sort(), ['2027-01-31', '2027-02-03'], 'a Sunday and a Wednesday, never today');
  assert.deepEqual((await w.ask(`/v1/local?have=${got.version}`)).json.data, { version: got.version, pairs: null }, 'not sent twice');
});

test('old lists are asked again one at a time, and only while people have questions left', async () => {
  const w = start([['railradar', between()]]);
  await fill(w);
  const n = w.to('/trains/between/').length;
  assert.equal(n, LISTS.length);
  w.time += 2 * HOUR; await w.cron(CRONS.hour);
  assert.equal(w.to('/trains/between/').length, n, 'nothing is old');
  w.time = START + 14 * DAY; await w.cron(CRONS.hour);
  assert.equal(w.to('/trains/between/').length, n + 1);
  w.db.sql.exec("UPDATE sources SET day_key='2027-02-12', day_used=400, day_user=400, month_key='2027-02-01', month_used=400 WHERE id='railradar'");
  w.time += HOUR; await w.cron(CRONS.hour);
  assert.equal(w.to('/trains/between/').length, n + 1, 'the last questions belong to the people');
});

test('a service in trouble is left alone for six hours, and never costs one-off credits', async () => {
  const w = start([['railradar', json({ oops: 1 })]]);
  await w.cron(CRONS.hour); const n = w.calls.length;
  assert.equal(n, 1);
  w.time += HOUR; await w.cron(CRONS.hour);
  assert.equal(w.calls.length, n);
  w.time += 6 * HOUR; await w.cron(CRONS.hour);
  assert.ok(w.calls.length > n);
  assert.equal(w.to('irctc.dev').length, 0);
});

test('half a list never replaces a whole one, until a month has passed', async () => {
  const w = start([['railradar', between(8)]]);
  await fill(w);
  const size = async () => Math.min(...(await w.ask('/v1/local')).json.data.pairs.map((p) => p.trains.length));
  w.replies = [['railradar', between(2)]];
  w.time = START + 14 * DAY; await w.cron(CRONS.hour);
  assert.equal(await size(), 8);
  w.time = START + 32 * DAY; await w.cron(CRONS.hour);
  assert.equal(await size(), 2);
});

test('any phone may read it and only the PC may start it', async () => {
  const w = start([['railradar', between()]]);
  assert.equal((await w.ask('/v1/local', { token: 'wrong' })).status, 401);
  assert.equal((await w.ask('/v1/local', { token: null, method: 'POST' })).status, 401);
});
