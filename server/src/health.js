// How every source is doing, in words the owner can act on.
import { rows, unusable } from './call.js';
import { allowance, leftForUser, reached } from './quota.js';
import { client, FCM, pushProblem } from './push.js';
import { irctcdev, ORDER, railradar, SOURCES } from './sources/index.js';
import { granted } from './sources/srpress.js';
import { addDays, HOUR, ist, istDate, istMinute, midnight } from './time.js';
import { WATCH_LATE } from './up.js';

const orNull = (ms) => (ms ? ist(ms) : null);

/** Sources asked on a timetable go stale when they have been silent too long. */
function silent(id, row, now) {
  const m = istMinute(now);
  if (id === 'irctcdev') return m >= 5 * 60 && m <= 22 * 60 && now - row.last_ok > 1.5 * HOUR;
  if (id === 'railradar') return now - row.last_ok > 8 * HOUR;
  if (id === 'indianrailapi') return now - row.last_ok > 26 * HOUR;
  if (id === 'sr-press' || id === 'x-posts') return now - row.last_ok > HOUR;
  return false; // asked only when a phone asks
}

function stateOf(env, source, row, now) {
  const stop = unusable(env, source);
  if (stop) return [stop.kind, stop.say];
  if (source.id === 'sr-press' && !granted(env)) return ['not_configured', 'Waiting for Southern Railway to allow this; nothing is requested until then'];
  const resting = row.open_until > now;
  // X counts everyone who uses Cloudflare's addresses together, so its page mostly refuses this server. That is no fault to report.
  if (source.id === 'x-embed' && (row.err_kind || !row.last_ok)) return ['stale', row.err_kind ? 'Backup only. X does not let this server in just now' : 'Backup only. Not needed so far'];
  if (row.err_kind === 'key') return ['needs_attention', row.err_text];
  if (row.err_kind === 'quota' && (resting || !row.last_ok)) return ['quota', row.err_text];
  if (source.quota.month || source.quota.total) {
    const a = allowance(env, source, row, now);
    if (a.monthUsed >= a.monthLimit) return ['quota', a.period === 'total' ? 'The free credits are used up' : 'The free requests for this month are used up'];
  }
  if (source.quota.day && row.day_used >= source.quota.day && allowance(env, source, row, now).dayUsed >= source.quota.day) return ['quota', 'The free requests for today are used up'];
  // This one fails at random, and the next question or two is answered. While that goes on, nothing is missing.
  if (source.burst && row.err_kind === 'down' && now - row.last_ok < HOUR / 2) return ['ok', 'Working. Some questions have to be asked again'];
  if (row.err_kind === 'bad_data' || (row.err_kind === 'down' && (resting || row.fails >= 3 || !row.last_ok))) return ['down', row.err_text];
  if (!row.last_ok) return ['stale', source.keyName === null ? 'Not asked yet' : 'The key is saved but has not been used yet'];
  if (silent(source.id, row, now)) return ['stale', `Nothing new since ${ist(row.last_ok).slice(11, 16)} on ${ist(row.last_ok).slice(0, 10)}`];
  return ['ok', source.note ?? 'Working'];
}

function usage(env, source, row, now) {
  if (source.blockedBecause || source.unmetered || source.id === 'sr-press') return null;
  const a = allowance(env, source, row, now), day = a.period === 'day';
  return {
    period: a.period, used: day ? a.dayUsed : a.monthUsed, limit: day ? a.dayLimit : a.monthLimit,
    resetAt: orNull(a.resetAt), today: a.dayUsed, todayLimit: source.quota.day ?? null,
  };
}

/**
 * What people can ask for, in the few kinds they know, and who can answer all of it. Kinds that the same services answer are
 * one kind here. The last one is looked up by the server itself.
 */
const KINDS = [
  ['pnr', ORDER.pnr], ['live', ORDER.live], ['board', ORDER.board], ['seats', ORDER.seats],
  ['times', ORDER.schedule], ['way', SOURCES.filter((s) => s.id === 'tomtom')], ['alerts', [irctcdev, railradar], true], ['sky', ORDER.sky],
];

