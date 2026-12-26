// What counts as news, and above all what does not.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MOST } from '../src/events.js';
import { DAY, MINUTE } from '../src/time.js';
import { fixture, html, json, KEYS, list, row, slow, world } from './kit.js';

const LIST = '*/15 * * * *', HOUR = '37 * * * *';
const irctc = (at) => world({ env: { IRCTCDEV_KEY: KEYS.IRCTCDEV_KEY }, ...(at ? { at } : {}) });
const both = () => world({ env: { IRCTCDEV_KEY: KEYS.IRCTCDEV_KEY, RAILRADAR_KEY: KEYS.RAILRADAR_KEY } });
/** The next quarter-hour check finds this. */
async function check(w, body, times = 1) {
  const asked = w.calls.length;
  for (let i = 0; i < times; i++) {
    w.replies = [['cancelled', typeof body === 'function' ? body : json(body)]];
    w.time += 15 * MINUTE;
    await w.cron(LIST);
  }
  assert.ok(w.calls.length > asked, 'the list was really asked for');
}
/** RailRadar's look at 13:07. */
async function look(w, trains, more = {}) {
  w.replies = [['exceptions', json({ success: true, data: { summary: { total: trains.length }, trains, ...more } })]];
  const asked = w.calls.length;
  await w.cron(HOUR);
  assert.equal(w.calls.length, asked + 1);
}
const rr = (trainNumber, startDate, ...exceptions) => ({ trainNumber, trainName: 'Test Express', startDate, exceptions });
const CANCEL = { type: 'CANCELLED', message: 'Cancelled.' };
const partly = (a, b) => ({ type: 'PARTIALLY_CANCELLED', message: 'Partly.', partiallyCancelled: { cancelledFrom: { code: a }, cancelledTo: { code: b } } });
const filler = Array.from({ length: 30 }, (_, i) => row(String(11000 + i)));

test('a cancelled train becomes one event in the shape the contract gives', async () => {
  const w = irctc();
  await check(w, list([row('12657', { name: 'BENGALURU MAIL' })]));
  const [e, ...rest] = await w.events();
  assert.equal(rest.length, 0);
  assert.match(e.id, /^[0-9a-f]{64}$/);
  assert.deepEqual({ ...e, id: null }, {
    id: null, kind: 'cancelled', trainNo: '12657', trainName: 'BENGALURU MAIL', dates: ['2026-12-27'], from: null, to: null, skips: [], delayMin: null, newTime: null,
    text: '12657 BENGALURU MAIL is cancelled on 27 Dec 2026.', original: 'CANCELLED, start date 27-12-2026',
    source: { id: 'irctcdev', name: 'irctc.dev', label: 'third_party', url: 'https://irctc.dev' }, otherSources: [], publishedAt: null,
    fetchedAt: '2026-12-27T10:15:00+05:30', replaces: null, parsed: true,
  });
});

test('the same list again is not news, and is not even parsed', async () => {
  const w = irctc();
  await check(w, list([row('12657'), row('16127')]));
  const writes = w.db.written.length;
  const parse = JSON.parse;
  let parsed = 0;
  JSON.parse = (t, ...a) => { if (String(t).includes('"trains"')) parsed++; return parse(t, ...a); };
  try { await check(w, list([row('12657'), row('16127')]), 3); } finally { JSON.parse = parse; }
  assert.equal(parsed, 0);
  assert.equal((await w.events()).length, 2);
  assert.ok(w.db.written.length - writes < 90, 'and next to nothing is written');
  assert.equal((await w.health('irctcdev')).state, 'ok');
});

test('an id stays the same whoever asks and however often', async () => {
  const ids = [];
  for (let i = 0; i < 2; i++) { const w = irctc(); await check(w, list([row('12657')])); ids.push((await w.events())[0].id); }
  assert.equal(ids[0], ids[1]);
});

test('the feed goes on from the cursor, oldest first, 200 at a time', async () => {
  const w = irctc();
  await check(w, list(Array.from({ length: 250 }, (_, i) => row(String(16000 + i)))));
  const a = (await w.ask('/v1/events?since=0')).json.data;
  assert.equal(a.events.length, 200);
  const b = (await w.ask(`/v1/events?since=${a.cursor}`)).json.data;
  assert.equal(b.events.length, 50);
  const c = (await w.ask(`/v1/events?since=${b.cursor}`)).json.data;
  assert.deepEqual([c.events.length, c.cursor], [0, b.cursor]);
  assert.equal(new Set([...a.events, ...b.events].map((e) => e.id)).size, 250);
  assert.equal((await w.ask('/v1/events?since=999999')).json.data.events.length, 200, 'a cursor from an older database starts over');
});

