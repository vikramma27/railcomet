// Railway posts on X. Every text here is made up in the shape of real ones.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { CRONS } from '../src/cron.js';
import { ACCOUNTS, due, useful } from '../src/sources/xposts.js';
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

test('the main account every five minutes, each division every fifteen, all by number and without any login', async () => {
  const w = world({ env: ON, replies: [['api.fxtwitter.com', nothingNewer]] });
  for (let i = 0; i < 4; i++) await tick(w);
  for (const a of ACCOUNTS) assert.ok(w.to(of(a)).length > 0, `${a.handle} is read within the first quarter of an hour`);
  w.calls.length = 0;
  for (let i = 0; i < 12; i++) await tick(w);
  assert.equal(w.to(of(GM)).length, 12);
  for (const a of ACCOUNTS) assert.equal(w.to(of(a)).length, 60 / a.every, a.handle);
  assert.equal(w.calls.length, ACCOUNTS.reduce((s, a) => s + 60 / a.every, 0));
  for (const c of w.calls) { assert.equal(c.headers.authorization, undefined); assert.equal(c.headers.cookie, undefined); assert.equal(c.headers['user-agent'], 'feed-reader/1.0'); }
  assert.equal((await w.health('x-posts')).state, 'ok');
});

test('phones are woken for a railway post', async () => {
  const sa = await serviceAccount(), w = world({ env: { ...ON, FCM_SERVICE_ACCOUNT: sa.json }, replies: set(feed([fx(LATE)]), [google(), ['fcm.googleapis.com', json({})]]) });
  await phone(w); await tick(w);
  assert.equal(w.to('fcm.googleapis.com').length, 1);
  assert.doesNotMatch(w.to('fcm.googleapis.com')[0].body, /12635|Vaigai/, 'the message itself says nothing');
});

test('only the chosen accounts count, by number: a copycat with the same name does not', async () => {
  const cat = { x: '999999999', handle: 'GMSRailway' };
  const w = world({ env: ON, replies: set(feed([fx(LATE, { by: cat }), fx('Train No. 12635 is cancelled', { by: { x: '1', handle: 'someone' } }), fx('We regret the delay of train 12635', { to: 'passenger1' })])) });
  await tick(w);
  assert.equal((await w.events()).length, 0);
});

test('Southern Railway is always read first and every time, and no run has more than six accounts to ask', () => {
  for (let i = 0; i < 12; i++) { const l = due(T0 + i * 5 * MINUTE); assert.equal(l[0].handle, 'GMSRailway'); assert.ok(l.length <= 5, `${l.length}`); }
  assert.deepEqual(ACCOUNTS.filter((a) => a.label === 'official').map((a) => a.handle), ['GMSRailway', 'DrmChennai', 'drmmadurai', 'DRMTPJ', 'SalemDRM', 'drm_tvc', 'DRMPalghat', 'cmrlofficial']);
  assert.equal(new Set(ACCOUNTS.map((a) => a.id)).size, ACCOUNTS.length); assert.equal(new Set(ACCOUNTS.map((a) => a.x)).size, ACCOUNTS.length);
});

test('an account whose turn failed is asked again five minutes later, the longest waiting first', () => {
  const read = new Map(ACCOUNTS.map((a) => [a.x, T0 - MINUTE])), usual = due(T0, read).map((a) => a.handle);
  assert.deepEqual(usual, due(T0).map((a) => a.handle), 'nobody is late, so nobody is asked out of turn');
  const [one, two] = ACCOUNTS.filter((a) => !usual.includes(a.handle));
  read.set(one.x, T0 - 25 * MINUTE); read.delete(two.x);
  assert.deepEqual(due(T0, read).map((a) => a.handle), [usual[0], two.handle, one.handle, ...usual.slice(1)].slice(0, 5));
  assert.equal(due(T0, new Map([['1', 1]])).length, 5, 'however many are late');
});

test('an account that is not the railway\'s own is always marked, and only its news about our region counts', async () => {
  const fan = ACCOUNTS.find((a) => a.handle === 'TNRailinfo'), late = 'சேலம் எக்ஸ்பிரஸ் (22153) இன்று இரவு 2 மணி 5 நிமி. தாமதம்!\n\nசென்னை எழும்பூரிலிருந்து புறப்படும் நேரத்தில் மாற்றம்';
  const w = world({ env: ON, replies: [[of(fan), feed([fx(late, { by: fan }), fx('Train 12951 Mumbai - Delhi Rajdhani rescheduled today', { by: fan }), fx('வந்தே பாரத் (22416) கதவருகே வைரலாகும் வீடியோ! 🚆 சென்னை', { by: fan })])], ['api.fxtwitter.com', nothingNewer]] });
  await tick(w);
  const l = await w.events();
  assert.deepEqual(l.map((e) => e.original), [late]);
  assert.deepEqual(l[0].source, { id: 'tnri-x', name: 'Tamil Nadu Railway Info on X', label: 'unconfirmed', url: l[0].source.url });
  assert.equal(l[0].kind, 'notice'); assert.equal(l[0].parsed, false);
});

