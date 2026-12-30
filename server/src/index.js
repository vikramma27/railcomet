// Railcomet's server. Every address is in docs/contracts.md section 3.
import { Fail, failure, refused, send, success } from './answer.js';
import { feed } from './events.js';
import { catchUp, onClock, overdue } from './cron.js';
import { health } from './health.js';
import { callSource, SourceError } from './call.js';
import { count, hello, holder, join, spend } from './installs.js';
import { sha256 } from './hash.js';
import { ask } from './layers.js';
import { book, collect } from './local.js';
import { client, EVERYONE, pushProblem, sendTest, TOPIC } from './push.js';
import { addDays, isDate, ist, istDate, MINUTE } from './time.js';
import { PICTURE } from './sources/xposts.js';
import { irctcdev, railcore, tomtom } from './sources/index.js';
import { condition, watched } from './up.js';

const PHONES = 5, PER_MINUTE = 120, WRONG_PER_MINUTE = 20;
const CLASSES = new Set(['1A', '2A', '3A', '3E', 'CC', 'EC', 'EA', 'FC', 'SL', '2S', 'GS', 'VS', 'VC', 'EV']);
const QUOTAS = new Set(['GN', 'TQ', 'PT', 'LD', 'SS', 'HP', 'DF', 'FT', 'YU', 'DP', 'PH']);

const wrong = (say) => new Fail('bad_request', say);

const sentWith = (request) => /^Bearer (\S+)$/.exec(request.headers.get('authorization') ?? '')?.[1] ?? '';
/** The owner's PC. Same time taken whatever is wrong with the token: both sides are hashed, every byte compared. */
function admin(sent, env) {
  const own = (env.APP_TOKEN ?? '').trim(), a = sha256(sent), b = sha256(own);
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0 && own !== '';
}

/** Wrong tokens are counted in memory only, so a stranger can never use up the database's allowance. */
function doorkeeper() {
  const strangers = new Map();
  return (request, now) => {
    const minute = Math.floor(now / MINUTE);
    if (strangers.size > 500) strangers.clear();
    const who = request.headers.get('cf-connecting-ip') ?? '', was = strangers.get(who);
    const n = was?.minute === minute ? was.n + 1 : 1;
    strangers.set(who, { minute, n });
    return n > WRONG_PER_MINUTE;
  };
}

async function tooFast(db, now) {
  const minute = Math.floor(now / MINUTE);
  const r = await db.prepare(`INSERT INTO kv(key, value, expires_at) VALUES ('minute', ?1, ?2)
    ON CONFLICT(key) DO UPDATE SET value = CASE WHEN expires_at = ?2 THEN CAST(value AS INTEGER) + 1 ELSE 1 END, expires_at = ?2
    RETURNING CAST(value AS INTEGER) AS n`).bind('1', (minute + 1) * MINUTE).first();
  return r.n > PER_MINUTE;
}

async function body(request, most = 8192) {
  const text = await request.text();
  if (text.length > most) throw wrong('That is too much data.');
  try {
    const v = JSON.parse(text);
    if (v && typeof v === 'object' && !Array.isArray(v)) return v;
  } catch { /* told below */ }
  throw wrong('The request is not valid JSON.');
}

const trainNo = (v) => { if (!/^\d{5}$/.test(v ?? '')) throw wrong('A train number has five digits.'); return v; };
const station = (v, what) => {
  const s = (v ?? '').toUpperCase();
  if (!/^[A-Z0-9]{1,6}$/.test(s)) throw wrong(`The ${what} station code is not right.`);
  return s;
};
function day(v, now, { optional = false } = {}) {
  if (!v && optional) return null;
  if (!isDate(v)) throw wrong('A date looks like 2027-01-31.');
  const today = istDate(now);
  if (v < addDays(today, -30) || v > addDays(today, 130)) throw wrong('That date is too far away.');
  return v;
}
const pick = (v, set, usual, say) => {
  const s = (v || usual || '').toUpperCase();
  if (!set.has(s)) throw wrong(say);
  return s;
};
const deviceId = (v) => { if (typeof v !== 'string' || !/^[A-Za-z0-9_-]{8,64}$/.test(v)) throw wrong('The phone id is not right.'); return v; };

/**
 * `auto` marks a look that the app takes by itself. Such looks are paced and share each other's answers. `near` says that the
 * asker's own journey starts within hours or is on: that is what the free requests are saved for. Nothing else is said about it.
 */
