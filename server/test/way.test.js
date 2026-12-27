// The way to the station and the weather there. A place may be somebody's home, so it must leave no trace.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dead, fixture, html, json, KEYS, slow, T0, world } from './kit.js';

const HOME = [13.012345, 80.214321], EGMORE = [13.0783, 80.2609], env = { TOMTOM_KEY: KEYS.TOMTOM_KEY };
const tom = (reply = json(fixture('tomtom-way'))) => world({ env, replies: [['api.tomtom.com', reply]] });
const ask = (w, b = {}) => w.ask('/v1/way', { method: 'POST', body: { from: HOME, to: EGMORE, till: '2026-12-27T20:20:00+05:30', ...b } });

test('how long the way takes, with the usual time beside it', async () => {
  const w = tom(), r = await ask(w);
  assert.equal(r.status, 200);
  assert.deepEqual(r.json.data, { seconds: 2688, usual: 1986, metres: 11214 });
  assert.deepEqual(r.json.source, { id: 'tomtom', name: 'TomTom', label: 'third_party' });
  const u = new URL(w.calls[0].url);
  assert.equal(u.pathname, '/routing/1/calculateRoute/13.012,80.214:13.0783,80.2609/json', 'a home is only given to about a hundred metres');
  assert.equal(u.searchParams.get('arriveAt'), '2026-12-27T20:20:00+05:30');
  assert.equal(u.searchParams.get('traffic'), 'true');
  assert.equal(u.searchParams.get('key'), KEYS.TOMTOM_KEY);
});

test('for a time that is nearly here the way as it is now is asked', async () => {
  for (const till of [undefined, '2026-12-27T10:01:00+05:30', '2026-12-27T09:00:00+05:30']) {
    const w = tom();
    assert.equal((await ask(w, { till })).status, 200);
    assert.ok(!w.calls[0].url.includes('arriveAt'));
  }
});

test('a place leaves no trace, whatever TomTom answers', async () => {
  for (const reply of [json(fixture('tomtom-way')), json({}, 403), json({}, 429), html(403), json({ error: '13.012,80.214' }, 400), json({ routes: [] }), slow(), dead()]) {
    const w = tom(reply);
    const said = [], log = console.log, err = console.error;
    console.log = console.error = (...a) => said.push(a.join(' '));
    let r;
    try { r = await ask(w); await ask(w); await w.cron('37 * * * *'); } finally { console.log = log; console.error = err; }
    const all = w.db.written.join('\n') + said.join('\n') + JSON.stringify(r.json) + ['sources', 'cache', 'kv', 'installs'].map((t) => JSON.stringify(w.db.all(`SELECT * FROM ${t}`))).join('\n');
    for (const n of ['13.01', '80.21', '2688', 'tt-key-1']) assert.ok(!(n === '2688' ? all.replace(JSON.stringify(r.json), '') : all).includes(n), n);
    assert.equal(w.db.one('SELECT COUNT(*) AS n FROM cache').n, 0);
  }
});

test('places and times that cannot be right are asked of nobody, and not repeated', async () => {
  const w = tom();
  for (const b of [{ from: [51.5, -0.1] }, { from: ['13', 80] }, { from: [13] }, { from: null }, { from: [NaN, 80] }, { to: [28.6, 77.2] }, { till: 'soon' }, { till: '2027-03-01T10:00:00+05:30' }]) {
    const r = await ask(w, b);
    assert.equal(r.status, 400, JSON.stringify(b));
    assert.ok(!r.json.message.includes('51.5'));
  }
  assert.equal(w.calls.length, 0);
});

test('without a key the app is told so and works with its own estimate', async () => {
  const w = world(), r = await ask(w);
  assert.equal(r.status, 501);
  assert.equal(r.json.error, 'not_configured');
  assert.equal((await w.health('tomtom')).state, 'not_configured');
  const u = await w.ask('/v1/up', { token: null });
  assert.ok(!JSON.stringify(u.json).includes('tomtom'), 'no alarm is raised for something that was never set up');
});

test('a refused key and a used-up month are told apart', async () => {
  let w = tom(json({}, 403));
  assert.equal((await ask(w)).json.error, 'not_configured');
  assert.equal((await w.health('tomtom')).state, 'needs_attention');
  w = tom([json(fixture('tomtom-way')), html(403)]);
  assert.equal((await ask(w)).status, 200);
  assert.equal((await ask(w)).json.error, 'quota');
  assert.equal((await w.health('tomtom')).state, 'quota');
  w.time += 61 * 60_000;
  await ask(w);
  assert.equal(w.calls.length, 3, 'asked again after an hour');
});

test('too many in one second only means a short wait', async () => {
  const w = tom([json({}, 429), json(fixture('tomtom-way'))]);
  assert.equal((await ask(w)).status, 429);
  assert.equal((await ask(w)).status, 429);
  assert.equal(w.calls.length, 1);
  w.time += 6000;
  assert.equal((await ask(w)).status, 200);
});

test('the weather at a station is kept for an hour and shared', async () => {
  const w = world({ replies: [['open-meteo', json(fixture('open-meteo-sky'))]] });
  const r = await w.ask('/v1/sky?lat=13.0783&lon=80.2609');
  assert.equal(r.status, 200);
  assert.equal(r.json.source.name, 'Open-Meteo');
  assert.equal(r.json.data.from, '2026-12-27T17:00:00+05:30');
  assert.equal(r.json.data.rain.length, 12);
  assert.equal(r.json.data.temp.length, 12);
  assert.ok(w.calls[0].url.includes('latitude=13.08&longitude=80.26'));
  await w.ask('/v1/sky?lat=13.0791&lon=80.2612');
  assert.equal(w.calls.length, 1);
  w.time += 61 * 60_000;
  await w.ask('/v1/sky?lat=13.0791&lon=80.2612');
  assert.equal(w.calls.length, 2);
  for (const q of ['', '?lat=13', '?lat=99&lon=80', '?lat=1e1&lon=80', '?lat=13;&lon=80']) assert.equal((await w.ask('/v1/sky' + q)).status, 400, q);
});

test('weather in another shape is not used', async () => {
  const other = fixture('open-meteo-sky');
  for (const change of [(b) => { b.utc_offset_seconds = 0; }, (b) => { b.hourly.precipitation.pop(); }, (b) => { b.hourly.temperature_2m[0] = 'warm'; }, (b) => { delete b.hourly; }]) {
    const b = structuredClone(other); change(b);
    const r = await world({ replies: [['open-meteo', json(b)]] }).ask('/v1/sky?lat=13.08&lon=80.26');
    assert.equal(r.json.error, 'bad_data');
  }
});