test('a phone asking for the first time gets only what still matters', async () => {
  const w = irctc();
  await check(w, list([row('12657'), row('16127', { part: ['TPJ', 'MDU'] })]));
  await check(w, list([row('12657'), row('16127', { part: ['DG', 'MDU'] })]));
  assert.equal((await w.events()).length, 3);
  const first = (await w.ask('/v1/events')).json.data;
  assert.deepEqual(first.events.map((e) => [e.trainNo, e.from]), [['12657', null], ['16127', 'DG']]);
  w.time += 3 * DAY;
  assert.equal((await w.ask('/v1/events')).json.data.events.length, 0);
});

test('a changed fact replaces the one before it', async () => {
  const w = irctc();
  await check(w, list([row('16127', { part: ['TPJ', 'MDU'] })]));
  await check(w, list([row('16127', { part: ['DG', 'MDU'] })]));
  await check(w, list([row('16127')]));
  const [a, b, c] = await w.events();
  assert.deepEqual([a.kind, b.kind, c.kind], ['partly_cancelled', 'partly_cancelled', 'cancelled']);
  assert.deepEqual([a.replaces, b.replaces, c.replaces], [null, a.id, b.id]);
  assert.equal(new Set([a.id, b.id, c.id]).size, 3);
  assert.equal(a.text, '16127 TEST EXP will not run between TPJ and MDU on 27 Dec 2026.');
  assert.deepEqual(w.db.all('SELECT active FROM events ORDER BY seq').map((r) => r.active), [0, 0, 1]);
});

test('back to an earlier version: the phone hears of it again', async () => {
  const w = irctc();
  const A = [row('16127', { part: ['TPJ', 'MDU'] })], B = [row('16127', { part: ['DG', 'MDU'] })];
  await check(w, list(A)); await check(w, list(B)); await check(w, list(A));
  const e = await w.events();
  assert.equal(e.length, 3);
  assert.deepEqual([e[2].from, e[2].replaces], ['TPJ', e[1].id]);
});

test('restored only after two good full lists in a row without the train', async () => {
  const w = irctc();
  await check(w, list([row('12657'), ...filler]));
  await check(w, list(filler));
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0, 'once proves nothing');
  await check(w, list(filler));
  const back = (await w.events()).filter((e) => e.kind === 'restored');
  assert.equal(back.length, 1);
  assert.equal(back[0].replaces, (await w.events()).find((e) => e.trainNo === '12657').id);
  assert.equal(back[0].text.startsWith('12657'), true);
  await check(w, list(filler), 3);
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 1, 'and only once');
  await check(w, list([row('12657'), ...filler]));
  const last = (await w.events()).at(-1);
  assert.deepEqual([last.kind, last.replaces], ['cancelled', back[0].id], 'cancelled again after all');
});

test('one missing look in between starts the count again', async () => {
  const w = irctc();
  await check(w, list([row('12657'), ...filler]));
  await check(w, list(filler));
  await check(w, list([row('12657'), ...filler]));
  await check(w, list(filler));
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0);
});

const NOT_PROOF = {
  'an empty list': json(list([])),
  'an error page': html(200),
  'a server error': json({ success: false }, 500),
  'a refusal': json({ success: false }, 401),
  'too many requests': json({ success: false }, 429),
  silence: slow(),
  'half a list': json(list(filler, { total: 80 })),
  'an archived list': json(list(filler, { archived: true })),
  "yesterday's list": json(list(filler.map((r) => ({ ...r, startDate: '26-12-2026' })), { date: '2026-12-26' })),
  'most of the list gone at once': json(list(filler.slice(0, 12))),
  'an unexpected shape': json({ success: true, trains: 'none' }),
};
for (const [name, reply] of Object.entries(NOT_PROOF)) {
  test(`never "restored" because of ${name}`, async () => {
    const w = irctc();
    await check(w, list([row('12657'), ...filler]));
    await check(w, reply, 6);
    assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0);
    assert.equal(w.db.one('SELECT COUNT(*) AS n FROM events WHERE active=0').n, 0);
  });
}

test('not "restored" while another source still lists the train', async () => {
  const w = both();
  w.time = Date.parse('2026-12-27T13:07:00+05:30');
  await look(w, [rr('12657', '2026-12-27', CANCEL)]);
  await check(w, list([row('12657'), ...filler]));
  await check(w, list(filler), 4);
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0);
});

