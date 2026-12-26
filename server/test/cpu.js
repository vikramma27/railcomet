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
