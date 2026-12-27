import assert from 'node:assert/strict';
import { test } from 'node:test';
import { berth, platform, rake } from '../src/check.js';
import { DAY } from '../src/time.js';
import { dead, fixture, json, KEYS, world } from './kit.js';

const only = (key) => ({ [key]: KEYS[key] });
const CLIENT = JSON.stringify({ projectId: 'p', senderId: '1', appId: 'a', apiKey: 'k', extra: 'not passed on' });

test('config hands over exactly the Firebase client settings', async () => {
  const w = world({ env: { FIREBASE_CLIENT: CLIENT } });
  const r = await w.ask('/v1/config');
  assert.equal(r.status, 200);
  assert.deepEqual(r.json.data, { projectId: 'p', senderId: '1', appId: 'a', apiKey: 'k' });
  assert.equal(r.json.serverTime, '2026-12-27T10:00:00+05:30');
  for (const bad of [undefined, 'not json', '{"projectId":"p"}']) {
    const n = await world({ env: { FIREBASE_CLIENT: bad } }).ask('/v1/config');
    assert.equal(n.status, 501);
    assert.equal(n.json.error, 'not_configured');
  }
});

test('the address everybody shares takes none of the five places', async () => {
  const w = world(), tok = (n) => `token-number-${n}-abcdefghijkl:XYZ`;
  w.db.all("INSERT INTO devices(id, token, created_at, updated_at) VALUES ('*', 'topic/alerts', 1, 1)");
  for (let i = 1; i <= 5; i++) assert.equal((await w.ask('/v1/devices', { method: 'POST', body: { id: `phone-000${i}`, token: tok(i) } })).status, 200);
  assert.equal((await w.ask('/v1/devices', { method: 'POST', body: { id: 'phone-0006', token: tok(6) } })).status, 400);
});

test('phones: register, refresh, at most five, forget', async () => {
  const w = world(), tok = (n) => `token-number-${n}-abcdefghijkl:XYZ`;
  for (let i = 1; i <= 5; i++) assert.equal((await w.ask('/v1/devices', { method: 'POST', body: { id: `phone-000${i}`, token: tok(i) } })).status, 200);
  const sixth = await w.ask('/v1/devices', { method: 'POST', body: { id: 'phone-0006', token: tok(6) } });
  assert.equal(sixth.status, 400);
  assert.match(sixth.json.message, /Five phones/);
  assert.equal((await w.ask('/v1/devices', { method: 'POST', body: { id: 'phone-0003', token: tok(33) } })).status, 200, 'a known phone may refresh');
  assert.equal(w.db.one("SELECT token FROM devices WHERE id='phone-0003'").token, tok(33));
  // Reinstalled: a new id with a token we know replaces the old row.
  assert.equal((await w.ask('/v1/devices', { method: 'POST', body: { id: 'phone-new3', token: tok(33) } })).status, 200);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM devices').n, 5);
  assert.deepEqual((await w.ask('/v1/devices/phone-0001', { method: 'DELETE' })).json.data, { removed: true });
  assert.deepEqual((await w.ask('/v1/devices/phone-0001', { method: 'DELETE' })).json.data, { removed: false });
  for (const body of ['', '[]', 'nonsense', { id: 'x', token: tok(1) }, { id: 'phone-0009', token: 'short' }, { id: "a'; DROP TABLE", token: tok(1) }, 'x'.repeat(9000)]) {
    assert.equal((await w.ask('/v1/devices', { method: 'POST', body })).status, 400);
  }
});

