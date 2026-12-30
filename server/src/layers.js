// Asks the sources for one kind of answer, best first, until one gives it.
import { Fail } from './answer.js';
import { callSource, rows, SourceError, unusable } from './call.js';
import { later, spend } from './installs.js';
import { leftForUser, spareFor } from './quota.js';
import { together } from './rake.js';
import { ORDER } from './sources/index.js';
import { MINUTE } from './time.js';

const EMPTY = 3600; // seconds to remember "no trains between these stations"
const NOBODY = 6 * 3600; // and that no source knows a train number, which a new timetable can take away for good

const keyFor = (what, p) => `${what}|${Object.values(p).map((v) => v ?? '').join('|')}`;

const SHARED = 30 * MINUTE; // for a phone's own look an answer another phone got half an hour ago is good enough
/** A kept answer, still good. `source` says who gave it and when. */
async function kept(ctx, key) {
  const r = await ctx.db.prepare("SELECT source, body, fetched_at FROM cache WHERE key = ?1 AND (expires_at > ?2 OR (?3 = 1 AND source <> '' AND fetched_at > ?4))").bind(key, ctx.now(), ctx.auto && !ctx.fresh ? 1 : 0, ctx.now() - SHARED).first();
  return r && { from: r.source, data: JSON.parse(r.body), fetchedAt: r.fetched_at };
}

/** What the phone is told when nobody could answer: every reason, in plain words. */
function verdict(errors) {
  const asked = errors.filter((e) => !['off', 'not_configured'].includes(e.kind));
  const told = asked.length ? asked : errors.filter((e) => e.kind !== 'off');
  const say = [...new Set(told.map((e) => e.say))].join('. ') || 'No source is switched on for this';
  const has = (k) => errors.some((e) => e.kind === k);
  const error = has('not_found') ? 'not_found' : has('bad_request') ? 'bad_request' : has('quota') ? 'quota'
    : has('down') ? 'down' : has('bad_data') ? 'bad_data' : 'not_configured';
  const sure = errors.every((e) => ['not_found', 'off', 'not_configured'].includes(e.kind));
  const none = error === 'not_found' && sure;
  return Object.assign(new Fail(error, none ? 'No source has anything for this. Check the number, the station or the date.' : say + '.'), { sure: none });
}

const EVEN = new Set(['live', 'board', 'coach']);
/**
 * The first in line stays first, so that the word on a train does not jump between two services. Only when another one has more
 * than twice as much left today does that one go first, so neither runs dry while the other is hardly used. Credits come last.
 */
function evenly(ctx, line, all) {
  const left = (s) => (s.quota.total || unusable(ctx.env, s) ? -1 : leftForUser(ctx.env, s, all.get(s.id) ?? {}, ctx.now(), ctx.near));
  const best = line.reduce((a, b) => (left(b) > left(a) ? b : a), line[0]);
  return line.length < 2 || left(best) <= 2 * Math.max(0, left(line[0])) ? line : [best, ...line.filter((s) => s !== best)];
}

const SPARE = 8; // a second opinion is only asked for while this many of the day's questions are left

/** Asks the next service too, where a second opinion is worth a question. Its silence changes nothing. */
async function second(ctx, what, first, others, params) {
  const all = await rows(ctx.db);
  const s = others.find((x) => !unusable(ctx.env, x) && leftForUser(ctx.env, x, all.get(x.id) ?? {}, ctx.now()) >= SPARE);
  if (!s) return first;
  try {
    return together(first, await callSource(ctx, s, s[what].ask(params), (_, json) => s[what].read(json, params, ctx.now()), { timeout: 5000 }), s.name);
  } catch (e) {
    if (!(e instanceof SourceError)) throw e;
    return first;
  }
}

/**
 * The sources a phone's own look may use. Credits that never come back are left for people. When every source that starts anew
 * has nothing left at all, that is said; otherwise the look only comes later.
 */
async function sparing(ctx, line) {
  const all = await rows(ctx.db), now = ctx.now(), row = (s) => all.get(s.id) ?? {}, use = line.filter((s) => !unusable(ctx.env, s) && !s.quota.total);
  const free = use.filter((s) => spareFor(ctx.env, s, row(s), now, !['owner', 'admin'].includes(ctx.who?.kind ?? 'admin')));
  if (free.length) return free;
  if (use.length && line.every((s) => unusable(ctx.env, s) || leftForUser(ctx.env, s, row(s), now) === 0)) throw new Fail('quota', 'The free live services have given all they give today. They open again at midnight.');
  throw later();
}

/**
 * what: a key of ORDER. params: checked by the route, in a fixed order.
 * only: the sources to choose from, when not every one of them will do.
 * A PNR question is never kept: neither the question nor the answer touches the database.
 */
export async function ask(ctx, what, params, only = ORDER[what]) {
  const secret = what === 'pnr';
  const key = secret ? null : keyFor(what, params);
  if (key) {
    const hit = await kept(ctx, key);
    if (hit?.from === '') throw verdict([new SourceError('not_found', '')]);
    if (hit && only.some((s) => s.id === hit.from)) return { ...hit, source: ORDER[what].find((s) => s.id === hit.from) };
  }
  let line = only.filter((s) => !s[what].can || s[what].can(params));
  // Shortly before a journey and on the way, the app's own look counts as much as its owner's.
  if (ctx.auto && !ctx.near) line = await sparing(ctx, line);
  await spend(ctx);
  if (what === 'schedule' || what === 'between') {
    const all = await rows(ctx.db), now = ctx.now();
    // Requests that come back every month are cheaper than credits that never do.
    const left = new Map(line.map((s) => {
      const n = unusable(ctx.env, s) ? -1 : leftForUser(ctx.env, s, all.get(s.id) ?? {}, now);
      return [s, s.quota.total ? Math.min(n, 0.5) : n];
    }));
    line = [...line].sort((a, b) => left.get(b) - left.get(a));
  } else if (EVEN.has(what)) line = evenly(ctx, line, await rows(ctx.db));
  const errors = [];
  for (const [i, source] of line.entries()) {
    const call = source[what];
    try {
      let data = await callSource(ctx, source, call.ask(params), (_, json) => call.read(json, params, ctx.now()), { timeout: call.timeout });
      if (what === 'coach') data = await second(ctx, what, data, line.slice(i + 1), params);
      const fetchedAt = ctx.now();
      const nothing = what === 'between' && data.trains.length === 0;
      const keep = nothing ? Math.min(call.keep, EMPTY) : call.keep;
      if (key && keep > 0) {
        await ctx.db.prepare('INSERT OR REPLACE INTO cache(key, source, body, fetched_at, expires_at) VALUES (?1, ?2, ?3, ?4, ?5)')
          .bind(key, source.id, JSON.stringify(data), fetchedAt, fetchedAt + keep * 1000).run();
      }
      return { source, data, fetchedAt };
    } catch (e) {
      if (!(e instanceof SourceError)) throw e;
      if (call.none && e.code === call.none.code) return { source, data: call.none.data, fetchedAt: ctx.now() };
      errors.push(e);
      if (e.final) break;
    }
  }
  const said = verdict(errors);
  if (ctx.auto && !ctx.near && said.error === 'quota') throw later();
  if (what === 'schedule' && said.sure) {
    await ctx.db.prepare("INSERT OR REPLACE INTO cache(key, source, body, fetched_at, expires_at) VALUES (?1, '', 'null', ?2, ?3)").bind(key, ctx.now(), ctx.now() + NOBODY * 1000).run();
  }
  throw said;
}
