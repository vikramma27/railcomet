// Keeps a copy of what the server really answers to every question, for the app's own tests to read
// (core/src/test/resources/wire, WireTest.kt). If an answer changes shape, this test fails until the
// copies are written again with:  WIRE=write npm test   and the app must then still be able to read them.
import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { world, fixture, json, KEYS, row, list, phone, serviceAccount, google } from './kit.js';

const DIR = new URL('../../core/src/test/resources/wire/', import.meta.url);
const write = process.env.WIRE === 'write';
const made = new Set();
function keep(name, answer) {
  const at = new URL(`${name}.json`, DIR), text = JSON.stringify(answer, null, 1) + '\n';
  made.add(`${name}.json`);
  if (write) { mkdirSync(DIR, { recursive: true }); writeFileSync(at, text); return; }
  assert.ok(existsSync(at), `${name}: no copy yet`);
  assert.deepEqual(JSON.parse(readFileSync(at, 'utf8')), answer, `${name}: the answer has changed`);
}
const host = { railcore: 'railcore', railradar: 'railradar', irctcdev: 'irctc.dev', tomtom: 'tomtom', 'open-meteo': 'open-meteo' };
const key = { tomtom: 'TOMTOM_KEY', railcore: 'RAILCORE_KEY', railradar: 'RAILRADAR_KEY', irctcdev: 'IRCTCDEV_KEY' };
const alone = (id, what) => world({ env: key[id] ? { [key[id]]: KEYS[key[id]] } : {}, replies: [[host[id], json(fixture(`${id}-${what}`))]] });

const POST = 'RESCHEDULING OF TRAIN SERVICE\n\n🚆 TRAIN NO. 12637 Chennai Egmore – Madurai Pandian Superfast Express\n 📅 Scheduled to leave Chennai Egmore at 21.40 hrs on 27th December 2026 (Today)\n ⏱️ Rescheduled to leave at 00.30 hrs on 28th December 2026 (Tomorrow) (Late by 2 hours 50 mins) due to late running of pairing train.\n\nPlan your journey accordingly.\n\n#SouthernRailway';
const QUESTIONS = [
  ['live', 'railcore', '/v1/live/12723?date=2026-12-26'], ['live', 'railradar', '/v1/live/12002'],
  ['board', 'railcore', '/v1/board/NDLS'], ['board', 'railradar', '/v1/board/INDB'], ['board', 'irctcdev', '/v1/board/GKP'],
  ['coach', 'railcore', '/v1/coach/12656'], ['coach', 'railradar', '/v1/coach/12952'],
  ['pnr', 'irctcdev', '/v1/pnr', { pnr: '1234567890' }],
  ['seats', 'irctcdev', '/v1/seats?train=12557&from=NKE&to=ANVT&date=2027-01-17&class=3A'],
  ['fare', 'railcore', '/v1/fare?train=12656&from=BSL&to=ADI&class=3A'], ['fare', 'irctcdev', '/v1/fare?train=12558&from=ANVT&to=NKE&class=SL&quota=GN'],
  ['way', 'tomtom', '/v1/way', { from: [13.012, 80.214], to: [13.0783, 80.2609], till: '2026-12-27T20:20:00+05:30' }], ['sky', 'open-meteo', '/v1/sky?lat=13.08&lon=80.26'],
  ['schedule', 'railcore', '/v1/schedule/12656'], ['schedule', 'railradar', '/v1/schedule/19304'], ['schedule', 'irctcdev', '/v1/schedule/26502'],
  ['between', 'railcore', '/v1/between?from=BSL&to=ADI&date=2027-01-02'], ['between', 'railradar', '/v1/between?from=UJN&to=INDB&date=2027-01-02'], ['between', 'irctcdev', '/v1/between?from=NDLS&to=GD&date=2027-01-02'],
];

test('every kind of answer, as the app will receive it', async () => {
  for (const [what, id, path, body] of QUESTIONS) {
    const r = await alone(id, what).ask(path, body ? { method: 'POST', body } : {});
    assert.equal(r.status, 200, `${what} from ${id}: ${JSON.stringify(r.json).slice(0, 200)}`);
    keep(`${what}-${id}`, r.json);
  }
  // Two services that hold the same train the other way round.
  const b = fixture('railradar-coach'); b.data.train.number = '12656';
  for (const s of b.data.route) s.coachPosition = 'ENG-S5-S4-S3';
  const a = fixture('railcore-coach'); a.data.coach_position = ['ENG', 'S3', 'S4', 'S5'].map((n, i) => ({ coach_name: n, position_from_engine: i + 1 }));
  keep('coach-two', (await world({ env: { RAILCORE_KEY: KEYS.RAILCORE_KEY, RAILRADAR_KEY: KEYS.RAILRADAR_KEY }, replies: [['railcore', json(a)], ['railradar', json(b)]] }).ask('/v1/coach/12656')).json);
  const all = { ...KEYS, FIREBASE_CLIENT: JSON.stringify({ projectId: 'demo-project', senderId: '1234567890', appId: '1:1234567890:android:abc', apiKey: 'demo-client-key' }), FCM_SERVICE_ACCOUNT: (await serviceAccount()).json };
  const w = world({ env: all, replies: [google(), ['fcm.googleapis.com', json({ name: 'projects/demo-project/messages/1' })], ['irctc.dev', json(list([row('12637'), row('12635', { part: ['TPJ', 'MDU'] })]))]] });
  keep('config', (await w.ask('/v1/config')).json);
  keep('devices', (await phone(w)).json);
  await w.cron('*/15 * * * *');
  // A railway post: made up, in the shape of real ones.
  w.env.SOURCE_XPOSTS = w.env.SOURCE_XEMBED = 'on';
  w.replies.push(['id:3300204362/', json({ code: 200, results: [{ type: 'status', id: '2136849707402142014', text: POST, created_timestamp: w.time / 1000 - 600, author: { id: '3300204362', screen_name: 'GMSRailway' }, replying_to: null }], cursor: {} })], ['fxtwitter', () => new Response(null, { status: 204 })]);
  await w.cron('3,8,13,18,23,28,33,38,43,48,53,58 * * * *');
  const page = (await w.ask('/v1/events')).json;
  assert.equal(page.data.events.length, 3);
  keep('events', page);
  keep('test-push', (await w.ask('/v1/test-push', { method: 'POST', body: { id: 'phone-0001' } })).json);
  keep('health', (await w.ask('/v1/health')).json);
  // A made-up train: the real file is private and never used in a test.
  await w.ask('/v1/timetable', { method: 'PUT', body: [{ no: '99901', name: 'Made Up Express', type: 'EXP', days: '1111100', classes: ['SL'], validFrom: '2026-01-01', validTo: null, src: 'tag2026:0', stops: [{ c: 'MS', a: null, d: 600, km: 0 }, { c: 'MDU', a: 1100, d: null, km: 493 }] }] });
  keep('timetable', (await w.ask('/v1/timetable')).json);
  keep('error-not_configured', (await world().ask('/v1/live/12635')).json);
  keep('error-bad_request', (await world().ask('/v1/live/abc')).json);
});
test('no old copies are left behind', () => {
  if (!write) assert.deepEqual(readdirSync(DIR).sort(), [...made].sort());
});