test('live, from RailCore', async () => {
  const w = world({ env: only('RAILCORE_KEY'), replies: [['ir.railcore.tech', json(fixture('railcore-live'))]] });
  const r = await w.ask('/v1/live/12723?date=2026-12-26');
  assert.equal(r.status, 200);
  assert.equal(w.calls[0].url, 'https://ir.railcore.tech/v1/trains/12723/live?date=2026-12-26');
  assert.equal(w.calls[0].headers['x-railcore-key'], KEYS.RAILCORE_KEY);
  assert.deepEqual(r.json.source, { id: 'railcore', name: 'RailCore', label: 'third_party' });
  const d = r.json.data;
  assert.deepEqual([d.trainNo, d.startDate, d.state, d.delayMin, d.lastStation, d.nextStation, d.lat, d.lon], ['12723', '2026-12-26', 'running', 23, 'MKDI', 'BPQ', 19.551, 79.476]);
  assert.deepEqual(d.stops.map((s) => s.code), ['HYB', 'SKZR', 'BPQ', 'NDLS'], 'stations it only passes are left out');
  assert.deepEqual(d.stops[1], { code: 'SKZR', schArr: '2026-12-26T10:39:00+05:30', schDep: '2026-12-26T10:40:00+05:30', expArr: '2026-12-26T11:13:18+05:30', expDep: '2026-12-26T11:17:07+05:30', delayMin: 37, platform: '1', platformConfirmed: false, done: true });
  assert.equal(d.stops[0].schArr, null);
});

test('live, from RailRadar, and a timetable dressed up as live is not passed on as live', async () => {
  const w = world({ env: only('RAILRADAR_KEY'), replies: [['api.railradar.in', json(fixture('railradar-live'))]] });
  const d = (await w.ask('/v1/live/12002')).json.data;
  assert.equal(w.calls[0].headers.authorization, 'Bearer rr-key-1');
  assert.deepEqual([d.state, d.delayMin, d.lastStation, d.lastStationTime, d.nextStation, d.lat, d.reportedAt], ['running', 4, 'AGC', '2026-08-16T07:56:00+05:30', 'GWL', 27.1586, '2026-08-16T08:10:00+05:30']);
  assert.deepEqual(d.stops.map((s) => s.done), [true, true, false, false]);

  const fake = fixture('railradar-live');
  fake.data.isLive = false; fake.data.trackingMode = 'simulated';
  const v = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fake)]] });
  const s = (await v.ask('/v1/live/12002')).json.data;
  assert.deepEqual([s.state, s.delayMin, s.lastStation, s.lat, s.reportedAt], ['unknown', null, null, null, null]);
  assert.ok(s.stops.every((x) => x.expArr === null && x.expDep === null && !x.done));
  assert.equal(s.stops[1].schArr, '2026-08-16T07:50:00+05:30');
});

test('board, from each source', async () => {
  const rc = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-board'))]] });
  const a = (await rc.ask('/v1/board/ndls')).json.data;
  assert.equal(a.station, 'NDLS');
  assert.deepEqual(a.rows.map((r) => [r.trainNo, r.from, r.to, r.platform, r.platformConfirmed, r.state]), [['14004', 'NDLS', 'MLDT', '15', true, 'not_started'], ['64426', 'NDLS', 'GZB', '6', false, 'not_started'], ['22362', 'NDLS', 'RJPB', '16', true, 'not_started']]);

  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-board'))]] });
  const b = (await rr.ask('/v1/board/INDB')).json.data.rows;
  assert.deepEqual([b[0].schArr, b[0].schDep, b[0].state], ['2026-11-02T13:35:00+05:30', '2026-11-02T13:45:00+05:30', 'running'], 'the date comes from the starting date and the day number');
  assert.deepEqual([b[1].state, b[1].schDep, b[1].platform, b[0].platformUsual], ['cancelled', null, null, true]);

  const ir = world({ env: only('IRCTCDEV_KEY'), at: Date.parse('2026-10-24T13:08:47+05:30'), replies: [['irctc.dev', json(fixture('irctcdev-board'))]] });
  const c = (await ir.ask('/v1/board/GKP')).json.data.rows;
  assert.equal(ir.calls[0].headers['x-api-key'], 'ir-key-1');
  assert.deepEqual([c[0].from, c[0].to, c[0].schArr, c[0].expArr, c[0].delayMin, c[0].platformConfirmed], ['LKQ', 'ANVT', '2026-10-24T10:25:00+05:30', '2026-10-24T12:16:00+05:30', 106, false]);
  assert.deepEqual([c[1].platform, c[1].platformConfirmed], ['4', true]);
  assert.deepEqual([c[2].schDep, c[2].expDep, c[2].schArr], [null, null, '2026-10-24T09:05:00+05:30'], 'a train that ends here does not leave');
});

