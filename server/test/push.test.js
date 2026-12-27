import assert from 'node:assert/strict';
import { before, test } from 'node:test';
import { MOST } from '../src/events.js';
import { HOUR, MINUTE } from '../src/time.js';
import { dead, google, json, KEYS, list, phone, row, serviceAccount, slow, T0, world } from './kit.js';

const LIST = '*/15 * * * *', TICK = '3,8,13,18,23,28,33,38,43,48,53,58 * * * *';
let account;
before(async () => { account = await serviceAccount(); });
const env = (more) => ({ FCM_SERVICE_ACCOUNT: account.json, IRCTCDEV_KEY: KEYS.IRCTCDEV_KEY, ...more });
const sent = json({ name: 'projects/demo-project/messages/1' });
const error = (status, code, headers) => json({ error: { code: status, status: 'X', details: [{ '@type': 'type.googleapis.com/google.firebase.fcm.v1.FcmError', errorCode: code }] } }, status, headers);
const news = (...trains) => ['cancelled', json(list(trains.map((t) => row(t))))];
const messages = (w) => w.to('fcm.googleapis.com').map((c) => JSON.parse(c.body).message);
const test1 = (w) => w.ask('/v1/test-push', { method: 'POST', body: { id: 'phone-0001' } });

test('the pass for Google is a correctly signed RS256 JWT', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', sent]] });
  await phone(w);
  assert.equal((await test1(w)).status, 200);
  const call = w.to('oauth2.googleapis.com')[0];
  const form = new URLSearchParams(call.body);
  assert.equal(form.get('grant_type'), 'urn:ietf:params:oauth:grant-type:jwt-bearer');
  const [h, c, s] = form.get('assertion').split('.');
  const read = (x) => JSON.parse(Buffer.from(x, 'base64url').toString());
  assert.deepEqual(read(h), { alg: 'RS256', typ: 'JWT' });
  assert.deepEqual(read(c), { iss: 'push@demo-project.iam.gserviceaccount.com', scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: 'https://oauth2.googleapis.com/token', iat: T0 / 1000, exp: T0 / 1000 + 3600 });
  assert.equal(await crypto.subtle.verify('RSASSA-PKCS1-v1_5', account.publicKey, Buffer.from(s, 'base64url'), Buffer.from(`${h}.${c}`)), true);
  assert.equal(await crypto.subtle.verify('RSASSA-PKCS1-v1_5', account.publicKey, Buffer.from(s, 'base64url'), Buffer.from(`${h}.${c}x`)), false);
});

test('one data-only, high-priority message per phone, however many events', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', sent], news('12657', '16127', '12631')] });
  for (const n of [1, 2, 3]) await phone(w, n);
  await w.cron(LIST);
  const m = messages(w);
  assert.equal(m.length, 3);
  assert.equal(w.to('fcm')[0].url, 'https://fcm.googleapis.com/v1/projects/demo-project/messages:send');
  assert.equal(w.to('fcm')[0].headers.authorization, 'Bearer ya29.access');
  assert.deepEqual(m[0], { token: 'push-token-of-phone-1-xyz', data: { type: 'events', cursor: '3', count: '3' }, android: { priority: 'HIGH', ttl: '86400s', collapse_key: 'events-now' } });
  assert.equal(w.to('oauth2').length, 1);
  w.time += 15 * MINUTE;
  await w.cron(LIST); await w.cron(TICK);
  assert.equal(messages(w).length, 3, 'no news, no message');
});

test('only news that somebody waits for wakes a sleeping phone', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', [sent, sent, json({}, 503), sent]], ['cancelled', [json(list([row('12309')])), json(list([row('12309'), row('12637')])), json(list([row('12309'), row('12637'), row('12311')]))]]] });
  await phone(w);
  const kind = () => messages(w).map((m) => [m.android.priority, m.android.collapse_key]);
  await w.cron(LIST);
  assert.deepEqual(kind(), [['NORMAL', 'events']], 'a train in the north');
  w.time += 15 * MINUTE; await w.cron(LIST);
  assert.deepEqual(kind()[1], ['HIGH', 'events-now'], 'the Pandian Express');
  w.time += 15 * MINUTE; await w.cron(LIST);
  assert.deepEqual(kind()[2], ['NORMAL', 'events'], 'and quiet again after that');
  const { urgent } = await import('../src/events.js');
  const by = (label, kind, original, trainNo = null) => urgent({ kind, original, trainNo, source: { label } });
  assert.equal(by('unconfirmed', 'notice', 'மதுரை சிறப்பு ரயில் அறிவிப்பு'), true); assert.equal(by('official', 'notice', 'Train No. 12635 diverted'), true);
  assert.equal(by('unconfirmed', 'notice', 'Line block near Kodambakkam'), false); assert.equal(by('unconfirmed', 'cancelled', 'archive', '12637'), false); assert.equal(by('third_party', 'special', 'x', '01019'), true);
});

test('a test message has no other content', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', sent]] });
  assert.equal((await test1(w)).status, 404);
  await phone(w);
  assert.deepEqual((await test1(w)).json.data, { sent: true });
  assert.deepEqual(messages(w)[0].data, { type: 'test' });
});

test("Google's access token is kept for just under its life", async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', sent]] });
  await phone(w);
  await test1(w); w.time += 54 * MINUTE; await test1(w);
  assert.equal(w.to('oauth2').length, 1);
  w.time += 2 * MINUTE; await test1(w);
  assert.equal(w.to('oauth2').length, 2);
});

