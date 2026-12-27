// Railway posts on X. Every text here is made up in the shape of real ones.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { CRONS } from '../src/cron.js';
import { ACCOUNTS, useful } from '../src/sources/xposts.js';
import { DAY, HOUR, MINUTE } from '../src/time.js';
import { dead, google, html, json, phone, serviceAccount, slow, T0, world } from './kit.js';

const GM = ACCOUNTS[0], MDU = ACCOUNTS.find((a) => a.handle === 'drmmadurai');
const ON = { SOURCE_XPOSTS: 'on', SOURCE_XEMBED: 'on' };
const LATE = 'RESCHEDULING OF TRAIN SERVICE\n\n🚆 TRAIN NO. 12635 Chennai Egmore – Madurai Vaigai Express\n 📅 Scheduled to leave Chennai Egmore at 13.20 hrs on 27th December 2026 (Today)\n ⏱️ Rescheduled to leave at 15.00 hrs (Late by 1 hour 40 mins) due to late running of pairing train.\n\nPlan your journey accordingly. Passengers are requested to note the change.\n\n#SouthernRailway #TrainRescheduled';
let n = 0;
const id = () => String(2136000000000000000n + BigInt(++n));
const fx = (text, { by = GM, at = T0 - 10 * MINUTE, to = null, handle = by.handle, key = id() } = {}) => ({
  type: 'status', id: key, url: `https://x.com/${handle}/status/${key}`, text, created_timestamp: at / 1000,
  author: { id: by.x, screen_name: handle, name: 'Somebody' }, replying_to: to ? { screen_name: to, status: '1' } : null, media: {},
});
const feed = (list, bottom = 'next') => json({ code: 200, results: list, cursor: { top: 't', bottom } });
const broken = json({ code: 500, results: [], cursor: { top: null, bottom: null } }, 500);
const nothingNewer = () => new Response(null, { status: 204 });
const tweet = (text, { by = GM, at = T0 - 10 * MINUTE, handle = by.handle, key = id(), of = null } = {}) => ({ content: { tweet: {
  id_str: key, created_at: new Date(at).toUTCString().replace(/^(\w+), (\d+) (\w+) (\d+) ([\d:]+) GMT$/, '$1 $3 $2 $5 +0000 $4'), full_text: text, user: { id_str: by.x, screen_name: handle }, ...(of ? { retweeted_status: of.content.tweet } : {}),
} } });
const embed = (entries) => () => new Response(`<html><script id="__NEXT_DATA__" type="application/json">${JSON.stringify({ props: { pageProps: { timeline: { entries } } } })}</script></html>`, { status: 200, headers: { 'content-type': 'text/html' } });
const of = (a) => `id:${a.x}/`;
/** Everyone else is quiet; `mine` answers for the General Manager's account. */
const set = (mine, more = []) => [...more, [of(GM), mine], ['api.fxtwitter.com', nothingNewer]];
const tick = async (w, minutes = 5) => { await w.cron(CRONS.tick); w.time += minutes * MINUTE; };

test('a railway post becomes a notice with its own words, its time and a link to it, once', async () => {
  const post = fx(LATE), w = world({ env: ON, replies: set(feed([post, fx('Happy Christmas to all our passengers! May every train journey be special. #Trains')])) });
  await tick(w);
  const [e, ...rest] = await w.events();
  assert.equal(rest.length, 0, 'greetings wake nobody');
  assert.equal(e.kind, 'notice'); assert.equal(e.parsed, false); assert.equal(e.original, LATE);
  assert.deepEqual(e.source, { id: 'gmsr-x', name: 'GM Southern Railway on X', label: 'official', url: post.url });
  assert.equal(e.publishedAt, '2026-12-27T09:50:00+05:30'); assert.equal(e.fetchedAt, '2026-12-27T10:00:00+05:30');
  for (let i = 0; i < 5; i++) await tick(w);
  assert.equal((await w.events()).length, 1);
  assert.match(w.to(of(GM))[1].url, /&since=\d{10}$/, 'later looks ask only for what is newer');
  assert.equal(w.db.one('SELECT COUNT(*) AS n FROM posts').n, 2, 'both are remembered for good');
});

test('the main account every five minutes, each division every fifteen, by number and without any login', async () => {
  const w = world({ env: ON, replies: [['api.fxtwitter.com', nothingNewer]] });
  for (let i = 0; i < 12; i++) await tick(w);
  assert.equal(w.to(of(GM)).length, 12);
  for (const a of ACCOUNTS.slice(1)) assert.equal(w.to(of(a)).length, 4, a.handle);
  assert.equal(w.calls.length, 36);
  for (const c of w.calls) { assert.equal(c.headers.authorization, undefined); assert.equal(c.headers.cookie, undefined); assert.equal(c.headers['user-agent'], 'feed-reader/1.0'); }
  assert.equal((await w.health('x-posts')).state, 'ok');
});