test('a board read just after midnight puts late trains on the right day', async () => {
  const b = fixture('irctcdev-board');
  b.trains = [{ ...b.trains[0], arrival: { isSource: false, scheduled: '23:40', actualOrEstimated: '00:20*', delayMinutes: 40 }, departure: { isDestination: false, scheduled: '23:45', actualOrEstimated: '00:25*', delayMinutes: 40 } }];
  const w = world({ env: only('IRCTCDEV_KEY'), at: Date.parse('2027-01-01T00:10:00+05:30'), replies: [['irctc.dev', json(b)]] });
  const r = (await w.ask('/v1/board/GKP')).json.data.rows[0];
  assert.deepEqual([r.schArr, r.expArr, r.schDep], ['2026-12-31T23:40:00+05:30', '2027-01-01T00:20:00+05:30', '2026-12-31T23:45:00+05:30']);
});

test('coach order', async () => {
  const rc = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-coach'))]] });
  assert.deepEqual((await rc.ask('/v1/coach/12656')).json.data, { trainNo: '12656', coaches: ['ENG', 'SLRD', 'GEN', 'GEN', 'S5'], confirmed: false, turns: [] });
  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-coach'))]] });
  assert.deepEqual((await rr.ask('/v1/coach/12952')).json.data, { trainNo: '12952', coaches: ['ENG', 'EOG', 'B1', 'A1', 'H1', 'EOG'], confirmed: false, turns: ['BRC'] }, 'the order at the first halt, and where it turns round');
});

/** RailCore's answer with these coaches, and RailRadar's with those. */
const two = (mine, theirs, { turns = [], back = null } = {}) => {
  const a = fixture('railcore-coach'), b = fixture('railradar-coach');
  a.data.coach_position = mine.split('-').map((n, i) => ({ coach_name: n, position_from_engine: i + 1 }));
  a.data.reversal_stations = turns.map((t) => ({ station_code: t, station_name: t }));
  b.data.train.number = '12656';
  for (const s of b.data.route) { s.coachPosition = theirs; s.isReversal = s.station.code === back; s.isReversed = false; }
  return world({ env: { ...only('RAILCORE_KEY'), ...only('RAILRADAR_KEY') }, replies: [['railcore', json(a)], ['railradar', json(b)]] });
};

test('two services are asked for a coach order, and the phone hears whether they agree', async () => {
  const say = async (...a) => { const d = (await two(...a).ask('/v1/coach/12656')).json.data; return [d.second?.order, d.turns]; };
  assert.deepEqual(await say('ENG-SLRD-GS-S1-S2-B1-SLRD', 'ENG-SLRD-GEN-GEN-S1-S2-B1-SLRD'), ['same', []], 'the number of unreserved coaches does not matter');
  assert.deepEqual(await say('ENG-S1-S2-B1', 'ENG-B1-S2-S1'), ['reversed', []]);
  assert.deepEqual(await say('ENG-S1-S2-B1-A1', 'ENG-S2-S1-A1-B1'), ['different', []]);
  assert.deepEqual(await say('C2-C3-C4', 'C1-C2-C3-C4'), ['same', []], 'one more coach in the second list');
  assert.deepEqual(await say('ENG-GS-GS', 'ENG-GEN-GEN'), [null, []], 'nothing to compare');
  assert.deepEqual(await say('ENG-S1-S2', 'ENG-S1-S2', { turns: ['QLN'], back: 'BRC' }), ['same', ['QLN', 'BRC']]);
  const w = two('C2-C3', 'C1-C2-C3'), d = (await w.ask('/v1/coach/12656')).json;
  assert.deepEqual([d.source.id, d.data.second], ['railcore', { name: 'RailRadar', coaches: ['C1', 'C2', 'C3'], order: 'same' }]);
  await w.ask('/v1/coach/12656');
  assert.equal(w.calls.length, 2, 'both are kept');
});

