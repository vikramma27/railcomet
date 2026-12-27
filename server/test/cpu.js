// How much processor time the heaviest work takes, measured here in Node. Cloudflare's machines
// and meter differ, so read these as an estimate only. The free plan allows 10 ms per run.
import { fixture, json, KEYS, list, row, serviceAccount, google, phone, world } from './kit.js';

const LIST = '*/15 * * * *', HOUR = '37 * * * *', TICK = '3,8,13,18,23,28,33,38,43,48,53,58 * * * *';
const ROUNDS = 60;
const trains = Array.from({ length: 1500 }, (_, i) => row(String(11000 + i * 5), { part: i % 3 ? ['MAS', 'AJJ'] : null }));

/** Processor time of `work`, less the time spent inside the pretend database and internet. */
async function measure(name, prepare, work) {
  const took = [];
  for (let i = 0; i < ROUNDS; i++) {
    const w = await prepare(i);
    let outside = 0;
    const timed = (o, k) => { const f = o[k]; o[k] = function (...a) { const t = performance.now(); try { return f.apply(this, a); } finally { outside += performance.now() - t; } }; };
    timed(w.db, 'batch');
    const { prepare: make } = w.db;
    w.db.prepare = function (...a) {
      const wrap = (s) => ({ ...s, bind: (...b) => wrap(s.bind(...b)), run_() { const t = performance.now(); try { return s.run_(); } finally { outside += performance.now() - t; } },
        async all() { return { success: true, results: this.run_(), meta: {} }; }, async run() { return this.all(); }, async first() { return this.run_()[0] ?? null; } });
      return wrap(make.apply(this, a));
    };
    const t = performance.now();
    await work(w);
    took.push(performance.now() - t - outside);
  }
  took.splice(0, 10); // while Node is still warming up
  took.sort((a, b) => a - b);
  console.log(`${name.padEnd(62)} middle ${took[took.length >> 1].toFixed(2)} ms   slow end (95 %) ${took[Math.floor(took.length * 0.95)].toFixed(2)} ms`);
}
const sa = (await serviceAccount()).json;
const irctc = (body, env = {}) => { const text = JSON.stringify(body); const w = world({ env: { IRCTCDEV_KEY: KEYS.IRCTCDEV_KEY, ...env }, replies: [google(), ['fcm', json({})], ['cancelled', () => new Response(text)]] }); return w; };

console.log(`One list: 1,500 trains, ${Math.round(JSON.stringify(list(trains)).length / 1000)} kB`);
await measure('First list ever, all 1,500 new (250 handled per run)', () => irctc(list(trains)), (w) => w.cron(LIST));
const settled = async (body) => {
  const w = irctc(list(trains));
  for (let i = 0; i < 8; i++) { await w.cron(LIST); w.time += 900_000; }
  const text = JSON.stringify(body);
  w.replies = [['cancelled', () => new Response(text)]];
  return w;
};
await measure('Same list again', () => settled(list(trains)), (w) => w.cron(LIST));
await measure('Five trains changed', () => settled(list([...trains.slice(5), ...trains.slice(0, 5).map((t) => ({ ...t, trainNumber: String(Number(t.trainNumber) + 1) }))])), (w) => w.cron(LIST));
const x = fixture('railradar-exceptions');
x.data.trains = Array.from({ length: 1500 }, (_, i) => ({ ...x.data.trains[i % 4], trainNumber: String(11000 + i), startDate: '2026-12-27' }));
x.data.summary.total = 1500;
const xt = JSON.stringify(x);
console.log(`RailRadar's list: 1,500 trains, ${Math.round(xt.length / 1000)} kB`);
await measure("RailRadar's list, all new", () => world({ env: { RAILRADAR_KEY: 'k' }, at: Date.parse('2026-12-27T13:07:00+05:30'), replies: [['exceptions', () => new Response(xt)]] }), (w) => w.cron(HOUR));
await measure("RailRadar's list, five trains changed", async () => {
  let text = xt;
  const w = world({ env: { RAILRADAR_KEY: 'k' }, at: Date.parse('2026-12-27T13:07:00+05:30'), replies: [['exceptions', () => new Response(text)]] });
  for (let i = 0; i < 9; i++) await w.cron(HOUR);
  text = xt.replace(/"1200[0-4]"/g, (n) => n.replace('12', '92'));
  return w;
}, (w) => w.cron(HOUR));
await measure('Messages to three phones, with a new Google sign-in', async () => {
  const w = irctc({}, { FCM_SERVICE_ACCOUNT: sa });
  for (const n of [1, 2, 3]) await phone(w, n);
  w.db.sql.exec('UPDATE devices SET pending = 5');
  return w;
}, (w) => w.cron(TICK));
const busy = async () => { const w = irctc(list(trains)); await w.cron(LIST); return w; };
await measure('GET /v1/events, 200 events', busy, (w) => w.ask('/v1/events?since=0'));
await measure('GET /v1/live', () => world({ env: { RAILCORE_KEY: 'k' }, replies: [['railcore', json(fixture('railcore-live'))]] }), (w) => w.ask('/v1/live/12723'));
await measure('GET /v1/health', () => world({ env: KEYS }), (w) => w.ask('/v1/health'));

const { ACCOUNTS } = await import('../src/sources/xposts.js');
const words = 'RESCHEDULING OF TRAIN SERVICE TRAIN NO. 12635 Chennai Egmore - Madurai Vaigai Express is rescheduled to leave at 15.00 hrs. '.repeat(3), pad = 'x'.repeat(3800);
const post = (i, a) => ({ type: 'status', id: String(2136000000000000000n + BigInt(i)), text: words, created_timestamp: Date.parse('2026-12-27T09:50:00+05:30') / 1000 - i, author: { id: a.x, screen_name: a.handle, about: pad }, media: {} });
const X = { SOURCE_XPOSTS: 'on', SOURCE_XEMBED: 'on' };
const body = (a, n) => JSON.stringify({ code: 200, results: Array.from({ length: 20 }, (_, i) => post(n * 100 + i, a)), cursor: {} });
const all = ACCOUNTS.map((a, n) => [`id:${a.x}/`, body(a, n)]);
console.log(`Railway posts: 20 of each account, ${Math.round(all[0][1].length / 1000)} kB each`);
await measure('Three accounts, 60 new posts', () => world({ env: X, replies: all.map(([k, t]) => [k, () => new Response(t)]) }), (w) => w.cron(TICK));
const shown = (a, n) => '<html><script id="__NEXT_DATA__" type="application/json">' + JSON.stringify({ props: { pageProps: { timeline: { entries: Array.from({ length: 20 }, (_, i) => ({ content: { tweet: { id_str: String(2136000000000000000n + BigInt(n * 100 + i)), created_at: 'Sun Dec 27 04:20:00 +0000 2026', full_text: words.slice(0, 250), user: { id_str: a.x, screen_name: a.handle, about: pad } } } })) } } } }) + '</script></html>';
const pages = ACCOUNTS.map((a, n) => [`/${a.handle}`, shown(a, n)]);
await measure("The same from X's own page, FxTwitter failing", () => world({ env: X, replies: [['fxtwitter', () => new Response('{"code":500}', { status: 500 })], ...pages.map(([k, t]) => [k, () => new Response(t)])] }), (w) => w.cron(TICK));