test('phones are woken for a railway post', async () => {
  const sa = await serviceAccount(), w = world({ env: { ...ON, FCM_SERVICE_ACCOUNT: sa.json }, replies: set(feed([fx(LATE)]), [google(), ['fcm.googleapis.com', json({})]]) });
  await phone(w); await tick(w);
  assert.equal(w.to('fcm.googleapis.com').length, 1);
  assert.doesNotMatch(w.to('fcm.googleapis.com')[0].body, /12635|Vaigai/, 'the message itself says nothing');
});

test('only the seven official accounts count, by number: a copycat with the same name does not', async () => {
  const cat = { x: '999999999', handle: 'GMSRailway' };
  const w = world({ env: ON, replies: set(feed([fx(LATE, { by: cat }), fx('Train No. 12635 is cancelled', { by: { x: '1', handle: 'someone' } }), fx('We regret the delay of train 12635', { to: 'passenger1' })])) });
  await tick(w);
  assert.equal((await w.events()).length, 0);
});

test('a post shared by a division is news once, under the name of who wrote it', async () => {
  const post = fx(LATE), w = world({ env: ON, replies: [['api.fxtwitter.com', feed([post])]] });
  for (let i = 0; i < 4; i++) await tick(w);
  const e = await w.events();
  assert.deepEqual(e.map((x) => x.source.id), ['gmsr-x']);
});

test('a renamed account is still read, and the backup follows the new name', async () => {
  const w = world({ env: ON, replies: set(feed([fx(LATE, { handle: 'SR_Official' })])) });
  await tick(w);
  assert.equal((await w.events())[0].source.url.startsWith('https://x.com/SR_Official/status/'), true);
  w.replies = [['api.fxtwitter.com', broken], ['syndication', embed([tweet('Train No. 12636 is cancelled today', { at: w.time - MINUTE, handle: 'SR_Official' })])]];
  await tick(w);
  assert.match(w.to('syndication')[0].url, /screen-name\/SR_Official$/);
  assert.equal((await w.events()).length, 2);
});

test('FxTwitter fails: X\'s own page is used at once, and nothing is told twice when it is back', async () => {
  const key = id(), w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', embed([tweet('Train No. 12636 is cancelled on 28.12.2026 https://t.co/abc', { key })])]] });
  await tick(w);
  let e = await w.events();
  assert.deepEqual(e.map((x) => x.original), ['Train No. 12636 is cancelled on 28.12.2026']);
  assert.equal(e[0].source.id, 'gmsr-x');
  w.time += HOUR; // the rest after three failures is over
  w.replies = set(feed([fx('Train No. 12636 is cancelled on 28.12.2026', { key }), fx('Train No. 12638 is cancelled on 28.12.2026', { at: w.time - 50 * MINUTE })]));
  await tick(w);
  e = await w.events();
  assert.deepEqual(e.map((x) => x.original.slice(10, 15)), ['12636', '12638'], 'what the backup had missed still comes');
});

test('one failed answer is asked again at once, and the backup is left alone', async () => {
  const w = world({ env: ON, replies: set([broken, feed([fx(LATE)])]) });
  await tick(w);
  assert.equal((await w.events()).length, 1);
  assert.equal(w.to(of(GM)).length, 2); assert.equal(w.to('syndication').length, 0);
  assert.equal((await w.health('x-posts')).state, 'ok');
});

test('X\'s page cuts long posts: the whole text is fetched, or waited for, and at last shown as cut', async () => {
  const key = id(), start = LATE.slice(0, 270), long = () => embed([tweet(start + ' https://t.co/abc', { key, at: T0 - MINUTE })]);
  const w = world({ env: { ...ON }, replies: [['/status/', json({ code: 200, status: fx(LATE, { key }) })], ['api.fxtwitter.com', broken], ['syndication', long()]] });
  await tick(w);
  assert.equal((await w.events())[0].original, LATE);

  const v = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', long()]] });
  await tick(v); assert.equal((await v.events()).length, 0, 'five more minutes for the whole text');
  await tick(v); await tick(v); await tick(v);
  const [e] = await v.events();
  assert.ok(e.original.endsWith(' …') && LATE.startsWith(e.original.slice(0, -2)), 'half a word is never shown');
});

test('an old copy of a page is not taken for a quiet account', async () => {
  const w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', embed([tweet('Train No. 12636 is cancelled', { at: T0 - 90 * DAY })])]] });
  await tick(w);
  assert.equal(w.db.all('SELECT * FROM x_accounts').length, 0);
  assert.equal((await w.events()).length, 0);
});