test('a second opinion never costs the answer, nor the last questions of the day', async () => {
  for (const bad of [dead(), json({ success: false, error: { code: 'TRAIN_NOT_FOUND' } }, 404), json({ success: true, data: {} })]) {
    const w = two('ENG-S1-S2', 'ENG-S1-S2'); w.replies[1][1] = bad;
    const r = await w.ask('/v1/coach/12656');
    assert.deepEqual([r.status, r.json.data.coaches.length, r.json.data.second], [200, 3, undefined]);
  }
  const w = two('ENG-S1-S2', 'ENG-S1-S2');
  await w.ask('/v1/health');
  w.db.sql.prepare("INSERT OR REPLACE INTO sources(id, day_key, day_used, day_user, month_key, month_used) VALUES ('railradar', '2026-12-27', 90, 90, '2026-12-01', 440)").run();
  assert.equal((await w.ask('/v1/coach/12656')).json.data.second, undefined);
  assert.equal(w.calls.length, 1, 'the few that are left are for questions nobody else can answer');
  // RailCore silent: RailRadar alone answers, and its answer is the first one.
  const v = two('ENG-S1-S2', 'ENG-S2-S1'); v.replies[0][1] = dead();
  assert.deepEqual((await v.ask('/v1/coach/12656')).json.data.coaches, ['ENG', 'S2', 'S1']);
  // No order at any halt is an honest "nothing", not a broken service.
  const n = two('ENG-S1-S2', null); n.replies[0][1] = json({ error: { code: 'COACH_POSITION_NOT_FOUND' } }, 404);
  assert.deepEqual([(await n.ask('/v1/coach/12656')).status, n.source('railradar').fails], [404, 0]);
});

test('coach names are written as they are painted', () => {
  assert.deepEqual(rake(['eng', 'S05', 'S-6', 'B 2', 'HA1', 'GEN', 'SLRD', 'EV1'], 'x'), ['ENG', 'S5', 'S6', 'B2', 'HA1', 'GEN', 'SLRD', 'EV1']);
  assert.throws(() => rake(['ENG'], 'x')); assert.throws(() => rake(['ENG', ''], 'x')); assert.throws(() => rake(['ENG', null], 'x'));
});

test('a platform nobody knows is never shown as a number', async () => {
  for (const [v, want] of [['2', '2'], [2, '2'], ['02', '2'], ['10a', '10A'], ['PF 4', '4'], ['PF4', '4'], ['Platform No. 7', '7'], ['3,4', '3/4'], ['3, 3', '3'], ['4/5', '4/5'],
    ['0', null], ['00', null], [0, null], ['', null], [' ', null], ['-', null], ['--', null], ['NA', null], ['N/A', null], ['TBD', null], ['?', null], ['100', null], ['3,', null], ['-1', null], ['1-2', null], [null, null], [undefined, null]]) {
    assert.equal(platform(v), want, `${v}`);
  }
  const b = fixture('railcore-board');
  Object.assign(b.data.trains[0], { platform_number: '0' }); Object.assign(b.data.trains[1], { status: 'CANCELLED', platform_number: '5' });
  const w = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(b)]] });
  assert.deepEqual((await w.ask('/v1/board/NDLS')).json.data.rows.map((r) => [r.platform, r.platformConfirmed, r.platformUsual]), [[null, false, false], [null, false, false], ['16', true, false]]);
});

test('PNR, from each source, by POST only', async () => {
  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-pnr'))]] });
  assert.deepEqual((await rr.ask('/v1/pnr', { method: 'POST', body: { pnr: '1234567890' } })).json.data, {
    trainNo: '12952', trainName: 'MUMBAI RAJDHANI', date: '2026-08-20', from: 'KOTA', to: 'MMCT', class: '3A', chart: false,
    passengers: [{ booking: 'WL/14/GN', current: 'CNF', coach: 'B4', berth: '58', spot: 'LB' }, { booking: 'WL/15/GN', current: 'WL/2', coach: null, berth: null, spot: null }],
  });
  const ir = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-pnr'))]] });
  assert.deepEqual((await ir.ask('/v1/pnr', { method: 'POST', body: { pnr: '1234567890' } })).json.data, {
    trainNo: '15726', trainName: 'ANVT NJP EXP', date: '2026-11-23', from: 'MFP', to: 'NJP', class: 'SL', chart: false,
    passengers: [{ booking: null, current: 'CNF/S4/65/LB', coach: 'S4', berth: '65', spot: 'LOWER BERTH' }, { booking: null, current: 'CNF/S4/66/MB', coach: 'S4', berth: '66', spot: 'MIDDLE BERTH' }],
  });
  assert.equal((await rr.ask('/v1/pnr?pnr=1234567890')).status, 405);
  for (const pnr of ['123', '12345678901', 1234567890, null, '12345 7890']) assert.equal((await rr.ask('/v1/pnr', { method: 'POST', body: { pnr } })).status, 400);
});