test('a post of the railway that somebody else shares keeps the railway\'s name', async () => {
  const fan = ACCOUNTS.find((a) => a.handle === 'TNRailinfo'), post = fx(LATE), w = world({ env: ON, replies: [[of(fan), feed([post])], ['api.fxtwitter.com', nothingNewer]] });
  await tick(w);
  assert.deepEqual((await w.events()).map((e) => [e.source.id, e.source.label]), [['gmsr-x', 'official']]);
});

test('which posts of the metro and of others are news', () => {
  const metro = ACCOUNTS.find((a) => a.handle === 'cmrlofficial'), fan = ACCOUNTS.find((a) => a.handle === 'TNRailinfo');
  for (const s of ['Train services on the Yellow Line are delayed due to a technical issue', 'Metro trains will follow the Sunday timetable tomorrow', 'Metro trains will run at modified frequencies on 1 January']) assert.ok(metro.wants(s), s);
  for (const s of ['Win passes in our New Year quiz', 'Art show at the metro station today']) assert.ok(!metro.wants(s), s);
  for (const s of ['தாம்பரம் ↔ திருச்சி சிறப்பு MEMU (06193/06194) ரயில்', 'Trichy - Palakkad Town Express (16843) will stop short at Ingur tomorrow, change in train service']) assert.ok(fan.wants(s), s);
  for (const s of ['Mumbai local trains delayed', 'புதிய ரயில் பெட்டிகளின் படங்கள் மதுரை 12635', 'மதுரைக்கு சிறப்பு ரயில் வருமா? 12635', 'சென்னை நிலையத்தில் கூடுதல் மேம்பாட்டுப் பணிக்கு டெண்டர்! 12635', 'புதிய திட்டம்: தாம்பரம்\n\n12635 ரயில் தாமதம்']) assert.ok(!fan.wants(s), s);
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

test('a service that fails at random is asked again in every round, not less and less', async () => {
  const w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', json({}, 429)]] });
  for (let i = 0; i < 4; i++) { const before = w.to('api.fxtwitter.com').length; await tick(w); assert.equal(w.to('api.fxtwitter.com').length - before, 3, `round ${i + 1}`); }
  w.replies = set([broken, broken, feed([fx(LATE, { at: w.time - 18 * MINUTE })])]);
  await tick(w);
  assert.equal((await w.health('x-posts')).state, 'ok', 'the third question is answered');
  w.replies = [['api.fxtwitter.com', broken], ['syndication', json({}, 429)]];
  await tick(w); const h = await w.health('x-posts'); assert.equal(h.state, 'ok', 'a few minutes without an answer are no outage'); assert.match(h.message, /asked again/);
  for (let i = 0; i < 7; i++) await tick(w);
  assert.equal((await w.health('x-posts')).state, 'down', 'after half an hour it is one');
});

test('"too often" is over with the minute, however much went wrong before', async () => {
  const w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', json({}, 429)]] });
  await tick(w); await tick(w);
  w.replies = [['api.fxtwitter.com', json({}, 429)], ['syndication', json({}, 429)]];
  for (let i = 0; i < 6; i++) { const before = w.to(of(GM)).length, all = w.to('api.fxtwitter.com').length; await tick(w); assert.equal(w.to(of(GM)).length - before, 1, `round ${i + 1}: the main account is asked about`); assert.equal(w.to('api.fxtwitter.com').length - all, 1, 'and nobody else'); }
  w.replies = set(feed([fx(LATE, { at: w.time - 18 * MINUTE })]));
  await tick(w);
  assert.equal((await w.events()).length, 1, 'read five minutes later, not a quarter of an hour');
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
    assert.ok(asked < 65, `asked ${asked} times instead of 144`);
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
  for (let i = 0; i < 6; i++, w.time += 5 * MINUTE) {
    const before = w.db.queries + w.calls.length;
    await w.cron(CRONS.tick);
    assert.ok(w.db.queries + w.calls.length - before < 46, `${w.db.queries + w.calls.length - before}`);
  }
  // Everything works, and everybody has much to say at once.
  const v = world({ env: ON, replies: ACCOUNTS.map((a) => [of(a), [feed(Array.from({ length: 20 }, () => fx(LATE, { by: a })), 'more'), feed(Array.from({ length: 20 }, () => fx(LATE, { by: a })), null)]]) });
  for (let i = 0; i < 6; i++, v.time += 5 * MINUTE) { const before = v.db.queries + v.calls.length; await v.cron(CRONS.tick); assert.ok(v.db.queries + v.calls.length - before < 46, `${v.db.queries + v.calls.length - before}`); }
});

test('what is worth waking a phone for', () => {
  for (const s of [LATE, 'Additional stoppage at Lalgudi for Train Nos. 16127/16128 with effect from 28.12.2026', 'Two Train Services to be Regulated on 26.12.2026', 'New Year Special Trains! Booking now open',
    'CHANGES IN PATTERN OF TRAIN SERVICES. Line Block/Power Block is permitted at Kodambakkam Yard', 'TEMPORARY CHANGES IN MEMU TRAIN SERVICES!', 'Special Vande Bharat trains will be operated', 'ரயில் எண் 12635 ரத்து']) assert.ok(useful(s), s);
  for (const s of ['Which day is Veer Bal Diwas? #VeerBalDiwas #TrainUpdate', 'Mini Marathon with 160 participants', 'Merry Christmas! 🎄 #SpecialTrains', 'Snow? Vande Bharat has the whole valley covered!', 'E-auction for catering outlets on 28 December 2026']) assert.ok(!useful(s), s);
});

test('the pictures of a post are named in the notice and passed on by this server, and nothing else is', async () => {
  const at = (n, q = '?name=orig') => ({ type: 'photo', url: `https://pbs.twimg.com/media/${n}.jpg${q}`, width: 1254, height: 1254 });
  const post = { ...fx('New Year special trains will be operated to clear the extra rush of passengers.'), media: { photos: [at('Har9pDfaMAAHp3w'), { url: 'https://elsewhere.example/media/abcdefgh.jpg' }, at('Har9pztaAAAc6N8', '')] } };
  const picture = () => new Response(new Uint8Array([255, 216, 1, 2]), { status: 200, headers: { 'content-type': 'image/jpeg' } });
  const w = world({ env: ON, replies: set(feed([post, fx(LATE)]), [['pbs.twimg.com', picture]]) });
  await tick(w);
  const l = await w.events(), e = l.find((x) => x.pics), plain = l.find((x) => !x.pics);
  assert.deepEqual(e.pics, ['Har9pDfaMAAHp3w.jpg', 'Har9pztaAAAc6N8.jpg']); assert.ok(plain && !('pics' in plain));
  const r = await w.ask(`/v1/pic/${e.id}/1`);
  assert.equal(r.status, 200); assert.equal(r.headers.get('content-type'), 'image/jpeg'); assert.deepEqual([...r.bytes], [255, 216, 1, 2]);
  assert.equal(w.to('pbs.twimg.com')[0].url, 'https://pbs.twimg.com/media/Har9pztaAAAc6N8.jpg?name=large');
  assert.doesNotMatch(JSON.stringify(w.to('pbs.twimg.com')[0].headers), /Bearer|railcomet/, 'X learns nothing about who asks');
  for (const p of [`/v1/pic/${e.id}/2`, `/v1/pic/${plain.id}/0`, `/v1/pic/${'0'.repeat(64)}/0`, '/v1/pic/../etc/0']) assert.equal((await w.ask(p)).status, 404, p);
  assert.equal((await w.ask(`/v1/pic/${e.id}/0`, { token: null })).status, 401);
  w.replies = [['pbs.twimg.com', html()]]; assert.equal((await w.ask(`/v1/pic/${e.id}/0`)).status, 503, 'a web page is no picture');
  w.replies = [['pbs.twimg.com', dead()]]; assert.equal((await w.ask(`/v1/pic/${e.id}/0`)).status, 503);
});

test('the backup page names its pictures too', async () => {
  const t = tweet('Special trains between Chennai Egmore and Madurai', { at: T0 - MINUTE }); t.content.tweet.extended_entities = { media: [{ type: 'photo', media_url_https: 'https://pbs.twimg.com/media/HaoqD84bUAAjThf.jpg' }, { type: 'video', media_url_https: 'https://pbs.twimg.com/media/Video12345.jpg' }] };
  const w = world({ env: ON, replies: [['api.fxtwitter.com', broken], ['syndication', embed([t])]] });
  await tick(w); assert.deepEqual((await w.events())[0].pics, ['HaoqD84bUAAjThf.jpg']);
});