const own = (ctx, q) => ({ ...ctx, ...(q.get('auto') === '1' ? { auto: true } : {}), ...(q.get('near') === '1' ? { near: true, fresh: true } : {}) });
const answer = async (ctx, what, params, only) => {
  const r = await ask(ctx, what, params, only);
  return success(ctx.now(), r.data, r.source, r.fetchedAt);
};

/**
 * A phone looks for the platform of its owner's journey, ten times at most for each. Only services that say "announced" are
 * asked. RailRadar names nothing but the usual platform, so a question to it would be wasted. For everybody but the owner
 * the credits that never come back stay untouched.
 */
const named = (ctx, code) => {
  const owner = ['owner', 'admin'].includes(ctx.who?.kind ?? 'admin');
  return answer(owner ? { ...ctx, near: true } : { ...ctx, auto: true, fresh: true, near: true }, 'board', { station: code }, owner ? [railcore, irctcdev] : [railcore]);
};

/** A point in India as [latitude, longitude]. What is wrong with it is never repeated: it may be somebody's home. */
const point = (v) => { if (!Array.isArray(v) || v.length !== 2 || !v.every(Number.isFinite) || v[0] < 6 || v[0] > 37.5 || v[1] < 68 || v[1] > 97.5) throw wrong('That place is not in India.'); return v; };
/**
 * How long the way to a station takes. A place is never kept, counted or written down: neither the question nor the answer
 * touches the database, and TomTom's terms do not allow keeping its answers anyway.
 */
async function way(ctx, request) {
  const b = await body(request, 1000), now = ctx.now(), from = point(b.from), to = point(b.to), t = b.till ? Date.parse(b.till) : null;
  if (Math.abs(from[0] - to[0]) > 3 || Math.abs(from[1] - to[1]) > 3) throw wrong('That is too far for this question.');
  if (Number.isNaN(t) || (t !== null && t > now + 8 * 24 * 60 * MINUTE)) throw wrong('That time is not right.');
  await spend(ctx);
  try {
    // An hour of arrival that is nearly here cannot be planned for any more. The way as it is now is the answer then.
    const data = await callSource(ctx, tomtom, tomtom.way.ask({ from, to, till: t !== null && t > now + 2 * MINUTE ? t : null }), (_, json) => tomtom.way.read(json), { timeout: tomtom.way.timeout });
    return success(now, data, tomtom, now);
  } catch (e) {
    if (!(e instanceof SourceError)) throw e;
    throw new Fail(['off', 'key', 'plan'].includes(e.kind) ? 'not_configured' : e.kind, e.say + '.');
  }
}
const spot = (v, a, b) => { const n = Number(v); if (!/^-?\d{1,3}(\.\d+)?$/.test(v ?? '') || n < a || n > b) throw wrong('That place is not in India.'); return n.toFixed(2); };

async function register(ctx, request) {
  const b = await body(request), now = ctx.now();
  if (typeof b.token !== 'string' || !/^[\w:.-]{20,4096}$/.test(b.token)) throw wrong('The push token is not right.');
  if (ctx.who.kind !== 'owner' && ctx.who.kind !== 'admin') {
    // One message reaches everybody who listens to the topic, however many they are.
    await ctx.db.prepare('INSERT OR IGNORE INTO devices(id, token, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)').bind(EVERYONE, `topic/${TOPIC}`, now).run();
    return success(now, { registered: true, topic: TOPIC });
  }
  const id = ctx.who.id ?? deviceId(b.id);
  const [, put] = await ctx.db.batch([
    // The same phone after a reinstall: a new id with the token it already had.
    ctx.db.prepare('DELETE FROM devices WHERE token = ?1 AND id <> ?2').bind(b.token, id),
    ctx.db.prepare(`INSERT INTO devices(id, token, created_at, updated_at) SELECT ?1, ?2, ?3, ?3
      WHERE (SELECT COUNT(*) FROM devices WHERE id <> ?1 AND id <> ?5) < ?4
      ON CONFLICT(id) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at, fails = 0, retry_at = 0
      RETURNING id`).bind(id, b.token, now, PHONES, EVERYONE), // the shared address of everybody else is not a phone
  ]);
  if (!put.results.length) throw wrong('Five phones are registered already. Forget one of them first.');
  return success(now, { registered: true, topic: null });
}