test('PNR: nothing given yet is never a seat', async () => {
  const seat = (a) => ({ coach: a[0], berth: a[1], spot: a[2] });
  for (const [given, want] of [[['S5', 42, 'UB'], ['S5', '42', 'UB']], [['s5', '042', 'lower berth'], ['S5', '42', 'LOWER BERTH']], [['H1', 0, null], ['H1', null, null]], [['0', 0, '-1'], [null, null, null]], [[null, null, null], [null, null, null]], [['', '', ''], [null, null, null]],
    [['S5', '-1', 'LB'], ['S5', null, null]], [['S5', '42', '-1'], ['S5', '42', null]], [['HA1', 7, 'LB'], ['HA1', '7', 'LB']], [[null, 14, null], [null, null, null]], [['S5', 'WL 3', null], ['S5', null, null]]]) assert.deepEqual(berth(...given), seat(want), JSON.stringify(given));
  const one = (x) => { const f = structuredClone(fixture('irctcdev-pnr')); f.data.data ? (f.data.data.passengers = [x]) : (f.data.passengers = [x]); return f; };
  const now = async (x) => { const w = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(one(x))]] }); return (await w.ask('/v1/pnr', { method: 'POST', body: { pnr: '1234567890' } })).json.data.passengers[0]; };
  assert.deepEqual(await now({ number: 1, status: 'RAC', coach: null, seat: null, berth: null, raw: 'RAC/12/GN' }), { booking: null, current: 'RAC/12/GN', coach: null, berth: null, spot: null });
  assert.deepEqual(await now({ number: 1, status: 'WL', raw: '' }), { booking: null, current: 'WL', coach: null, berth: null, spot: null });
});

test('seats', async () => {
  const ir = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-seats'))]] });
  const r = await ir.ask('/v1/seats?train=12557&from=nke&to=ANVT&date=2027-01-17&class=3a');
  assert.equal(ir.calls[0].url, 'https://api.irctc.dev/api/v1/trains/12557/availability?from=NKE&to=ANVT&date=17-01-2027&class=3A&quota=GN');
  assert.deepEqual(r.json.data.days.map((d) => d.count), [null, 140, 138, 110, 42]);
  assert.equal(r.json.data.days[4].status, 'AVAILABLE-0042');
  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-seats'))]] });
  assert.deepEqual((await rr.ask('/v1/seats?train=12952&from=NDLS&to=MMCT&date=2027-01-17&class=3A&quota=GN')).json.data.days, [{ date: '2026-10-29', status: 'RAC 84/RAC 50', count: 50 }, { date: '2026-10-30', status: 'AVAILABLE-0002', count: 2 }]);
});

test('fare, and RailRadar is asked only when the phone gave a date', async () => {
  const q = '/v1/fare?train=12558&from=ANVT&to=NKE&class=SL&quota=GN';
  const ir = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-fare'))]] });
  assert.deepEqual((await ir.ask(q)).json.data, { total: 505, parts: [{ name: 'Base fare', amount: 454 }, { name: 'Reservation', amount: 20 }, { name: 'Superfast', amount: 30 }] });
  const rc = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-fare'))]] });
  assert.deepEqual((await rc.ask('/v1/fare?train=12656&from=BSL&to=ADI&class=3A')).json.data, { total: 965, parts: [] });
  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-fare'))]] });
  assert.equal((await rr.ask('/v1/fare?train=12952&from=NDLS&to=MMCT&class=3A')).json.error, 'not_configured');
  assert.equal(rr.calls.length, 0);
  const d = (await rr.ask('/v1/fare?train=12952&from=NDLS&to=MMCT&class=3A&date=2027-01-17')).json.data;
  assert.equal(d.total, 2033);
  assert.deepEqual(d.parts[0], { name: 'Base fare', amount: 1851 });
});

