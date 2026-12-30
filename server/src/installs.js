// Which app installs may ask, and how much. Nobody pairs anything: an install fetches its own pass at its first start.
//
//   GET  /v1/hello   a question, good for ten minutes
//   POST /v1/join    the phone's answer: its own id, and the certificates in which its hardware signs that question
//
// A pass is the install's name and a seal only this server can make, so a wrong one costs no database work.
//   owner  the first few proved phones while the owner's places are open. They also get the owner's private timetable.
//   phone  proved to run the genuine app
//   guest  the same app without proof: an old or altered phone, or a signature this server cannot check. Lower limits.
import { createHash, createHmac, randomBytes } from 'node:crypto';
import { attested, REVOKED } from './attest.js';
import { Fail } from './answer.js';
import { DAY, istDate, MINUTE } from './time.js';

const CHANCE = 10 * MINUTE, PLACES = 5, GUESTS = 300, NEW = 1000; // new guests and new phones a day
/**
 * How many phones the free plan can carry. A phone asks about 300 times a day and every request is counted in the
 * database, which takes 100,000 changes a day. A phone counts for as long as it was seen in the last 14 days.
 */
const ROOM = { h: 300, g: 100 };
/** a: requests a minute. day: requests a day. asks: questions a day that go on to a railway service. */
export const LIMITS = { owner: { a: 120, day: 8000, asks: 400 }, phone: { a: 60, day: 2000, asks: 120 }, guest: { a: 40, day: 1200, asks: 80 } };