test('not "restored" while an official notice of the same train stands', async () => {
  const w = irctc();
  await check(w, list([row('12657'), ...filler]));
  w.db.sql.exec("UPDATE events SET rank = 3 WHERE slot LIKE '12657%'");
  await check(w, list(filler), 4);
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0);
});

test('what only an archived list ever said is not announced as "restored"', async () => {
  const w = irctc();
  await check(w, list([row('12657'), ...filler], { archived: true }));
  await check(w, list(filler), 4);
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0);
});

test("an archived list does not argue with another source's news", async () => {
  const w = both();
  w.time = Date.parse('2026-12-27T13:07:00+05:30');
  await look(w, [rr('12657', '2026-12-27', CANCEL)]);
  await check(w, list([row('12657', { part: ['MAS', 'AJJ'] })], { archived: true }));
  assert.deepEqual((await w.events()).map((e) => e.kind), ['cancelled']);
});

test("today's list proves nothing about another day's train", async () => {
  const w = irctc();
  await check(w, list([row('12657', { date: '28-12-2026' }), ...filler]));
  await check(w, list(filler), 4);
  assert.deepEqual((await w.events()).filter((e) => e.kind === 'restored'), []);
  const v = irctc(), tomorrow = filler.map((r) => ({ ...r, startDate: '28-12-2026' }));
  await check(v, list([row('12657', { date: '28-12-2026' }), ...tomorrow], { date: '2026-12-28' }));
  await check(v, list(tomorrow, { date: '2026-12-28' }), 4);
  assert.deepEqual((await v.events()).filter((e) => e.kind === 'restored'), [], 'nor does a list made out for tomorrow');
});

test('days that are over are forgotten, so the memory of a list does not grow', async () => {
  const w = irctc();
  await check(w, list([row('12657'), ...filler]));
  w.time += DAY;
  await check(w, list([row('16127', { date: '28-12-2026' })], { date: '2026-12-28' }));
  assert.equal(w.db.one("SELECT items FROM lists WHERE source='irctcdev'").items.split('\n').length, 1);
});

test("a train leaving RailRadar's list is never good news", async () => {
  const w = both();
  w.time = Date.parse('2026-12-27T06:07:00+05:30');
  await look(w, [rr('12657', '2026-12-27', CANCEL), rr('16127', '2026-12-27', CANCEL)]);
  for (const h of ['08', '10', '13', '16']) { w.time = Date.parse(`2026-12-27T${h}:07:00+05:30`); await look(w, [rr('16127', '2026-12-27', CANCEL)]); }
  assert.deepEqual((await w.events()).map((e) => e.kind), ['cancelled', 'cancelled']);
});

test('two sources, one fact: one event, both named', async () => {
  const w = both();
  await check(w, list([row('12657')]));
  w.time = Date.parse('2026-12-27T13:07:00+05:30');
  await look(w, [rr('12657', '2026-12-27', CANCEL)]);
  const e = await w.events();
  assert.equal(e.length, 1);
  assert.deepEqual([e[0].source.id, e[0].otherSources.map((s) => s.id)], ['irctcdev', ['railradar']]);
});

test('a vaguer report of the same thing is not a correction', async () => {
  const w = both();
  await check(w, list([row('16127', { part: ['TPJ', 'MDU'] })]));
  w.time = Date.parse('2026-12-27T13:07:00+05:30');
  const vague = { type: 'PARTIALLY_CANCELLED', message: 'Partly.', partiallyCancelled: { cancelledFrom: null, cancelledTo: null } };
  await look(w, [rr('16127', '2026-12-27', vague)]);
  assert.equal((await w.events()).length, 1);
});

test('an archived list is only ever unconfirmed, and never talks over better news', async () => {
  const w = irctc();
  await check(w, list([row('12657')], { archived: true }));
  const [a] = await w.events();
  assert.equal(a.source.label, 'unconfirmed');
  await check(w, list([row('12657')]));
  const e = await w.events();
  assert.equal(e.length, 1, 'the same fact, now with a better standing, takes the place of the first');
  assert.equal(e[0].source.label, 'third_party');
  await check(w, list([row('12657', { part: ['MAS', 'AJJ'] })], { archived: true }));
  assert.equal((await w.events()).length, 1);
  assert.equal((await w.events())[0].kind, 'cancelled');
});

