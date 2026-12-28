// Chennai's local trains, collected ahead of time. Each list between two bigger stations holds every local
// train of that stretch, so about forty questions give the whole timetable. They are asked a few at a time
// and again every twelve days. The phone puts the lists together and works out the stations in between.
import { Fail, send, sourceOf, success } from './answer.js';
import { rows, unusable } from './call.js';
import { ask } from './layers.js';
import { leftForUser } from './quota.js';
import { railradar } from './sources/index.js';
import { addDays, DAY, HOUR, ist, istDate } from './time.js';

const STRETCHES = [
  ['MSB', 'TBM'], ['TBM', 'CGL'],                    // south
  ['MASS', 'AVD'], ['AVD', 'TRL'], ['TRL', 'AJJ'], ['MSB', 'AVD'], // west
  ['MASS', 'ENR'], ['ENR', 'GPD'], ['MSB', 'ENR'],   // north
  ['MSB', 'VLCY'],                                   // MRTS
];
export const LISTS = [false, true].flatMap((sunday) => STRETCHES.flatMap(([a, b]) => [[a, b, sunday], [b, a, sunday]]));
const OLD = 12 * DAY, SPARE = 10, AT_ONCE = 3;
const LOCAL = /^4[0-39]\d{3}$/; // Chennai's own numbers for local trains; 49 are the air-conditioned ones
const nameOf = ([a, b, sunday]) => `local|${a}|${b}|${sunday ? 'sun' : 'week'}`;

/** The next Wednesday or Sunday, but not today: a list for today may leave out trains that have gone. */
function sample(now, sunday) {
  let d = addDays(istDate(now), 1);
  while (new Date(`${d}T00:00:00Z`).getUTCDay() !== (sunday ? 0 : 3)) d = addDays(d, 1);
  return d;
}

/** Fetches the lists that are missing or have grown old. Never touches the last questions of a day, which belong to the people. */
export async function collect(ctx, most = AT_ONCE) {
  const now = ctx.now();
  if (await ctx.db.prepare("SELECT 1 AS yes FROM kv WHERE key = 'local-rest' AND expires_at > ?1").bind(now).first()) return { done: 0, left: null };
  const { results } = await ctx.db.prepare("SELECT name, updated_at AS at FROM files WHERE name LIKE 'local|%'").all();
  const had = new Map(results.map((r) => [r.name, r.at]));
  const missing = LISTS.filter((l) => !had.has(nameOf(l)));
  const old = LISTS.filter((l) => now - (had.get(nameOf(l)) ?? now) > OLD).sort((a, b) => had.get(nameOf(a)) - had.get(nameOf(b)));
  const todo = missing.length ? missing.slice(0, most) : old.slice(0, 1);
  if (todo.length && unusable(ctx.env, railradar)) return { done: 0, left: missing.length };
  let done = 0;
  for (const list of todo) {
    if (leftForUser(ctx.env, railradar, (await rows(ctx.db)).get(railradar.id) ?? {}, now) < SPARE) break;
    try { await fetchList(ctx, list); done++; } catch (e) {
      if (!(e instanceof Fail)) throw e;
      // Something is wrong with the services. Asking again every hour would only use up the allowance.
      await ctx.db.prepare("INSERT OR REPLACE INTO kv(key, value, expires_at) VALUES ('local-rest', '1', ?1)").bind(now + 6 * HOUR).run();
      break;
    }
  }
  return { done, left: missing.length - (missing.length ? done : 0) };
}

async function fetchList(ctx, list) {
  const [from, to, sunday] = list, name = nameOf(list), now = ctx.now();
  let got;
  try { got = await ask(ctx, 'between', { from, to, date: sample(now, sunday) }, [railradar]); } catch (e) {
    if (!(e instanceof Fail) || e.error !== 'not_found') throw e;
    got = { data: { trains: [] }, source: railradar, fetchedAt: now };
  }
  const trains = got.data.trains.filter((t) => LOCAL.test(t.no) && t.dep !== null && t.arr !== null).map((t) => ({ no: t.no, dep: t.dep, arr: t.arr, days: t.days }));
  const was = await ctx.db.prepare('SELECT body, updated_at AS at FROM files WHERE name = ?1').bind(name).first();
  // Half a list is more likely a fault of the service than the end of half the trains. After a month it is believed.
  if (was && trains.length * 2 < JSON.parse(was.body).trains.length && now - was.at < 30 * DAY) throw new Fail('bad_data', 'The list was far too short.');
  const body = JSON.stringify({ from, to, sunday, at: ist(got.fetchedAt), source: sourceOf(got.source), trains });
  await ctx.db.prepare(`INSERT INTO files(name, version, body, updated_at) VALUES (?1, ?2, ?3, ?4)
    ON CONFLICT(name) DO UPDATE SET version = excluded.version, body = excluded.body, updated_at = excluded.updated_at`).bind(name, String(now), body, now).run();
}

/** The whole timetable as one answer, put together without reading it, which costs no processor time. `have` is the version the phone holds. */
export async function book(ctx, have) {
  const now = ctx.now();
  const { n, at } = await ctx.db.prepare("SELECT COUNT(*) AS n, MAX(updated_at) AS at FROM files WHERE name LIKE 'local|%'").first();
  const version = n ? `${n}-${at}` : null;
  if (!n || version === have) return success(now, { version, pairs: null }, null, at ?? now);
  const { results } = await ctx.db.prepare("SELECT body FROM files WHERE name LIKE 'local|%' ORDER BY name").all();
  return send(200, `{"ok":true,"serverTime":"${ist(now)}","source":null,"fetchedAt":"${ist(at)}","data":{"version":"${version}","pairs":[${results.map((r) => r.body).join(',')}]}}`);
}