/**
 * Takes the owner's timetable file. It is looked at only from the outside: reading hundreds of trains here
 * would use up the free plan's processor time. The PC checks the file before it sends it, the phone after.
 */
async function saveTimetable(ctx, request) {
  const raw = await request.arrayBuffer();
  if (raw.byteLength > 1_500_000) throw wrong('That is too much data.');
  const text = new TextDecoder().decode(raw);
  if (!/^\s*\[\s*\{\s*"no"\s*:\s*"\d{4,5}"/.test(text.slice(0, 200)) || !/\}\s*\]\s*$/.test(text.slice(-40))) throw wrong('That is not a timetable in this app\'s format.');
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', raw));
  const version = [...hash.subarray(0, 8)].map((b) => b.toString(16).padStart(2, '0')).join(''), now = ctx.now();
  await ctx.db.prepare(`INSERT INTO files(name, version, body, updated_at) VALUES ('timetable', ?1, ?2, ?3)
    ON CONFLICT(name) DO UPDATE SET version = excluded.version, body = excluded.body, updated_at = excluded.updated_at`).bind(version, text, now).run();
  return success(now, { version });
}
/** `have` is the version the phone holds. When it is the same, only that is said and nothing is sent again. */
async function readTimetable(ctx, _, q) {
  const ours = ctx.who.kind === 'admin' || ctx.who.kind === 'owner' || ctx.env.TAG_PERMISSION === 'granted';
  const f = !ours ? null : await ctx.db.prepare("SELECT version, updated_at AS at, CASE WHEN version = ?1 THEN NULL ELSE body END AS body FROM files WHERE name = 'timetable'").bind(q.get('have') ?? '').first();
  const now = ctx.now();
  return send(200, `{"ok":true,"serverTime":"${ist(now)}","source":null,"fetchedAt":"${ist(f?.at ?? now)}","data":{"version":${JSON.stringify(f?.version ?? null)},"trains":${f?.body ?? null}}}`);
}

async function testPush(ctx, request) {
  const b = await body(request), ours = ctx.who.kind === 'admin' || ctx.who.kind === 'owner';
  if (!ours && (typeof b.token !== 'string' || !/^[\w:.-]{20,4096}$/.test(b.token))) throw wrong('The push token is not right.');
  const id = ctx.who.id ?? deviceId(b.id);
  const stop = pushProblem(ctx.env);
  if (stop) throw new Fail('not_configured', stop + '.');
  const r = await sendTest(ctx, id, ours ? null : b.token);
  if (!r) throw new Fail('not_found', 'This phone is not registered.');
  if (r.gone) throw new Fail('not_found', 'Firebase no longer knows this phone. Open the app on it to register again.');
  if (!r.sent) {
    const why = await ctx.db.prepare("SELECT err_text FROM sources WHERE id = 'fcm'").first();
    throw new Fail('down', (why?.err_text ?? 'The message could not be sent') + '.');
  }
  return success(ctx.now(), { sent: true });
}

/**
 * A picture of a post that is in the feed, passed on as it comes. The phone reads it itself, and X never learns which phone asked.
 * Only the number of an event and of its picture are taken, so this can fetch nothing else.
 */
async function picture(ctx, id, n) {
  const none = new Fail('not_found', 'There is no such picture.'), r = await ctx.db.prepare("SELECT json_extract(body, '$.pics') AS pics FROM events WHERE id = ?1").bind(id).first();
  const name = r?.pics ? JSON.parse(r.pics)[n] : null;
  if (!name || !PICTURE.test(name)) throw none;
  let res;
  try {
    res = await ctx.fetch(`https://pbs.twimg.com/media/${name}?name=large`, { redirect: 'manual', signal: AbortSignal.timeout(15_000), headers: { 'user-agent': 'feed-reader/1.0' }, cf: { cacheTtl: 86_400, cacheEverything: true } });
  } catch { throw new Fail('down', 'The picture could not be fetched.'); }
  const type = /^image\/(?:jpeg|png|webp)/.exec(res.headers.get('content-type') ?? '')?.[0];
  if (res.status === 404) throw none;
  if (res.status !== 200 || !type || Number(res.headers.get('content-length')) > 6_000_000) throw new Fail('down', 'The picture could not be fetched.');
  return new Response(res.body, { status: 200, headers: { 'content-type': type, 'cache-control': 'private, max-age=86400', 'x-content-type-options': 'nosniff' } });
}