test('the docs example, an archived list with three-week-old stamps, gives unconfirmed events only', async () => {
  const w = irctc(Date.parse('2026-10-23T18:00:00+05:30'));
  await check(w, fixture('irctcdev-cancelled'));
  const e = await w.events();
  assert.deepEqual(e.map((x) => [x.trainNo, x.kind, x.from, x.to, x.source.label]), [
    ['11002', 'partly_cancelled', 'DR', 'CSMT', 'unconfirmed'], ['11020', 'partly_cancelled', 'DR', 'CSMT', 'unconfirmed'], ['12134', 'partly_cancelled', 'TNA', 'CSMT', 'unconfirmed']]);
});

test("RailRadar's exceptions become cancelled, re-timed, cut short and diverted", async () => {
  const w = world({ env: { RAILRADAR_KEY: 'k' }, at: Date.parse('2026-11-02T13:07:00+05:30'), replies: [['exceptions', json(fixture('railradar-exceptions'))]] });
  await w.cron(HOUR);
  const e = await w.events();
  assert.deepEqual(e.map((x) => [x.trainNo, x.kind]), [['06106', 'cancelled'], ['12002', 'rescheduled'], ['11002', 'partly_cancelled'], ['19304', 'rescheduled'], ['19304', 'diverted']]);
  assert.deepEqual([e[1].delayMin, e[1].newTime, e[1].dates], [130, '2026-11-02T18:55:00+05:30', ['2026-11-02']]);
  assert.deepEqual([e[4].from, e[4].to, e[4].skips], ['KJME', 'NDLS', ['AGC', 'MTJ']]);
});

test('cut short at both ends: two facts, not a correction', async () => {
  const w = both();
  w.time = Date.parse('2026-12-27T13:07:00+05:30');
  await look(w, [rr('16127', '2026-12-27', partly('MS', 'TBM'), partly('NCJ', 'GUV'))]);
  const e = await w.events();
  assert.deepEqual(e.map((x) => [x.from, x.replaces]), [['MS', null], ['NCJ', null]]);
  assert.notEqual(e[0].id, e[1].id);
});

test('junk is dropped: odd numbers, old dates, dates far away', async () => {
  const w = irctc();
  await check(w, list([row('12657'), row('123'), row('SPL01'), row('16127', { date: '20-12-2026' }), row('16128', { date: '27-12-2027' })]));
  assert.deepEqual((await w.events()).map((e) => e.trainNo), ['12657']);
});

test('a list with too many broken rows is not believed at all', async () => {
  const w = irctc();
  await check(w, list([row('12657'), { x: 1 }, { x: 2 }, { x: 3 }]));
  assert.equal((await w.events()).length, 0);
  assert.equal((await w.health('irctcdev')).state, 'down');
});

test('a flood is taken in parts, southern trains first, and nothing is lost', async () => {
  const w = irctc();
  const many = [...Array.from({ length: 900 }, (_, i) => row(String(13000 + i))), row('12657'), row('16127')];
  await check(w, list(many));
  let e = w.db.all('SELECT body FROM events ORDER BY seq').map((r) => JSON.parse(r.body));
  assert.equal(e.length, MOST);
  assert.ok(['12657', '16127'].every((n) => e.slice(0, 2).some((x) => x.trainNo === n)));
  await check(w, list(many), 3);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM events').n, 902);
});

test('around midnight: a list belongs to its own date', async () => {
  const w = irctc(Date.parse('2026-12-31T21:45:00+05:30'));
  await check(w, list([row('12657', { date: '31-12-2026' }), row('16127', { date: '01-01-2027' })], { date: '2026-12-31' }));
  assert.deepEqual((await w.events()).map((e) => e.dates[0]), ['2026-12-31', '2027-01-01']);
  w.time = Date.parse('2027-01-01T03:45:00+05:30');
  await check(w, list([row('16127', { date: '01-01-2027' }), ...filler.map((r) => ({ ...r, startDate: '01-01-2027' }))], { date: '2027-01-01' }), 3);
  assert.equal((await w.events()).filter((e) => e.kind === 'restored').length, 0, 'yesterday being over is not good news');
});

test('events are kept sixty days', async () => {
  const w = irctc();
  await check(w, list([row('12657')]));
  w.time = Date.parse('2026-12-27T02:07:00+05:30') + 60 * DAY;
  await w.cron(HOUR);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM events').n, 1);
  w.time += DAY;
  await w.cron(HOUR);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM events').n, 0);
});