test('schedule, from each source, in the trains.json shape', async () => {
  const PF = fixture('railcore-schedule').data.stops.filter((s) => s.is_stop).slice(1).map((s) => s.platform_number);
  const rc = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-schedule'))]] });
  const a = (await rc.ask('/v1/schedule/12656')).json.data;
  assert.equal(rc.calls[0].url, 'https://ir.railcore.tech/v1/trains/12656/schedule');
  assert.deepEqual(a, { no: '12656', name: 'Navjeevan SF Express', type: null, days: '1111111', classes: ['1A', '2A', '3A', '3E', 'SL', 'GS'], validFrom: null, validTo: null, src: 'railcore',
    stops: [{ c: 'MAS', a: null, d: 610, km: 0, p: '6' }, { c: 'SPE', a: 683, d: 685, km: 83, p: PF[0] }, { c: 'ADI', a: 1440 + 1080, d: null, km: 1892, p: PF[1] }] });

  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-schedule'))]] });
  const b = (await rr.ask('/v1/schedule/19304')).json.data;
  assert.deepEqual([b.type, b.days, b.classes], ['EXP', '1010000', ['SL', '3A']]);
  assert.deepEqual(b.stops.map((s) => [s.c, s.a, s.d]), [['BPL', null, 1350], ['SHRN', 1439, 1444], ['UJN', 1620, 1625], ['INDB', 1725, null]]);

  const ir = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-schedule'))]] });
  const c = (await ir.ask('/v1/schedule/26502')).json.data;
  assert.deepEqual([c.type, c.days, c.classes, c.stops.length], ['VB', '1111101', null, 10]);
  assert.deepEqual([c.stops[0], c.stops[9]], [{ c: 'GKP', a: null, d: 340, km: 0 }, { c: 'PPTA', a: 765, d: null, km: 384 }]);
});

test('between, from each source', async () => {
  const q = (f, t, d = '2027-01-02') => `/v1/between?from=${f}&to=${t}&date=${d}`;
  const rc = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-between'))]] });
  assert.deepEqual((await rc.ask(q('BSL', 'ADI'))).json.data, { trains: [{ no: '12656', name: 'Navjeevan SF Express', type: 'SF', from: 'BSL', to: 'ADI', dep: 625, arr: 1080, days: '1111111', classes: ['SL', '3A', '2A', '1A'] }] });
  assert.match(rc.calls[0].url, /match=station&trains=all/);

  const rr = world({ env: only('RAILRADAR_KEY'), replies: [['railradar', json(fixture('railradar-between'))]] });
  const b = (await rr.ask(q('UJN', 'INDB'))).json.data.trains[0];
  assert.deepEqual([b.dep, b.arr, b.days, b.classes], [185, 285, '1100000', null], 'Monday and Sunday starts pass here a day later');

  const ir = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-between'))]] });
  const c = (await ir.ask(q('NDLS', 'GD'))).json.data.trains;
  assert.deepEqual([c[0].dep, c[0].arr, c[0].days, c[0].classes, c[0].type], [1285, 1440 + 420, null, null, 'SF'], 'overnight arrivals pass 1440');
  assert.deepEqual([c[1].dep, c[1].arr], [765, 1346]);
});

test('no train between two stations is an answer, not an error', async () => {
  const none = { success: false, error: { code: 'NO_TRAINS_FOUND', message: 'none' } };
  const w = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(none, 404)]] });
  const r = await w.ask('/v1/between?from=MS&to=MDU&date=2027-01-02');
  assert.equal(r.status, 200);
  assert.deepEqual(r.json.data, { trains: [] });
});

test('between disagreeing with itself is refused as bad data', async () => {
  const bad = fixture('railcore-between');
  bad.data.trains[0].duration_minutes = 400;
  const w = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(bad)]] });
  const r = await w.ask('/v1/between?from=BSL&to=ADI&date=2027-01-02');
  assert.equal(r.status, 502);
  assert.equal(r.json.error, 'bad_data');
});