test('trouble of any kind never stops the clock, is asked about less and less, and is over by itself', async () => {
  for (const bad of [broken, json({ code: 404, results: [] }, 404), json({}, 429, { 'retry-after': '60' }), html(403), json({}, 401), slow(), dead(), json({ code: 200, results: [] }), json({ hello: 1 })]) {
    const w = world({ env: ON, replies: [['http', bad]] });
    for (let i = 0; i < 48; i++) await tick(w); // four hours
    const asked = w.to('api.fxtwitter.com').length;
    assert.ok(asked < 60, `asked ${asked} times instead of 144`);
    assert.ok(asked >= 14, `asked ${asked} times: it must notice within a quarter of an hour that it works again`);
    const h = await w.health('x-posts');
    assert.ok(['down', 'quota'].includes(h.state), `${h.state}: ${h.message}`);
    assert.doesNotMatch(h.message, /key/, 'there is no key to look after');
    const b = await w.health('x-embed'); assert.equal(b.state, 'stale'); assert.match(b.message, /^Backup only/);
    w.time += 20 * MINUTE; w.replies = set(feed([fx(LATE, { at: w.time - 3 * HOUR })]));
    await tick(w);
    assert.equal((await w.events()).length, 1, 'a post from the time of the trouble still comes');
    assert.equal((await w.health('x-posts')).state, 'ok');
  }
});

test('many new posts: older pages are read until the last known one', async () => {
  const w = world({ env: ON, replies: set(feed([fx('Welcome', { at: T0 - HOUR })])) });
  await tick(w);
  const t = w.time, page = (a, b) => feed(Array.from({ length: b - a }, (_, i) => fx(`Train No. ${12000 + a + i} is cancelled`, { at: t - (a + i) * MINUTE / 4 })), 'more');
  w.replies = set([page(0, 20), page(20, 40), feed([fx('Welcome', { at: T0 - HOUR })])]);
  await tick(w);
  assert.equal((await w.events()).length, 40);
  assert.match(w.to(of(GM)).at(-1).url, /cursor=more/);
});

test('after days without the server, posts from that time are not lost', async () => {
  const w = world({ env: ON, replies: set(feed([fx('Welcome', { at: T0 - HOUR })])) });
  await tick(w);
  w.time += 4 * DAY;
  w.replies = set(feed([fx('Train No. 12635 is cancelled', { at: w.time - 3 * DAY })]));
  await tick(w);
  assert.equal((await w.events()).length, 1);
});

test('on the very first look only the last day and a half is news', async () => {
  const w = world({ env: ON, replies: set(feed([fx('Train No. 12635 is cancelled', { at: T0 - 2 * DAY }), fx('Train No. 12637 is cancelled', { at: T0 - DAY })])) });
  await tick(w);
  assert.deepEqual((await w.events()).map((e) => e.original), ['Train No. 12637 is cancelled']);
});

test('switched off means not one request', async () => {
  const w = world({ replies: [] });
  for (let i = 0; i < 6; i++) await tick(w);
  assert.equal(w.calls.length, 0);
  const x = world({ env: { SOURCE_XPOSTS: 'off', SOURCE_XEMBED: 'on' }, replies: [['syndication', embed([tweet('Train No. 12636 is cancelled')])]] });
  await tick(x);
  assert.equal(x.to('fxtwitter').length, 0); assert.equal((await x.events()).length, 1);
});

test('the busiest run stays below the free plan\'s 50 database and web requests', async () => {
  const many = (by) => embed(Array.from({ length: 20 }, () => tweet(LATE.slice(0, 275), { by })));
  const w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ...ACCOUNTS.map((a) => [`/${a.handle}`, many(a)])] });
  await w.cron(CRONS.tick);
  assert.ok(w.db.queries + w.calls.length < 50, `${w.db.queries} + ${w.calls.length}`);
});

test('what is worth waking a phone for', () => {
  for (const s of [LATE, 'Additional stoppage at Lalgudi for Train Nos. 16127/16128 with effect from 28.12.2026', 'Two Train Services to be Regulated on 26.12.2026', 'New Year Special Trains! Booking now open',
    'CHANGES IN PATTERN OF TRAIN SERVICES. Line Block/Power Block is permitted at Kodambakkam Yard', 'TEMPORARY CHANGES IN MEMU TRAIN SERVICES!', 'Special Vande Bharat trains will be operated', 'ரயில் எண் 12635 ரத்து']) assert.ok(useful(s), s);
  for (const s of ['Which day is Veer Bal Diwas? #VeerBalDiwas #TrainUpdate', 'Mini Marathon with 160 participants', 'Merry Christmas! 🎄 #SpecialTrains', 'Snow? Vande Bharat has the whole valley covered!', 'E-auction for catering outlets on 28 December 2026']) assert.ok(!useful(s), s);
});
