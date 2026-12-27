// How every source is doing, in words the owner can act on.
import { rows, unusable } from './call.js';
import { allowance } from './quota.js';
import { client, FCM, pushProblem } from './push.js';
import { SOURCES } from './sources/index.js';
import { granted } from './sources/srpress.js';
import { HOUR, ist, istMinute } from './time.js';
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
  return { sources, push };
}
