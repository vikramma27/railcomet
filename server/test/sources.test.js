// Every adapter against everything a service can do wrong.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dead, fixture, html, json, KEYS, slow, world } from './kit.js';

const Q = '&from=MAS&to=SBC&date=2027-01-17&class=3A';
const CASES = [
  ['railcore', 'RAILCORE_KEY', 'live', '/v1/live/12723', 'railcore-live', (b) => { delete b.data.journey_date; }],
  ['railcore', 'RAILCORE_KEY', 'board', '/v1/board/NDLS', 'railcore-board', (b) => { b.data.trains[0].scheduled_departure = '18:00'; }],
  ['railcore', 'RAILCORE_KEY', 'coach', '/v1/coach/12656', 'railcore-coach', (b) => { b.data.coach_position = []; }],
  ['railcore', 'RAILCORE_KEY', 'fare', `/v1/fare?train=12656${Q}`, 'railcore-fare', (b) => { b.data.fares[0].fare = '965'; }],
  ['railcore', 'RAILCORE_KEY', 'schedule', '/v1/schedule/12656', 'railcore-schedule', (b) => { b.data.stops[1].day = 'one'; }],
  ['railcore', 'RAILCORE_KEY', 'between', '/v1/between?from=BSL&to=ADI&date=2027-01-02', 'railcore-between', (b) => { b.data.trains = {}; }],
  ['railradar', 'RAILRADAR_KEY', 'live', '/v1/live/12002', 'railradar-live', (b) => { b.data.isLive = 'yes'; }],
  ['railradar', 'RAILRADAR_KEY', 'board', '/v1/board/INDB', 'railradar-board', (b) => { delete b.data.trains[0].live.startDate; }],
  ['railradar', 'RAILRADAR_KEY', 'coach', '/v1/coach/12952', 'railradar-coach', (b) => { b.data.route[1].coachPosition = 'ENG'; }],
  ['railradar', 'RAILRADAR_KEY', 'schedule', '/v1/schedule/19304', 'railradar-schedule', (b) => { b.data.route[3].arrivalDay = 1; }],
  ['railradar', 'RAILRADAR_KEY', 'between', '/v1/between?from=UJN&to=INDB&date=2027-01-02', 'railradar-between', (b) => { b.data.count = 9; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'board', '/v1/board/GKP', 'irctcdev-board', (b) => { b.trains[0].arrival.scheduled = 'soon'; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'pnr', 'PNR', 'irctcdev-pnr', (b) => { b.data.journeyDate = 'tomorrow'; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'seats', `/v1/seats?train=12557${Q}`, 'irctcdev-seats', (b) => { b.availability[0].status = null; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'fare', `/v1/fare?train=12558${Q.replace('3A', 'SL')}`, 'irctcdev-fare', (b) => { b.fares[1].totalFare = null; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'schedule', '/v1/schedule/26502', 'irctcdev-schedule', (b) => { b.data.stations[3].arrival = '05:00'; }],
  ['irctcdev', 'IRCTCDEV_KEY', 'between', '/v1/between?from=NDLS&to=GD&date=2027-01-02', 'irctcdev-between', (b) => { b.data[0].arrival = '09:00'; }],
];
const call = (w, path) => (path === 'PNR' ? w.ask('/v1/pnr', { method: 'POST', body: { pnr: '1234567890' } }) : w.ask(path));
const one = (key, reply) => world({ env: { [key]: KEYS[key] }, replies: [['http', reply]] });

for (const [id, key, what, path, fix, spoil] of CASES) {
  test(`${id} ${what}: a good answer, and every way it can go wrong`, async () => {
    const good = await call(one(key, json(fixture(fix))), path);
    assert.equal(good.status, 200);
    assert.equal(good.json.ok, true);
    assert.equal(good.json.source.id, id);
    assert.match(good.json.fetchedAt, /\+05:30$/);

    const spoilt = fixture(fix);
    spoil(spoilt);
    const bodies = [spoilt, {}, [], null, { success: true }, { success: true, data: null }, { success: true, data: {} }, 'text'];
    for (const body of bodies) {
      const w = one(key, json(body));
      const r = await call(w, path);
      assert.equal(r.status, 502, `${JSON.stringify(body)?.slice(0, 60)}`);
      assert.equal(r.json.error, 'bad_data');
      const h = await w.health(id);
      assert.equal(h.state, 'down');
      assert.match(h.lastError, /unexpected shape/, 'health raises it');
    }
    const cases = [
      [html(200), 502, 'bad_data', 'down'], [html(503), 503, 'down', 'down'], [html(403), 503, 'down', 'down'],
      [() => new Response('', { status: 200 }), 502, 'bad_data', 'down'],
      [json({ success: false, error: { code: 'INTERNAL' }, code: 'INTERNAL' }, 500), 503, 'down', 'down'],
      [() => new Response('', { status: 302, headers: { location: 'https://elsewhere.example' } }), 503, 'down', 'down'],
      [slow(), 503, 'down', 'down'], [dead(), 503, 'down', 'down'],
      [json({ success: false, error: { code: 'X' } }, 401), 503, 'not_configured', 'needs_attention'],
      [json({ success: false, error: { code: 'FORBIDDEN' }, code: 'FORBIDDEN' }, 403), 503, 'not_configured', 'needs_attention'],
      [json({ success: false, error: { code: 'TOO_MANY_REQUESTS' } }, 429), 429, 'quota', 'quota'],
      [json({ success: false, error: { code: 'CREDITS_EXHAUSTED' }, code: 'INSUFFICIENT_CREDITS' }, 402), 429, 'quota', 'quota'],
    ];
    for (const [reply, status, error, state] of cases) {
      const w = one(key, reply);
      const r = await call(w, path);
      assert.equal(r.json.ok, false);
      assert.equal(r.json.error, error, r.json.message);
      if (error !== 'not_configured') assert.equal(r.status, status);
      const h = await w.health(id);
      assert.equal(h.state, state, h.message);
      assert.ok(h.lastError);
      assert.ok(w.calls.every((c) => c.options.redirect === 'manual' && c.options.cache === 'no-store' && c.options.signal));
    }
    const gone = one(key, json({ success: false, error: { code: 'NOT_FOUND' }, code: 'NOT_FOUND' }, 404));
    const r = await call(gone, path);
    assert.equal(r.status, 404);
    assert.equal(r.json.error, 'not_found');
    assert.equal((await gone.health(id)).state, 'ok', 'having nothing is not a fault');
  });
}

test('a train number no source knows is asked for once in six hours', async () => {
  const nothing = json({ success: false, error: { code: 'NOT_FOUND' }, code: 'NOT_FOUND' }, 404), w = one('RAILRADAR_KEY', nothing), path = '/v1/schedule/16752';
  const ask = async () => { const r = await call(w, path); assert.equal(r.status, 404, r.json.message); assert.equal(r.json.error, 'not_found'); assert.match(r.json.message, /No source has anything/); };
  await ask(); const n = w.calls.length; assert.ok(n > 0);
  w.time += 5 * 3600_000; await ask(); assert.equal(w.calls.length, n);
  w.time += 2 * 3600_000; await ask(); assert.ok(w.calls.length > n);
});

test('the answer must be about the train that was asked for', async () => {
  for (const [, key, what, path, fix] of CASES) {
    if (['board', 'between', 'pnr'].includes(what)) continue;
    const w = one(key, json(fixture(fix)));
    const r = await call(w, path.replace(/\b\d{5}\b/, '16127'));
    assert.equal(r.json.error, 'bad_data', path);
  }
});

test('the next source steps in, and the phone is told who answered', async () => {
  const w = world({ env: KEYS, replies: [['railcore', json({}, 503)], ['railradar', json(fixture('railradar-live'))]] });
  const r = await w.ask('/v1/live/12002');
  assert.equal(r.json.source.id, 'railradar');
  assert.deepEqual(w.calls.map((c) => new URL(c.url).host), ['ir.railcore.tech', 'api.railradar.in']);
});

test('when nobody can answer, every reason is given in plain words', async () => {
  const w = world({ env: KEYS, replies: [['railcore', json({}, 429)], ['railradar', slow()]] });
  const r = await w.ask('/v1/live/12002');
  assert.equal(r.json.error, 'quota');
  assert.equal(r.json.message, 'RailCore has been asked too often; it will be asked again shortly. RailRadar took too long to answer.');
});

test('"does not run that day" ends the search; no more requests are spent on it', async () => {
  const w = world({ env: KEYS, replies: [['railcore', json({ success: false, error: { code: 'TRAIN_NOT_RUNNING' } }, 422)]] });
  assert.equal((await w.ask('/v1/live/12002?date=2026-12-28')).status, 404);
  assert.equal(w.calls.length, 1);
});

test('an endpoint outside the free plan is skipped without blaming the key', async () => {
  const w = world({ env: { RAILCORE_KEY: 'k' }, replies: [['railcore', json({ success: false, error: { code: 'PLAN_ENDPOINT_DISABLED' } }, 403)]] });
  assert.match((await w.ask('/v1/coach/12656')).json.message, /free plan does not include/);
  assert.equal((await w.health('railcore')).state, 'ok');
});

test('one refused kind of question does not switch the service off for the others', async () => {
  // RailRadar answered exactly this to a PNR on 27 Dec 2026, with a key that was fine for everything else.
  const upgrade = json({ success: false, error: { code: 'PLAN_UPGRADE_REQUIRED', message: 'requires an active Developer subscription' } }, 403);
  for (const no of [upgrade, json({ success: false, error: { code: 'SOMETHING_NEW' } }, 403)]) {
    let refuse = false;
    const w = world({ env: { RAILRADAR_KEY: 'k' }, replies: [['railradar', (...a) => (refuse ? no : json(fixture('railradar-live')))(...a)]] });
    assert.equal((await w.ask('/v1/live/12002')).status, 200);
    refuse = true;
    assert.equal((await w.ask('/v1/coach/12002')).json.error, 'not_configured');
    assert.equal((await w.health('railradar')).state, 'ok');
    refuse = false; w.time += 10 * 60_000;
    assert.equal((await w.ask('/v1/live/12002')).status, 200, 'live trains go on');
  }
  // The same answer from a key that is really dead still raises the alarm at once.
  let dead = false;
  const w = world({ env: { RAILRADAR_KEY: 'k' }, replies: [['railradar', (...a) => (dead ? json({ success: false, error: { code: 'FORBIDDEN' } }, 403) : json(fixture('railradar-live')))(...a)]] });
  await w.ask('/v1/live/12002'); dead = true; await w.ask('/v1/coach/12002');
  assert.equal((await w.health('railradar')).state, 'needs_attention');
});

test('a PNR is asked of irctc.dev only, and an unknown one is explained', async () => {
  const w = world({ env: KEYS, replies: [['irctc.dev', json({ success: false, code: 'INVALID_PNR', error: 'Invalid PNR.' }, 400)]] });
  const r = await w.ask('/v1/pnr', { method: 'POST', body: { pnr: '0000000000' } });
  assert.equal(r.status, 400);
  assert.match(r.json.message, /does not know this PNR\. Check the ten digits/);
  assert.deepEqual(w.calls.map((c) => new URL(c.url).host), ['api.irctc.dev']);
  assert.equal((await w.health('irctcdev')).state, 'ok');
});

test('a switched-off source is never asked', async () => {
  const w = world({ env: { ...KEYS, SOURCE_RAILCORE: 'off', SOURCE_RAILRADAR: 'off' } });
  const r = await w.ask('/v1/live/12002');
  assert.equal(r.json.error, 'not_configured');
  assert.equal(w.calls.length, 0);
  assert.equal((await w.health('railcore')).state, 'off');
});

test('RailKit is never asked, key or no key, and says why', async () => {
  const w = world({ env: { RAILKIT_KEY: 'k' } });
  for (const p of ['/v1/live/12657', '/v1/board/MS', '/v1/schedule/12657']) await w.ask(p);
  assert.equal(w.calls.length, 0);
  const h = await w.health('railkit');
  assert.equal(h.state, 'not_configured');
  assert.match(h.message, /No key is needed/);
});

test('IndianRailAPI: one key check a day, and an expired key asks for attention', async () => {
  const at = Date.parse('2026-12-27T03:07:00+05:30');
  const run = async (reply) => { const w = world({ env: { INDIANRAILAPI_KEY: 'secret-key' }, at, replies: [['indianrailapi', reply]] }); await w.cron('37 * * * *'); return w; };
  const ok = await run(json({ ResponseCode: '200', Status: 'SUCCESS' }));
  assert.equal(ok.calls.length, 1);
  assert.equal(ok.calls[0].url, 'https://api.indianrailapi.com/api/v2/StationCodeToName/apikey/secret-key/StationCode/MAS');
  assert.equal((await ok.health('indianrailapi')).state, 'ok');
  for (const reply of [json({ Status: 'FAILED', Message: 'Your API key has expired' }), json({}, 401), json({ message: 'x' }, 403), json({ ResponseCode: 401 })]) {
    const h = await (await run(reply)).health('indianrailapi');
    assert.equal(h.state, 'needs_attention');
    assert.match(h.message, /your key needs attention/);
  }
  assert.equal((await (await run(html(200))).health('indianrailapi')).state, 'down');
});

test('every fixture says where it came from and how sure its shape is', async () => {
  const { readdirSync } = await import('node:fs');
  const { about } = await import('./kit.js');
  const names = readdirSync(new URL('./fixtures/', import.meta.url)).filter((f) => f.endsWith('.json'));
  assert.equal(names.length, 19);
  for (const f of names) {
    const a = about(f.slice(0, -5));
    assert.match(a.url, /^https:/);
    assert.ok(a.shape && a.note);
  }
});