test('timetables ask whoever has most left, and are kept for seven days', async () => {
  const start = Date.parse('2027-01-02T10:00:00+05:30');
  const w = world({ env: KEYS, at: start, replies: [['railcore', json(fixture('railcore-schedule'))], ['railradar', dead()], ['irctc.dev', dead()]] });
  const first = await w.ask('/v1/schedule/12656');
  assert.equal(first.json.source.id, 'railcore');
  assert.equal(w.calls.length, 1);
  w.time = start + 6.9 * DAY;
  const later = await w.ask('/v1/schedule/12656');
  assert.equal(w.calls.length, 1, 'answered from the kept copy');
  assert.equal(later.json.fetchedAt, '2027-01-02T10:00:00+05:30');
  assert.equal(later.json.serverTime.slice(0, 10), '2027-01-09');
  w.time = start + 7.1 * DAY;
  await w.ask('/v1/schedule/12656');
  assert.equal(w.calls.length, 2);

  // RailCore spent for today: RailRadar's monthly requests go before irctc.dev's one-off credits.
  const v = world({ env: KEYS, at: start, replies: [['railradar', json(fixture('railradar-schedule'))]] });
  v.db.sql.exec("UPDATE sources SET day_key='2027-01-02', day_used=100, day_user=100, month_key='2027-01-01', month_used=100 WHERE id='railcore'");
  assert.equal((await v.ask('/v1/schedule/19304')).json.source.id, 'railradar');
  assert.equal(v.calls.length, 1);
});

test('irctc.dev timetables are kept one day', async () => {
  const w = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-schedule'))]] });
  await w.ask('/v1/schedule/26502');
  w.time += 0.9 * DAY;
  await w.ask('/v1/schedule/26502');
  assert.equal(w.calls.length, 1);
  w.time += 0.2 * DAY;
  await w.ask('/v1/schedule/26502');
  assert.equal(w.calls.length, 2);
});

test('live answers are kept two and a half minutes', async () => {
  const w = world({ env: only('RAILCORE_KEY'), replies: [['railcore', json(fixture('railcore-live'))]] });
  await w.ask('/v1/live/12723');
  w.time += 149_000;
  const again = await w.ask('/v1/live/12723');
  assert.equal(w.calls.length, 1);
  assert.equal(again.json.fetchedAt, '2026-12-27T10:00:00+05:30', 'the phone can see how old it is');
  w.time += 2_000;
  await w.ask('/v1/live/12723');
  assert.equal(w.calls.length, 2);
});

test('irctc.dev live answers are never kept: its terms do not allow it', async () => {
  const w = world({ env: only('IRCTCDEV_KEY'), replies: [['irctc.dev', json(fixture('irctcdev-fare'))]] });
  for (let i = 0; i < 2; i++) await w.ask('/v1/fare?train=12558&from=ANVT&to=NKE&class=SL');
  assert.equal(w.calls.length, 2);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM cache').n, 0);
});

test('bad questions are refused before any source is asked', async () => {
  const w = world({ env: KEYS });
  for (const path of ['/v1/live/123', '/v1/live/1234a', '/v1/live/12657?date=2026-02-30', '/v1/live/12657?date=2020-01-01', '/v1/board/TOOLONGCODE', '/v1/board/M%27S', '/v1/coach/abc', '/v1/schedule/0',
    '/v1/between?from=MS&to=MS&date=2027-01-02', '/v1/between?from=MS&to=MDU', '/v1/between?from=MS&date=2027-01-02', '/v1/seats?train=12657&from=MAS&to=SBC&class=SL', '/v1/seats?train=12657&from=MAS&to=SBC&date=2027-01-02&class=ZZ',
    '/v1/fare?train=12657&from=MAS&to=SBC', '/v1/fare?train=12657&from=MAS&to=SBC&class=SL&quota=XX', '/v1/events?since=abc', '/v1/events?since=-1']) {
    const r = await w.ask(path);
    assert.equal(r.status, 400, path);
    assert.equal(r.json.error, 'bad_request');
    assert.ok(r.json.message.length > 5);
  }
  assert.equal(w.calls.length, 0);
  assert.equal((await w.ask('/v1/nothing')).status, 404);
  assert.equal((await w.ask('/v1/health', { method: 'POST', body: {} })).status, 405);
});

