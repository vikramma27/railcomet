import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { CRONS, SWEEPS } from '../src/cron.js';
import { DAY, MINUTE, istMinute } from '../src/time.js';
import { html, json, KEYS, list, page, row, slow, T0, world } from './kit.js';

const toml = readFileSync(new URL('../wrangler.toml', import.meta.url), 'utf8');
const at = (hhmm, day = '2026-12-27') => Date.parse(`${day}T${hhmm}:00+05:30`);

test('wrangler.toml and the code agree on the triggers, at most four of them', () => {
  const crons = JSON.parse(/crons\s*=\s*(\[[\s\S]*?\])/.exec(toml)[1].replace(/#.*$/gm, '').replace(/,\s*\]/, ']'));
  assert.deepEqual([...crons].sort(), Object.values(CRONS).sort());
  assert.ok(crons.length <= 4);
  assert.match(toml, /^SR_PERMISSION\s*=\s*"no"/m);
  assert.match(toml, /^name\s*=\s*"railcomet"/m);
  assert.match(toml, /^workers_dev\s*=\s*true/m);
  assert.match(toml, /^preview_urls\s*=\s*false/m);
  assert.doesNotMatch(toml, /account_id/);
});

/** Every minute of one day in India, the way Cloudflare would fire the triggers. */
async function wholeDay(w) {
  for (let m = 0; m < 1440; m++) {
    w.time = at('00:00') + m * MINUTE;
    const utc = new Date(w.time).getUTCMinutes();
    if (utc % 15 === 0) await w.cron(CRONS.list);
    if (utc === 37) await w.cron(CRONS.hour);
    if (utc % 5 === 3) await w.cron(CRONS.tick);
  }
}
test('one day: 73 cancelled lists, 8 RailRadar looks, 1 key check, nothing at Southern Railway', async () => {
  const times = {};
  const note = (name, make) => [name, () => { (times[name] ??= []).push(istMinute(w.time)); return make()(); }];
  const w = world({ env: KEYS, replies: [
    note('irctc.dev', () => json(list([row('12657')]))), note('/trains/between/', () => json({ success: true, data: { from: { code: 'MSB' }, to: { code: 'TBM' }, count: 0, trains: [] } })), note('railradar', () => json({ success: true, data: { summary: { total: 0 }, trains: [] } })), note('indianrailapi', () => json({ ResponseCode: 200 }))] });
  await wholeDay(w);
  assert.equal(times['irctc.dev'].length, 73);
  assert.deepEqual([times['irctc.dev'][0], times['irctc.dev'].at(-1)], [240, 1320]);
  assert.deepEqual(times.railradar, SWEEPS.map((h) => h * 60 + 7));
  assert.equal(times.railradar.length, 8);
  assert.equal(times.indianrailapi.length, 1);
  assert.equal(w.to('indianrailways.gov.in').length, 0);
  // Collecting Chennai's local lists stops while the people still have questions left.
  const lists = times['/trains/between/'].length;
  assert.ok(lists >= 3 && lists <= 12, `${lists} lists`);
  assert.equal(w.calls.length, 82 + lists);
});

test('a trigger that comes a minute or two late still does its job', async () => {
  const w = world({ env: KEYS, at: at('13:17'), replies: [['irctc.dev', json(list([row('12657')]))]] });
  await w.cron(CRONS.list);
  assert.equal(w.calls.length, 1);
});

test('the list can be asked for every 30 or 60 minutes', async () => {
  for (const [every, n] of [['30', 37], ['60', 19], ['7', 73]]) {
    const w = world({ env: { IRCTCDEV_KEY: 'k', CANCELLED_EVERY: every }, replies: [['irctc.dev', json(list([row('12657')]))]] });
    await wholeDay(w);
    assert.equal(w.calls.length, n);
  }
});

test('a source being down never makes a run fail; our own mistakes do show', async () => {
  for (const reply of [slow(), html(500), json({}, 401)]) {
    const w = world({ env: KEYS, replies: [['http', reply]] });
    for (const c of Object.values(CRONS)) await w.cron(c);
  }
  const w = world({ env: KEYS });
  w.db.sql.exec('DROP TABLE lists');
  await assert.rejects(w.cron(CRONS.list));
});

test('health notices silence', async () => {
  const w = world({ env: KEYS, at: at('10:00'), replies: [['irctc.dev', json(list([row('12657')]))]] });
  await w.cron(CRONS.list);
  assert.equal((await w.health('irctcdev')).state, 'ok');
  w.time = at('11:29');
  assert.equal((await w.health('irctcdev')).state, 'ok');
  w.time = at('11:31');
  const h = await w.health('irctcdev');
  assert.equal(h.state, 'stale');
  assert.equal(h.message, 'Nothing new since 10:00 on 2026-12-27');
  w.time = at('02:00', '2026-12-28');
  assert.equal((await w.health('irctcdev')).state, 'ok', 'it is meant to be quiet at night');
});

test('Southern Railway: no permission, no request, whatever the setting says instead', async () => {
  for (const SR_PERMISSION of ['no', undefined, '', 'yes', 'Granted', 'granted ', 'true', 'pending']) {
    const w = world({ env: { ...KEYS, SR_PERMISSION, SOURCE_IRCTCDEV: 'off', SOURCE_RAILRADAR: 'off', SOURCE_INDIANRAILAPI: 'off' } });
    await wholeDay(w);
    assert.equal(w.calls.length, 0, String(SR_PERMISSION));
    const h = await w.health('sr-press');
    assert.equal(h.state, 'not_configured');
    assert.match(h.message, /nothing is requested until then/);
  }
});

const SR = { SR_PERMISSION: 'granted' };
const press = (body = page(), headers = {}) => () => new Response(body, { status: 200, headers: { 'content-type': 'text/html', ...headers } });

test('Southern Railway, once allowed: small conditional requests, new entries as unread notices', async () => {
  const w = world({ env: SR, at: at('10:03'), replies: [['indianrailways', press(page(), { etag: '"v1"', 'last-modified': 'Sun, 27 Dec 2026 04:00:00 GMT' })]] });
  await w.cron(CRONS.tick);
  assert.equal(w.calls.length, 1);
  assert.equal(w.calls[0].url, 'https://sr.indianrailways.gov.in/documents/press-release');
  const e = await w.events();
  assert.equal(e.length, 2, 'the first look brings only what is from today or yesterday');
  assert.deepEqual({ ...e[0], id: null }, {
    id: null, kind: 'notice', trainNo: null, trainName: null, dates: [], from: null, to: null, skips: [], delayMin: null, newTime: null,
    text: 'Changes in pattern of train services due to engineering works in Salem Division & Erode yard', original: 'Changes in pattern of train services due to engineering works in Salem Division & Erode yard',
    source: { id: 'sr-press', name: 'Southern Railway', label: 'official', url: 'https://sr.indianrailways.gov.in/documents/press-release/pr-1201.pdf' },
    otherSources: [], publishedAt: '2026-12-27T00:00:00+05:30', fetchedAt: '2026-12-27T10:03:00+05:30', replaces: null, parsed: false,
  });

  w.time += 5 * MINUTE;
  w.replies = [['indianrailways', () => new Response(null, { status: 304 })]];
  await w.cron(CRONS.tick);
  assert.deepEqual([w.calls[1].headers['if-none-match'], w.calls[1].headers['if-modified-since']], ['"v1"', 'Sun, 27 Dec 2026 04:00:00 GMT']);
  assert.equal((await w.health('sr-press')).state, 'ok');
  assert.equal((await w.events()).length, 2);

  w.time += 5 * MINUTE;
  const newer = page().replace('<tr><td>27-12-2026', '<tr><td>27-12-2026</td><td><a href="/documents/press-release/pr-1202.pdf">Train No. 16127 diverted</a></td></tr><tr><td>27-12-2026')
    .replace('Mail partially cancelled', 'Mail fully cancelled (corrected)');
  w.replies = [['indianrailways', press(newer)]];
  await w.cron(CRONS.tick);
  const all = await w.events();
  assert.equal(all.length, 4);
  assert.equal(all[2].original, 'Train No. 16127 diverted');
  assert.equal(all[3].replaces, e[1].id, 'a re-worded entry points at the one it corrects');
});

test('Southern Railway: a page that fails or is not what we expect brings no events', async () => {
  for (const reply of [html(200), html(403), html(503), slow(), press('<html><body><ul></ul></body></html>'), press('<table><tr><td><a href="https://evil.example/press/x.pdf">A press release from elsewhere</a></td></tr></table>')]) {
    const w = world({ env: SR, at: at('10:03'), replies: [['indianrailways', reply]] });
    await w.cron(CRONS.tick);
    assert.equal((await w.events()).length, 0);
    assert.equal((await w.health('sr-press')).state, 'down');
  }
});

test('a day at Southern Railway is at most 288 small requests', async () => {
  const w = world({ env: SR, replies: [['indianrailways', press()]] });
  await wholeDay(w);
  assert.equal(w.calls.length, 288);
  assert.ok(T0 && DAY);
});