const onlyPc = (ctx) => { if (ctx.who.kind !== 'admin') throw new Fail('not_found', 'There is nothing at this address.'); };

const ROUTES = [
  ['GET', /^\/v1\/health$/, async (ctx) => success(ctx.now(), await health(ctx))],
  ['GET', /^\/v1\/config$/, async (ctx) => {
    const c = client(ctx.env);
    if (!c) throw new Fail('not_configured', 'The Firebase client settings are not saved yet.');
    return success(ctx.now(), { projectId: c.projectId, senderId: c.senderId, appId: c.appId, apiKey: c.apiKey });
  }],
  ['POST', /^\/v1\/devices$/, (ctx, _, __, request) => register(ctx, request)],
  ['DELETE', /^\/v1\/devices\/([^/]+)$/, async (ctx, m) => {
    const r = await ctx.db.prepare('DELETE FROM devices WHERE id = ?1 RETURNING id').bind(ctx.who.id ?? deviceId(m[1])).first();
    return success(ctx.now(), { removed: Boolean(r) });
  }],
  ['POST', /^\/v1\/test-push$/, (ctx, _, __, request) => testPush(ctx, request)],
  ['GET', /^\/v1\/events$/, async (ctx, _, q) => {
    const since = q.get('since') || null;
    if (since !== null && !/^\d{1,15}$/.test(since)) throw wrong('The cursor is not right.');
    const now = ctx.now(), { text: data, beat, list } = await feed(ctx.db, since === null ? null : Number(since), now);
    if (overdue(ctx, beat, list)) ctx.later(catchUp(ctx, beat, list));
    return send(200, `{"ok":true,"serverTime":"${ist(now)}","source":null,"fetchedAt":"${ist(now)}","data":${data}}`);
  }],
  ['GET', /^\/v1\/pic\/([0-9a-f]{16,64})\/([0-3])$/, (ctx, m) => picture(ctx, m[1], Number(m[2]))],
  ['GET', /^\/v1\/live\/([^/]+)$/, (ctx, m, q) => answer(own(ctx, q), 'live', { train: trainNo(m[1]), date: day(q.get('date'), ctx.now(), { optional: true }) })],
  ['GET', /^\/v1\/board\/([^/]+)$/, (ctx, m, q) => (q.get('track') === '1' ? named(ctx, station(m[1], 'board')) : answer(own(ctx, q), 'board', { station: station(m[1], 'board') }))],
  ['GET', /^\/v1\/coach\/([^/]+)$/, (ctx, m, q) => answer(own(ctx, q), 'coach', { train: trainNo(m[1]) })],
  ['GET', /^\/v1\/schedule\/([^/]+)$/, (ctx, m) => answer(ctx, 'schedule', { train: trainNo(m[1]) })],
  ['GET', /^\/v1\/timetable$/, readTimetable],
  ['PUT', /^\/v1\/timetable$/, (ctx, _, __, request) => { onlyPc(ctx); return saveTimetable(ctx, request); }],
  ['DELETE', /^\/v1\/timetable$/, async (ctx) => {
    onlyPc(ctx);
    const r = await ctx.db.prepare("DELETE FROM files WHERE name = 'timetable' RETURNING name").first();
    return success(ctx.now(), { removed: Boolean(r) });
  }],
  ['GET', /^\/v1\/local$/, (ctx, _, q) => book(ctx, q.get('have'))],
  // The PC may start the collecting instead of waiting for the hour.
  ['POST', /^\/v1\/local$/, async (ctx) => { onlyPc(ctx); return success(ctx.now(), await collect(ctx)); }],
  ['GET', /^\/v1\/between$/, (ctx, _, q) => {
    const p = { from: station(q.get('from'), 'first'), to: station(q.get('to'), 'second'), date: day(q.get('date'), ctx.now()) };
    if (p.from === p.to) throw wrong('The two stations are the same.');
    return answer(ctx, 'between', p);
  }],
  ['POST', /^\/v1\/pnr$/, async (ctx, _, __, request) => {
    const { pnr } = await body(request);
    if (typeof pnr !== 'string' || !/^\d{10}$/.test(pnr)) throw wrong('A PNR has ten digits.');
    return answer(ctx, 'pnr', { pnr });
  }],
  ['POST', /^\/v1\/way$/, (ctx, _, __, request) => way(ctx, request)],
  // The place of a station, never of a person. Two decimals are about a kilometre, so everybody near it shares one answer.
  ['GET', /^\/v1\/sky$/, (ctx, _, q) => answer(ctx, 'sky', { lat: spot(q.get('lat'), 6, 37.5), lon: spot(q.get('lon'), 68, 97.5) })],
  ['GET', /^\/v1\/seats$/, (ctx, _, q) => answer(ctx, 'seats', trip(q, ctx.now(), false))],
  ['GET', /^\/v1\/fare$/, (ctx, _, q) => answer(ctx, 'fare', trip(q, ctx.now(), true))],
];