test('with no keys at all, every question says so and the rest keeps working', async () => {
  const w = world({ env: { SOURCE_XPOSTS: 'on', SOURCE_XEMBED: 'on' } });
  for (const path of ['/v1/live/12657', '/v1/board/MS', '/v1/coach/12657', '/v1/schedule/12657', '/v1/between?from=MS&to=MDU&date=2027-01-02', '/v1/seats?train=12657&from=MAS&to=SBC&date=2027-01-02&class=SL', '/v1/fare?train=12657&from=MAS&to=SBC&class=SL']) {
    const r = await w.ask(path);
    assert.equal(r.status, 501, path);
    assert.equal(r.json.error, 'not_configured');
    assert.match(r.json.message, /has no key yet/);
  }
  assert.equal(w.calls.length, 0);
  assert.equal((await w.ask('/v1/events')).status, 200);
  const h = await w.ask('/v1/health');
  assert.equal(h.status, 200);
  assert.ok(h.json.data.sources.every((s) => (s.id.startsWith('x-') ? s.state === 'stale' : s.state === 'not_configured')), 'posts on X need no key');
});

test('the private timetable: kept, handed out once per version, replaced and taken away', async () => {
  const w = world(), train = (no) => ({ no, name: 'Made Up Express', stops: [{ c: 'MS', a: null, d: 600 }, { c: 'MDU', a: 1100, d: null }] });
  assert.deepEqual((await w.ask('/v1/timetable')).json.data, { version: null, trains: null }, 'nothing there yet');
  const first = await w.ask('/v1/timetable', { method: 'PUT', body: [train('99901')] });
  assert.equal(first.status, 200);
  const v1 = first.json.data.version;
  assert.match(v1, /^[0-9a-f]{16}$/);
  w.time += 3_600_000;
  const got = await w.ask('/v1/timetable');
  assert.deepEqual(got.json.data, { version: v1, trains: [train('99901')] });
  assert.equal(got.json.fetchedAt, '2026-12-27T10:00:00+05:30', 'the age is the age of the file');
  assert.deepEqual((await w.ask(`/v1/timetable?have=${v1}`)).json.data, { version: v1, trains: null }, 'not sent twice');
  const v2 = (await w.ask('/v1/timetable', { method: 'PUT', body: [train('99901'), train('99902')] })).json.data.version;
  assert.notEqual(v2, v1);
  assert.equal((await w.ask(`/v1/timetable?have=${v1}`)).json.data.trains.length, 2, 'a new edition is sent');
  for (const body of ['', '[]', '{}', 'nonsense', '[{"no":"12"}]', '[{"no":"99901"', `[{"no":"99901","x":"${'x'.repeat(1_500_001)}"}]`]) {
    assert.equal((await w.ask('/v1/timetable', { method: 'PUT', body })).status, 400, body.slice(0, 20));
  }
  assert.equal((await w.ask(`/v1/timetable?have=${v2}`)).json.data.version, v2, 'a wrong file changes nothing');
  assert.deepEqual((await w.ask('/v1/timetable', { method: 'DELETE' })).json.data, { removed: true });
  assert.deepEqual((await w.ask('/v1/timetable', { method: 'DELETE' })).json.data, { removed: false });
  assert.deepEqual((await w.ask(`/v1/timetable?have=${v2}`)).json.data, { version: null, trains: null });
  assert.equal(w.calls.length, 0, 'no railway service is asked');
});
test('a stranger gets no timetable, cannot replace it and learns nothing', async () => {
  const w = world();
  await w.ask('/v1/timetable', { method: 'PUT', body: [{ no: '99901', name: 'Made Up Express' }] });
  for (const method of ['GET', 'PUT', 'DELETE']) for (const token of [null, 'wrong']) {
    const r = await w.ask('/v1/timetable', { method, token, body: method === 'PUT' ? [{ no: '99902' }] : undefined });
    assert.equal(r.status, 401);
    assert.deepEqual(Object.keys(r.json).sort(), ['ok', 'serverTime']);
  }
  assert.equal((await w.ask('/v1/timetable')).json.data.trains[0].no, '99901');
});
