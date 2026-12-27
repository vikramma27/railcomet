// A PNR and the keys must leave no trace: not in a log, a table, a push or an error.
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { test } from 'node:test';
import { dead, fixture, google, html, json, KEYS, phone, serviceAccount, slow, TOKEN, world } from './kit.js';

const PNR = '4837261950';
const withPnr = (name) => { const b = fixture(name); if (b.data.pnr) b.data.pnr = PNR; else b.data.pnrNumber = PNR; return json(b); };

/** Everything written to the console or to stdout while `work` runs. */
async function heard(work) {
  const said = [], keep = {}, out = process.stdout.write, err = process.stderr.write;
  for (const k of ['log', 'info', 'warn', 'error', 'debug', 'trace', 'dir']) { keep[k] = console[k]; console[k] = (...a) => said.push(a.map(String).join(' ')); }
  process.stdout.write = process.stderr.write = (t) => { said.push(String(t)); return true; };
  try { await work(); } finally { Object.assign(console, keep); process.stdout.write = out; process.stderr.write = err; }
  return said.join('\n');
}
const dump = (w) => ['sources', 'events', 'lists', 'devices', 'cache', 'kv', 'files'].map((t) => JSON.stringify(w.db.all(`SELECT * FROM ${t}`))).join('\n');

test('a PNR is never logged, stored, cached or pushed, whatever the sources answer', async () => {
  const echo = json({ success: false, code: 'BAD', error: { code: 'BAD', message: `PNR ${PNR} is wrong` }, message: `PNR ${PNR}` }, 400);
  const replies = [withPnr('railradar-pnr'), withPnr('irctcdev-pnr'), echo, json({ data: PNR }), json({}, 404), json({}, 429), html(500), slow(), () => { throw new Error(`https://api.example/pnr/${PNR}`); }, dead()];
  const account = (await serviceAccount()).json;
  for (const reply of replies) {
    const w = world({ env: { ...KEYS, FCM_SERVICE_ACCOUNT: account }, replies: [google(), ['fcm', json({})], ['http', reply]] });
    await phone(w);
    let answer;
    const said = await heard(async () => {
      answer = await w.ask('/v1/pnr', { method: 'POST', body: { pnr: PNR } });
      await w.ask('/v1/pnr', { method: 'POST', body: { pnr: PNR } });
      for (const c of ['*/15 * * * *', '37 * * * *', '3,8,13,18,23,28,33,38,43,48,53,58 * * * *']) await w.cron(c);
    });
    assert.ok(!said.includes(PNR));
    assert.ok(!w.db.written.join('\n').includes(PNR), 'never even handed to the database');
    assert.ok(!dump(w).includes(PNR));
    assert.ok(w.to('google').every((c) => !String(c.body).includes(PNR)));
    assert.ok(!JSON.stringify(answer.json).includes(PNR), 'not repeated in the answer either');
    assert.equal(w.db.one('SELECT COUNT(*) AS n FROM cache').n, 0);
  }
});

test('a PNR in the address is refused and asked of nobody', async () => {
  const w = world({ env: KEYS });
  assert.equal((await w.ask(`/v1/pnr/${PNR}`, { method: 'POST', body: {} })).status, 404);
  assert.equal((await w.ask(`/v1/pnr?pnr=${PNR}`)).status, 405);
  assert.equal((await w.ask(`/v1/pnr?pnr=${PNR}`, { method: 'POST', body: {} })).status, 400);
  assert.equal(w.calls.length, 0);
  assert.ok(!w.db.written.join('\n').includes(PNR));
});

test('keys, the app token and phone tokens never show in an answer, a log or, for keys, the database', async () => {
  const secrets = [...Object.values(KEYS), TOKEN];
  const w = world({ env: KEYS, at: Date.parse('2026-12-27T03:07:00+05:30'), replies: [['http', dead()]] });
  await phone(w);
  const answers = [];
  const said = await heard(async () => {
    for (const p of ['/v1/live/12657', '/v1/board/MS', '/v1/coach/12657', '/v1/schedule/12657', '/v1/health', '/v1/config']) answers.push(JSON.stringify((await w.ask(p)).json));
    await w.cron('37 * * * *');
    answers.push(JSON.stringify((await w.ask('/v1/health')).json));
  });
  assert.equal(w.to('indianrailapi').length, 1, 'the one with its key in the address was asked');
  for (const s of secrets) {
    assert.ok(!said.includes(s));
    assert.ok(!answers.join('\n').includes(s));
    assert.ok(!w.db.written.join('\n').includes(s));
  }
  assert.ok(!answers.join('\n').includes('push-token-of-phone'));
  assert.ok(!answers.join('\n').includes('secret.example'), "a source's own error text is never passed on");
});

test('the code has no logging at all, and Cloudflare keeps no request log', () => {
  const dir = new URL('../src/', import.meta.url);
  const files = readdirSync(dir, { recursive: true }).filter((f) => String(f).endsWith('.js'));
  assert.ok(files.length > 15);
  for (const f of files) assert.doesNotMatch(readFileSync(new URL(String(f).replace(/\\/g, '/'), dir), 'utf8'), /\bconsole\s*\./, String(f));
  assert.match(readFileSync(new URL('../wrangler.toml', import.meta.url), 'utf8'), /\[observability\][\s\S]*?enabled\s*=\s*false/);
});

test('the example settings file holds names only', () => {
  const lines = readFileSync(new URL('../.dev.vars.example', import.meta.url), 'utf8').split(/\r?\n/).filter((l) => l && !l.startsWith('#'));
  assert.deepEqual(lines.map((l) => l.split('=')[0]).sort(), ['APP_TOKEN', 'FCM_SERVICE_ACCOUNT', 'FIREBASE_CLIENT', 'INDIANRAILAPI_KEY', 'IRCTCDEV_KEY', 'RAILCORE_KEY', 'RAILKIT_KEY', 'RAILRADAR_KEY']);
  for (const l of lines) assert.match(l, /=("")?$/);
});