/** The free checks of every kind, all its services added up. One that cannot be used at all does not count. */
function checks(env, all, now) {
  return KINDS.flatMap(([id, line, own]) => {
    const use = line.filter((s) => !unusable(env, s));
    if (!use.length) return [];
    const out = { id, used: 0, limit: 0, once: 0, resetAt: null, daily: true, ready: false, opensAt: null };
    const soonest = (a, b) => (a === null ? b : b === null ? a : Math.min(a, b));
    for (const s of use) {
      const row = all.get(s.id) ?? { fails: 0, open_until: 0 }, a = allowance(env, s, row, now), day = a.period === 'day';
      const limit = day ? a.dayLimit : own ? a.autoMonthLimit : a.monthLimit;
      out.limit += limit;
      out.used += Math.min(limit, day ? a.dayUsed : a.monthUsed);
      if (a.period === 'total') out.once += limit;
      else out.resetAt = soonest(out.resetAt, a.resetAt);
      if (!day) out.daily = false;
      const stop = own ? reached(s, a, false) : null, spent = own ? stop && stop.scope !== 'minute' : leftForUser(env, s, row, now, true) === 0;
      const gone = (day ? a.dayUsed : a.monthUsed) >= limit, rests = row.open_until > now;
      if (!spent && !rests && row.err_kind !== 'key') out.ready = true;
      // A wrong key does not get right by waiting.
      else if (row.err_kind !== 'key') out.opensAt = soonest(out.opensAt, spent ? (gone ? a.resetAt : midnight(addDays(istDate(now), 1))) : row.open_until);
    }
    return [{ ...out, resetAt: orNull(out.resetAt), opensAt: out.ready ? null : orNull(out.opensAt) }];
  });
}

export async function health(ctx) {
  const all = await rows(ctx.db), now = ctx.now(), { env, db } = ctx;
  const sources = SOURCES.map((s) => {
    const row = all.get(s.id) ?? { fails: 0, open_until: 0 };
    const [state, message] = stateOf(env, s, row, now);
    return {
      id: s.id, name: s.name, label: s.label, state, message,
      lastSuccess: orNull(row.last_ok), lastError: row.err_text ?? null, lastErrorAt: orNull(row.last_err_at), quota: usage(env, s, row, now),
    };
  });
  const f = all.get(FCM.id) ?? {}, wrong = pushProblem(env);
  const { n, watch } = await db.prepare("SELECT (SELECT CAST(value AS INTEGER) FROM kv WHERE key = 'watch') AS watch, (SELECT COUNT(*) FROM devices WHERE id <> '*') + (SELECT COUNT(*) FROM installs WHERE kind IN ('phone', 'guest')) AS n").first();
  const push = {
    state: !env.FCM_SERVICE_ACCOUNT ? 'not_configured' : wrong || f.err_kind === 'key' ? 'needs_attention' : f.err_kind ? 'down' : f.last_ok ? 'ok' : 'stale',
    message: wrong ?? (f.err_kind ? f.err_text : f.last_ok ? 'Working' : 'No message sent yet'),
    lastSuccess: orNull(f.last_ok), lastError: f.err_text ?? null, lastErrorAt: orNull(f.last_err_at), phones: n, clientSaved: client(env) !== null,
  };
  // Whoever watches this server is watched too. Only the owner can do something about it, so only their phones hear of it as a fault.
  const ours = ctx.who?.kind === 'owner' || ctx.who?.kind === 'admin', silent = watch && now - watch > WATCH_LATE;
  sources.push({
    id: 'watch', name: 'Watch on GitHub', label: 'third_party', state: !watch ? 'stale' : !silent ? 'ok' : ours ? 'needs_attention' : 'stale',
    message: !watch ? 'Has not looked at this server yet' : silent ? `Has not looked at this server since ${ist(watch).slice(11, 16)} on ${ist(watch).slice(0, 10)}` : 'Looks at this server every ten minutes or so',
    lastSuccess: orNull(watch), lastError: null, lastErrorAt: null, quota: null,
  });
  return { sources, checks: checks(env, all, now), push };
}
