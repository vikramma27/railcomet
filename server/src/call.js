// One careful request to one source: switched on? key there? breaker closed? allowance left?
// Then the call, a strict reading of the answer, and an honest note of how it went.
// Nothing here ever logs or stores an address, a parameter or a source's own error text,
// because a PNR or a key can be inside them.
import { BadData } from './check.js';
import { fingerprint } from './hash.js';
import { allowance, refund, reserve, TRY_AGAIN } from './quota.js';
import { DAY, HOUR, MINUTE } from './time.js';

const TOO_BIG = 6_000_000;

/** kind: off, not_configured, key, plan, quota, down, bad_data, not_found, bad_request */
export class SourceError extends Error {
  constructor(kind, say, extra = {}) { super(kind); this.kind = kind; this.say = say; Object.assign(this, extra); }
}

export const isOff = (env, source) => env[`SOURCE_${source.id.replace('-', '').toUpperCase()}`] === 'off';
export const keyOf = (env, source) => (source.keyName ? (env[source.keyName] ?? '').trim() : '');

/** Why a source cannot be used at all, or null. */
export function unusable(env, source) {
  if (isOff(env, source)) return new SourceError('off', `${source.name} is switched off`);
  if (source.blockedBecause) return new SourceError('not_configured', source.blockedBecause);
  if (source.keyName && !keyOf(env, source)) return new SourceError('not_configured', `${source.name} has no key yet`);
  return null;
}

export async function rows(db) {
  const { results } = await db.prepare('SELECT * FROM sources').all();
  return new Map(results.map((r) => [r.id, r]));
}
export async function rowOf(db, id) {
  const get = () => db.prepare('SELECT * FROM sources WHERE id = ?1').bind(id).first();
  const row = await get();
  if (row) return row;
  await db.prepare('INSERT OR IGNORE INTO sources(id) VALUES (?1)').bind(id).run();
  return get();
}

const WAIT = {
  key: () => 6 * HOUR,
  blocked: () => 6 * HOUR,
  // 1, 2, 4 ... 60 minutes, give or take a quarter, from the third failure in a row.
  down: (fails, random) => (fails < 3 ? 0 : Math.min(60, 2 ** (fails - 3)) * MINUTE * (0.75 + random() / 2)),
};

/** When a service counts so many fewer than we do, its month has started again. A few fewer are only answers that crossed. */
const ANEW = 20;

export async function noteSuccess(ctx, source, seen = {}) {
  await ctx.db.prepare(`
    UPDATE sources SET last_ok = ?2, err_kind = NULL, fails = 0, open_until = 0,
      day_used = MAX(day_used, ?3),
      month_used = CASE WHEN ?4 IS NULL THEN month_used WHEN ?4 < month_used - ${ANEW} THEN ?4 ELSE MAX(month_used, ?4) END WHERE id = ?1`)
    .bind(source.id, ctx.now(), seen.dayUsed ?? 0, seen.monthUsed ?? null).run();
}

export async function noteFailure(ctx, source, row, err, user = false) {
  const now = ctx.now(), fails = (row.fails ?? 0) + 1;
  let wait = err.until ? err.until - now : (WAIT[err.wait ?? err.kind] ?? WAIT.down)(fails, ctx.random);
  // Where only the minute counts, and others share this server's address, the next run may ask again.
  if (err.again && !source.byTheMinute) wait = Math.max(wait, Math.min(60, 2 ** (fails - 1)) * MINUTE); // still too often: wait twice as long each time
  // Its month may start again on another day than we think.
  if (err.empty && source.quota.month) wait = Math.min(wait, TRY_AGAIN);
  if (source.longestRest) wait = Math.min(wait, source.longestRest * MINUTE);
  // A service that fails at random is asked a few times in a row before it rests. The first rests end with the next run, later ones grow.
  if (source.burst && err.kind === 'down' && !err.wait && !err.again) wait = fails % source.burst ? 0 : Math.min(12, 3 * 2 ** Math.max(0, fails / source.burst - 4)) * MINUTE;
  const until = wait > 0 ? Math.round(now + Math.max(wait, err.retryAfter ?? 0)) : now + (err.retryAfter ?? 0);
  await ctx.db.batch([
    ctx.db.prepare(`UPDATE sources SET last_err_at = ?2, err_kind = ?3, err_text = ?4, fails = ?5, open_until = ?6 WHERE id = ?1`)
      .bind(source.id, now, err.kind, err.say, fails, until),
    ...(err.empty && source.quota.month ? [ctx.db.prepare('UPDATE sources SET month_used = MAX(month_used, ?2) WHERE id = ?1').bind(source.id, source.quota.month)] : []),
    ...(source.freeFailures && err.counted !== true && !err.empty ? [refund(ctx.db, source, now, user)] : []),
  ]);
}