test('a phone Firebase no longer knows is forgotten', async () => {
  for (const reply of [error(404, 'UNREGISTERED'), json({}, 404)]) {
    const w = world({ env: env(), replies: [google(), ['fcm', [reply, sent]], news('12657')] });
    await phone(w, 1); await phone(w, 2);
    await w.cron(LIST);
    assert.deepEqual(w.db.all('SELECT id FROM devices').map((d) => d.id), ['phone-0002']);
    assert.equal(messages(w).length, 2);
  }
  const w = world({ env: env(), replies: [google(), ['fcm', error(404, 'UNREGISTERED')]] });
  await phone(w);
  const r = await test1(w);
  assert.equal(r.status, 404);
  assert.match(r.json.message, /register again/);
});

for (const [name, reply] of [['429', error(429, 'QUOTA_EXCEEDED')], ['500', error(500, 'INTERNAL')], ['503', error(503, 'UNAVAILABLE')], ['silence', slow()], ['no network', dead()]]) {
  test(`${name} from Firebase: kept and sent later, with everything owed since`, async () => {
    const w = world({ env: env(), replies: [google(), ['fcm', [reply, sent]], ['cancelled', [json(list([row('12657')])), json(list([row('12657'), row('16127')]))]]] });
    await phone(w);
    await w.cron(LIST);
    const d = w.db.one('SELECT * FROM devices');
    assert.deepEqual([d.pending, d.fails], [1, 1]);
    assert.ok(d.retry_at > w.time);
    await w.cron(TICK);
    assert.equal(messages(w).length, 1, 'not before its time');
    w.time += 15 * MINUTE;
    await w.cron(LIST);
    assert.deepEqual(messages(w)[1].data, { type: 'events', cursor: '2', count: '2' });
    assert.deepEqual([w.db.one('SELECT * FROM devices').pending, w.db.one('SELECT * FROM devices').fails], [0, 0]);
  });
}

test('Firebase naming a time is obeyed', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', error(503, 'UNAVAILABLE', { 'retry-after': '1200' })], news('12657')] });
  await phone(w);
  await w.cron(LIST);
  assert.equal(w.db.one('SELECT retry_at FROM devices').retry_at, w.time + 20 * MINUTE);
});

test('a message Firebase will not take does not cost the phone its place', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', error(400, 'INVALID_ARGUMENT')]] });
  await phone(w);
  assert.equal((await test1(w)).status, 503);
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM devices').n, 1);
});

test('an access token withdrawn early is replaced once', async () => {
  const w = world({ env: env(), replies: [google(), ['fcm', [json({}, 401), sent]]] });
  await phone(w);
  assert.equal((await test1(w)).status, 200);
  assert.equal(w.to('oauth2').length, 2);
  const v = world({ env: env(), replies: [google(), ['fcm', json({}, 401)]] });
  await phone(v);
  assert.equal((await test1(v)).status, 503);
  assert.equal(v.to('fcm').length, 2, 'no endless loop');
  assert.equal((await v.ask('/v1/health')).json.data.push.state, 'needs_attention');
});

test('a refused service account shows in health, rests, and a new one is tried at once', async () => {
  const w = world({ env: env(), replies: [['oauth2', json({ error: 'invalid_grant' }, 400)], ['fcm', sent], news('12657')] });
  await phone(w);
  await w.cron(LIST);
  const push = async () => (await w.ask('/v1/health')).json.data.push;
  assert.equal((await push()).state, 'needs_attention');
  w.time += HOUR; await w.cron(TICK);
  assert.equal(w.to('oauth2').length, 1);
  assert.equal(w.db.one('SELECT pending FROM devices').pending, 1, 'nothing is lost meanwhile');
  w.env.FCM_SERVICE_ACCOUNT = (await serviceAccount()).json;
  w.replies[0] = google();
  await w.cron(TICK);
  assert.equal(messages(w).length, 1);
  assert.equal((await push()).state, 'ok');
});

test('no service account, a broken one, or one of another project: said plainly, nothing sent', async () => {
  const other = JSON.stringify({ projectId: 'another', senderId: '1', appId: 'a', apiKey: 'k' });
  for (const [more, state, say] of [[{ FCM_SERVICE_ACCOUNT: undefined }, 'not_configured', /not saved yet/], [{ FCM_SERVICE_ACCOUNT: '{"a":1}' }, 'needs_attention', /complete JSON/], [{ FIREBASE_CLIENT: other }, 'needs_attention', /different projects/]]) {
    const w = world({ env: env(more), replies: [google(), ['fcm', sent], news('12657')] });
    await phone(w);
    await w.cron(LIST);
    assert.equal((await test1(w)).status, 501);
    assert.equal(w.to('google').length, 0);
    const p = (await w.ask('/v1/health')).json.data.push;
    assert.equal(p.state, state);
    assert.match(p.message, say);
    assert.equal((await w.events()).length, 1, 'news is still collected');
  }
});

test('after a very long list the messages go out with the next tick', async () => {
  const many = Array.from({ length: 1500 }, (_, i) => row(String(11000 + i)));
  const w = world({ env: env(), replies: [google(), ['fcm', sent], ['cancelled', json(list(many))]] });
  await phone(w);
  await w.cron(LIST);
  assert.equal(messages(w).length, 0);
  w.time += 3 * MINUTE;
  await w.cron(TICK);
  assert.deepEqual(messages(w).map((m) => m.data.count), [String(MOST)]);
});