const trip = (q, now, dateOptional) => ({
  train: trainNo(q.get('train')), from: station(q.get('from'), 'first'), to: station(q.get('to'), 'second'),
  date: day(q.get('date'), now, { optional: dateOptional }),
  class: pick(q.get('class'), CLASSES, null, 'That class is not known.'), quota: pick(q.get('quota'), QUOTAS, 'GN', 'That quota is not known.'),
});

/** `tools` lets the tests supply a clock, a dice and a pretend internet. */
export function server(tools = {}) {
  const now = tools.now ?? Date.now, random = tools.random ?? Math.random;
  const pestering = doorkeeper();
  /** `later`: work that goes on after the answer has left. It must never spoil the answer. */
  const context = (env, run) => ({ env, db: env.DB, now, random, within: tools.within, fetch: tools.fetch ?? ((...a) => fetch(...a)), later: (work) => { const w = work.catch(() => {}); run?.waitUntil(w); } });
  let seen = { at: -1e9, text: '', status: 503 }, noted = -1e9;
  /** Kept for 20 seconds, so that no number of visitors can use up the database's allowance. */
  async function up(env, at, run, by) {
    const ctx = context(env, run);
    if (by === 'github' && Math.abs(at - noted) > 4 * MINUTE) { noted = at; await watched(ctx).catch(() => {}); }
    if (at - seen.at > 20_000 || at < seen.at) {
      let c;
      try {
        const { said, beat, list } = await condition(ctx);
        c = said;
        if (overdue(ctx, beat, list)) ctx.later(catchUp(ctx, beat, list));
      } catch { c = { ok: false, state: 'down', serverTime: ist(at), parts: { database: { state: 'down', since: null } } }; }
      seen = { at, text: JSON.stringify(c), status: c.state === 'down' ? 503 : 200 };
    }
    const r = send(seen.status, seen.text);
    r.headers.set('access-control-allow-origin', '*');
    return r;
  }
  return {
    async fetch(request, env, run) {
      const at = now();
      try {
        const url = new URL(request.url), sent = sentWith(request), ctx = context(env, run), door = `${request.method} ${url.pathname}`;
        if (door === 'GET /v1/up') return await up(env, at, run, url.searchParams.get('by'));
        const joining = door === 'GET /v1/hello' || door === 'POST /v1/join';
        const id = joining ? null : holder(env, sent), boss = !joining && !id && admin(sent, env);
        if (!id && !boss) {
          if (pestering(request, at)) return send(429, { ok: false, serverTime: ist(at) });
          if (joining) return success(at, url.pathname === '/v1/hello' ? hello(ctx) : await join(ctx, await body(request, 60_000)));
          return refused(at);
        }
        if (id) {
          ctx.who = await count(ctx, id);
          if (!ctx.who) return refused(at);
        } else {
          ctx.who = { id: null, kind: 'admin' };
          if (await tooFast(ctx.db, at)) throw new Fail('quota', 'Too many requests in one minute. Wait a moment.');
        }
        const here = ROUTES.map(([method, re, run]) => [method, re.exec(url.pathname), run]).filter(([, m]) => m);
        if (!here.length) throw new Fail('not_found', 'There is nothing at this address.');
        const route = here.find(([method]) => method === request.method);
        if (!route) throw new Fail('bad_request', 'This address does not take that kind of request.', 405);
        return await route[2](ctx, route[1], url.searchParams, request);
      } catch (e) {
        // Only our own wording leaves the server; an unexpected error is not described or logged,
        // because its text could hold an address with a PNR or a key in it.
        return failure(at, e instanceof Fail ? e : new Fail('down', 'The server had a problem. Try again in a moment.', 500));
      }
    },
    async scheduled(controller, env) {
      await onClock({ ...context(env), now: tools.now ?? (() => Math.max(controller.scheduledTime ?? 0, 0) || Date.now()) }, controller.cron);
    },
  };
}

export default server();