const own = (env) => (env.APP_TOKEN ?? '').trim();
const seal = (env, what) => createHmac('sha256', own(env)).update(`railcomet:${what}`).digest('hex').slice(0, 40);
const same = (a, b) => { let d = a.length ^ b.length; for (let i = 0; i < a.length && i < b.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0; };

export const passOf = (env, id) => `p1.${id}.${seal(env, `pass|${id}`)}`;
/** The install a pass belongs to, or null. */
export function holder(env, pass) {
  const m = /^p1\.([hg][0-9a-f]{24})\.([0-9a-f]{40})$/.exec(pass);
  return m && own(env) && same(m[2], seal(env, `pass|${m[1]}`)) ? m[1] : null;
}

export function hello(ctx) {
  const c = `${ctx.now().toString(36)}.${randomBytes(12).toString('hex')}`;
  return { challenge: `${c}.${seal(ctx.env, `ask|${c}`)}` };
}
function fresh(ctx, challenge) {
  const m = /^(([0-9a-z]{6,12})\.[0-9a-f]{24})\.([0-9a-f]{40})$/.exec(typeof challenge === 'string' ? challenge : '');
  const age = m && ctx.now() - parseInt(m[2], 36);
  return Boolean(m) && age >= -MINUTE && age <= CHANCE && same(m[3], seal(ctx.env, `ask|${m[1]}`));
}

/** Certificates that leaked are on Google's public list. When the list cannot be read, the proof still counts. */
async function leaked(ctx, serials) {
  try {
    const r = await ctx.fetch(REVOKED, { signal: AbortSignal.timeout(6000), cf: { cacheTtl: 86_400, cacheEverything: true } });
    if (r.status !== 200) return false;
    const list = await r.text();
    return serials.some((s) => list.includes(`"${s}"`));
  } catch { return false; }
}

/** What the hardware signs: our question and the phone's own id together, so neither can be swapped. */
export const question = (challenge, phone) => createHash('sha256').update(`${challenge}|${phone}`).digest();

export async function join(ctx, b) {
  if (!own(ctx.env)) throw new Fail('not_configured', 'The server has no password of its own yet.');
  if (!fresh(ctx, b.challenge)) throw new Fail('bad_request', 'That took too long. Ask again.');
  if (typeof b.phone !== 'string' || !/^[0-9a-f]{64}$/.test(b.phone)) throw new Fail('bad_request', 'The phone id is not right.');
  const now = ctx.now(), today = istDate(now);
  let proof = { why: 'none', serials: [] };
  if (Array.isArray(b.chain) && b.chain.length && b.chain.every((c) => typeof c === 'string' && /^[A-Za-z0-9+/=]+$/.test(c))) {
    proof = await (ctx.prove ?? attested)(b.chain.map((c) => Buffer.from(c, 'base64')), question(b.challenge, b.phone));
    if (!proof.why && await leaked(ctx, proof.serials)) proof.why = 'leaked';
  }
  const proved = !proof.why, id = (proved ? 'h' : 'g') + seal(ctx.env, `phone|${b.phone}`).slice(0, 24);
  const open = proved && today <= (ctx.env.OWNER_UNTIL ?? '');
  // One statement, so two phones at the same moment can never both take the last place.
  const row = await ctx.db.prepare(`INSERT INTO installs(id, kind, made_at, made_day, seen_at)
    SELECT ?1, CASE WHEN ?2 = 1 AND (SELECT COUNT(*) FROM installs WHERE kind = 'owner') < ?3 THEN 'owner' ELSE ?4 END, ?5, ?6, ?5
    WHERE EXISTS (SELECT 1 FROM installs WHERE id = ?1) OR (SELECT COUNT(*) FROM installs WHERE made_day = ?6 AND substr(id, 1, 1) = ?7) < ?8
      AND ((SELECT COUNT(*) FROM installs WHERE seen_at > ?9 AND substr(id, 1, 1) = ?7) < ?10 OR ?2 = 1)
    ON CONFLICT(id) DO UPDATE SET seen_at = excluded.seen_at, kind = CASE WHEN kind = 'phone' AND excluded.kind = 'owner' THEN 'owner' ELSE kind END
    RETURNING kind`).bind(id, open ? 1 : 0, PLACES, proved ? 'phone' : 'guest', now, today, id[0], proved ? NEW : GUESTS, now - 14 * DAY, ROOM[id[0]]).first();
  if (!row) throw new Fail('quota', 'The free server is full at the moment. This phone is let in as soon as there is room; until then the app works from what it has.');
  if (row.kind === 'off') throw new Fail('off', 'This phone was switched off by the owner of the server.', 403);
  return { pass: passOf(ctx.env, id), kind: row.kind, why: proof.why };
}

/** Counts one request of an install. Null when it is unknown or switched off; then the app joins again. */
export async function count(ctx, id) {
  const now = ctx.now();
  const r = await ctx.db.prepare(`UPDATE installs SET
      min_used = CASE WHEN min_key = ?2 THEN min_used + 1 ELSE 1 END, min_key = ?2,
      day_used = CASE WHEN day_key = ?3 THEN day_used + 1 ELSE 1 END,
      day_asks = CASE WHEN day_key = ?3 THEN day_asks ELSE 0 END, day_key = ?3, seen_at = ?4
    WHERE id = ?1 AND kind <> 'off' RETURNING kind, min_used, day_used`).bind(id, Math.floor(now / MINUTE), istDate(now), now).first();
  if (!r) return null;
  const most = LIMITS[r.kind];
  if (r.min_used > most.a) throw new Fail('quota', 'Too many requests in one minute. Wait a moment.');
  if (r.day_used > most.day) throw new Fail('quota', 'This phone has asked a great deal today. It goes on at midnight; alerts still arrive.');
  return { id, kind: r.kind };
}

/**
 * Takes one question to a railway service out of this phone's share for today. The free allowances are for everybody together.
 * What the app asks by itself may take only half of the share, so that its owner can always still ask.
 */
export async function spend(ctx) {
  const all = LIMITS[ctx.who?.kind]?.asks;
  if (!all) return; // the owner's PC
  const most = ctx.auto && !ctx.near ? Math.floor(all / 2) : all;
  const r = await ctx.db.prepare('UPDATE installs SET day_asks = day_asks + 1 WHERE id = ?1 AND day_asks < ?2 RETURNING id').bind(ctx.who.id, most).first();
  if (!r && ctx.auto && !ctx.near) throw later();
  if (!r) throw new Fail('quota', "This phone's share of the free live requests is used up for today. It opens again at midnight; alerts still arrive.");
}

/** The app's own look comes too early or too often. Nothing is used up, and nobody needs to be told. */
export const later = () => new Fail('paced', 'The next look of its own comes later.', 429);

/** Phones not seen for four months are forgotten. A place of the owner's is kept. */
export const forget = (db, now) => db.prepare("DELETE FROM installs WHERE seen_at < ?1 AND kind IN ('phone', 'guest')").bind(now - 120 * DAY).run();