const looksLikePage = (text) => /^\s*</.test(text);
const retryAfter = (headers) => {
  const s = Number(headers.get('retry-after'));
  return Number.isFinite(s) && s > 0 ? Math.min(s * 1000, 6 * HOUR) : 0;
};

/** What a refused answer means, in our words. */
function refusal(source, status, headers, text, json, a, worked = false, now = 0) {
  const { name } = source;
  const own = source.refusal?.(status, worked, now);
  if (own) return new SourceError(...own);
  const code = source.codeOf?.(json) ?? null;
  if (looksLikePage(text) && status !== 401) {
    return status === 403
      ? new SourceError('down', `${name} refused this server (it answered with a web page)`, { wait: 'blocked' })
      : new SourceError('down', `${name} answered with a web page (status ${status}) instead of data`);
  }
  if (source.notFound?.includes(code)) return new SourceError('not_found', `${name} has nothing for this`, { code, final: source.final?.includes(code) });
  if (source.notInPlan?.includes(code)) return new SourceError('plan', `${name}'s free plan does not include this`);
  if ((status === 401 || status === 403) && source.keyName === null) return new SourceError('down', `${name} refused this server`, { wait: 'blocked' });
  if (source.wrong?.[code]) return new SourceError('bad_request', `${name} ${source.wrong[code]}`);
  // One kind of question is refused while the same key was good for others today. That must not switch the whole service off.
  if (status === 403 && worked && !source.keyDead?.includes(code)) return new SourceError('plan', `${name} refuses this kind of question`, { odd: true });
  if (status === 401 || status === 403) return new SourceError('key', `${name}: your key needs attention`);
  if (status === 402) return new SourceError('quota', `${name}'s free requests are used up`, { until: a.resetAt ?? a.minKey * MINUTE + DAY, empty: true });
  if (status === 429) {
    const spent = source.spent?.(headers) ?? null;
    if (spent === 'month' && a.resetAt) return new SourceError('quota', `${name}'s free requests for this month are used up`, { until: a.resetAt, empty: true });
    if (spent === 'day') return new SourceError('quota', `${name}'s free requests for today are used up`, { until: allowanceDayEnd(a) });
    return new SourceError('quota', `${name} has been asked too often; it will be asked again shortly`, { until: a.minKey * MINUTE + 2 * MINUTE + retryAfter(headers), again: true });
  }
  // Some services say "not found" about things that are certainly there while they have trouble.
  if (status === 404 && !source.alwaysThere) return new SourceError('not_found', `${name} has nothing for this`);
  if (status === 400 || status === 422) return new SourceError('bad_request', `${name} did not accept these details`);
  return new SourceError('down', `${name} is not answering properly (status ${status})`, { retryAfter: retryAfter(headers) });
}
const allowanceDayEnd = (a) => Date.parse(a.dayKey + 'T00:00:00+05:30') + DAY;

/** The bare request. Never follows a redirect: that could hand the key to another site. */
export async function request(ctx, url, options = {}, timeout = 9000) {
  const res = await ctx.fetch(url, {
    ...options, redirect: 'manual', cache: 'no-store', signal: AbortSignal.timeout(timeout),
    headers: { accept: 'application/json', 'user-agent': 'railcomet/1.0', ...options.headers },
  });
  if (Number(res.headers.get('content-length')) > TOO_BIG) throw new BadData('size');
  return { status: res.status, headers: res.headers, text: await res.text() };
}

/**
 * Calls one source. `read(text, json)` turns the answer into our shape and throws BadData.
 * With `raw`, the text is handed over unparsed, so an unchanged list costs no parsing.
 * With `page`, a web page is what we expect. "Not modified" and "nothing newer" are fine answers: null.
 */
export async function callSource(ctx, source, req, read, { user = true, raw = false, page = false, timeout } = {}) {
  const stop = unusable(ctx.env, source);
  if (stop) throw stop;
  const key = keyOf(ctx.env, source), fp = key ? fingerprint(key) : null;
  let row = await rowOf(ctx.db, source.id);
  if (row.key_fp !== fp) {
    // A new key deserves a fresh start: forget the old one's failures.
    await ctx.db.prepare('UPDATE sources SET key_fp = ?2, fails = 0, open_until = 0, err_kind = NULL, err_text = NULL WHERE id = ?1')
      .bind(source.id, fp).run();
    row = { ...row, key_fp: fp, fails: 0, open_until: 0, err_kind: null };
  }
  const now = ctx.now();
  if (row.open_until > now) {
    const kind = ['key', 'quota'].includes(row.err_kind) ? row.err_kind : 'down';
    throw new SourceError(kind, row.err_text ?? `${source.name} is resting after errors`, { resting: true });
  }
  const a = allowance(ctx.env, source, row, now);
  const full = await reserve(ctx.db, ctx.env, source, row, now, user, user && !['owner', 'admin'].includes(ctx.who?.kind ?? 'admin'), ctx.near);
  // The month is used up as far as we know. One question every few hours finds out whether it has started again; two at once cannot both be it.
  const anew = full?.scope === 'month' && row.last_try && now - row.last_try >= TRY_AGAIN
    && Boolean(await ctx.db.prepare('UPDATE sources SET last_try = ?2 WHERE id = ?1 AND last_try = ?3 RETURNING id').bind(source.id, now, row.last_try).first());
  if (full && !anew) throw new SourceError('quota', full.say, { until: full.until, resting: true });

  let res;
  try {
    const { url, ...options } = source.address(req, key);
    res = await request(ctx, url, options, timeout);
    if ((page && res.status === 304) || res.status === 204) {
      await noteSuccess(ctx, source);
      return null;
    }
    if (res.status !== 200) {
      let json = null;
      try { json = JSON.parse(res.text); } catch { /* not JSON: judged by its status */ }
      throw refusal(source, res.status, res.headers, res.text, json, a, row.last_ok > now - DAY, now);
    }
    if (!page && looksLikePage(res.text)) throw new BadData('page');
    let json = null;
    if (!raw && !page) {
      try { json = JSON.parse(res.text); } catch { throw new BadData('json'); }
      if (json && json.success === false) throw refusal(source, 200, res.headers, res.text, json, a);
    }
    const out = await read(res.text, json, res.headers);
    const left = source.left?.(res.headers) ?? {};
    await noteSuccess(ctx, source, {
      dayUsed: left.day !== undefined && a.dayLimit < 1e9 ? a.dayLimit - left.day : 0,
      monthUsed: left.month !== undefined && a.monthLimit < 1e9 ? a.monthLimit - left.month : anew ? 1 : null,
    });
    return out;
  } catch (e) {
    let err = e;
    if (e instanceof BadData) {
      err = new SourceError('bad_data', `${source.name} answered in an unexpected shape (${e.field}), so the answer was not used`, { counted: true });
    } else if (!(e instanceof SourceError)) {
      const slow = e?.name === 'TimeoutError' || e?.name === 'AbortError';
      err = new SourceError('down', slow ? `${source.name} took too long to answer` : `${source.name} could not be reached`);
    }
    if (['not_found', 'plan', 'bad_request'].includes(err.kind)) {
      // The service is fine; it just had nothing for us.
      if (source.freeFailures) await refund(ctx.db, source, now, user).run();
      if (!err.odd) await noteSuccess(ctx, source);
    } else {
      await noteFailure(ctx, source, row, err, user);
    }
    throw err;
  }
}
