// The allowance ledger. A call is counted BEFORE it is made, in one SQL statement, so two
// requests at the same moment can never both take the last one.
import { addDays, daysBetween, istDate, istMinute, midnight, MINUTE, spoken } from './time.js';

/** The dates a monthly allowance starts and ends, for a given start day (1 to 31). */
export function monthWindow(today, startDay = 1) {
  const lastDay = (y, m) => new Date(Date.UTC(y, m, 0)).getUTCDate(); // m counts from 1
  const start = (y, m) => {
    if (m === 0) { y -= 1; m = 12; }
    if (m === 13) { y += 1; m = 1; }
    const d = Math.min(startDay, lastDay(y, m));
    return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
  };
  const y = Number(today.slice(0, 4)), m = Number(today.slice(5, 7));
  return start(y, m) <= today
    ? { from: start(y, m), until: start(y, m + 1) }
    : { from: start(y, m - 1), until: start(y, m) };
}

const startDay = (env, source) => {
  const n = Number(env[`${source.id.toUpperCase()}_MONTH_START`] ?? 1);
  return Number.isInteger(n) && n >= 1 && n <= 31 ? n : 1;
};
const totalOf = (env, source) => {
  const n = Number(env[`${source.id.toUpperCase()}_CREDITS`]);
  return Number.isInteger(n) && n > 0 ? n : source.quota.total;
};

/**
 * What is used and what may still be used right now.
 * People's own requests are paced: automatic checks keep their share to the end of the month,
 * and one busy day may take at most twice an even share of what is left.
 */
export function allowance(env, source, row, now) {
  const q = source.quota, today = istDate(now);
  const minKey = Math.floor(now / MINUTE);
  const dayUsed = row.day_key === today ? row.day_used : 0;
  const dayUser = row.day_key === today ? row.day_user : 0;
  const out = {
    minKey, dayKey: today, dayUsed, dayUser,
    minUsed: row.min_key === minKey ? row.min_used : 0, minLimit: q.minute,
    dayLimit: q.day ?? 1e9, userDayLimit: q.day ?? 1e9, autoDayLimit: q.auto ? q.auto + 2 : 0,
    monthKey: 'none', monthUsed: 0, monthLimit: 1e9, userMonthLimit: 1e9, period: 'day',
    resetAt: midnight(addDays(today, 1)),
  };
  if (q.month) {
    const w = monthWindow(today, startDay(env, source));
    out.period = 'month';
    out.monthKey = w.from;
    out.monthUsed = row.month_key === w.from ? row.month_used : 0;
    out.monthLimit = out.userMonthLimit = q.month;
    out.resetAt = midnight(w.until);
    const days = daysBetween(today, w.until);           // today counts
    const before = Math.max(0, out.monthUsed - dayUsed); // used before today
    // The server's own looks step back while little is left, so that people do not go without.
    const each = (q.month - before) / days, all = q.auto ?? 0;
    out.auto = each >= all + 1 ? all : each >= all / 2 + 1 ? all / 2 : Math.min(all, 2);
    out.autoDayLimit = all ? out.auto + 2 : 0;
    const free = q.month - before - out.auto * days;
    const share = Math.floor(free / days);
    // Always leave at least one for each day still to come.
    const spare = Math.max(Math.min(free, 1), free - (days - 1), 0);
    out.userDayLimit = Math.min(out.dayLimit, spare, Math.max(4, share * 2));
    // Somebody's train is about to leave: that may borrow from the days still to come, down to one request for each.
    out.nearDayLimit = Math.min(out.dayLimit, spare);
  } else if (q.total) {
    out.period = 'total';
    out.monthKey = 'total';
    out.monthUsed = row.month_key === 'total' ? row.month_used : 0;
    out.monthLimit = out.userMonthLimit = totalOf(env, source);
    out.autoMonthLimit = out.monthLimit - (q.keepForUser ?? 0);
    out.userDayLimit = Math.min(out.dayLimit, q.userDay ?? 1e9);
    out.resetAt = null;
  }
  out.autoMonthLimit ??= out.monthLimit;
  out.nearDayLimit ??= out.userDayLimit;
  return out;
}

/** How many of a person's own requests this source could still take today. */
export function leftForUser(env, source, row, now, near = false) {
  const a = allowance(env, source, row, now);
  return Math.max(0, Math.min((near ? a.nearDayLimit : a.userDayLimit) - a.dayUser, a.dayLimit - a.dayUsed, a.monthLimit - a.monthUsed));
}

/**
 * How many of today's questions may have been asked by now, for a look nobody asked for. The day's share is given out evenly
 * between four in the morning and midnight, and a part always stays for people. At the end of a month the share grows by itself,
 * because what is left would be lost.
 */
export function paced(a, now) {
  return Math.ceil(a.userDayLimit * 0.6 * Math.min(1, Math.max(0.1, (istMinute(now) / 60 - 3) / 20)));
}

/** Plain words for whichever limit is reached, or null. */
export function reached(source, a, user) {
  if (a.monthUsed >= (user ? a.userMonthLimit : a.autoMonthLimit)) {
    return a.period === 'total'
      ? { scope: 'total', say: `${source.name}'s free credits are used up`, until: null }
      : { scope: 'month', say: `${source.name}'s free requests for this month are used up until ${spoken(istDate(a.resetAt))}`, until: a.resetAt };
  }
  if (a.dayUsed >= a.dayLimit || (user ? a.dayUser >= a.userDayLimit : a.dayUsed - a.dayUser >= a.autoDayLimit)) {
    return { scope: 'day', say: `${source.name}'s share for today is used up; it opens again at midnight`, until: midnight(addDays(a.dayKey, 1)) };
  }
  if (a.minUsed >= a.minLimit) {
    return { scope: 'minute', say: `${source.name} has been asked too often this minute; try again shortly`, until: (a.minKey + 1) * MINUTE };
  }
  return null;
}

/** Whether a look nobody asked for may still use this source just now. */
export function spareFor(env, source, row, now, shared) {
  const own = allowance(env, source, row, now), a = shared ? forAll(own) : own;
  return !reached(source, a, true) && a.dayUser < paced(a, now);
}

/** Half of what people may ask in a day is for everybody's phones. The rest is kept for the owner's, whose keys these are. */
const forAll = (a) => ({ ...a, userDayLimit: Math.max(1, Math.floor(a.userDayLimit / 2)) });

/**
 * How long a service whose month is used up is left alone before one question tries it again. Its month may start on another
 * day than we think, and a refused question costs nothing.
 */
export const TRY_AGAIN = 6 * 60 * MINUTE;

/** Takes one request out of the allowance. Returns null when it was taken, else the limit reached. */
export async function reserve(db, env, source, row, now, user, shared = false, near = false) {
  // Near a journey the owner's phones may borrow. Everybody else's then get the whole of the day's share instead of half.
  const limits = (r) => { const own = allowance(env, source, r, now); return near ? (shared ? own : { ...own, userDayLimit: own.nearDayLimit }) : shared ? forAll(own) : own; };
  const a = limits(row);
  const full = reached(source, a, user);
  if (full) return full;
  const got = await db.prepare(`
    UPDATE sources SET
      min_used = CASE WHEN min_key = ?1 THEN min_used + 1 ELSE 1 END, min_key = ?1,
      day_used = CASE WHEN day_key = ?2 THEN day_used + 1 ELSE 1 END,
      day_user = CASE WHEN day_key = ?2 THEN day_user + ?3 ELSE ?3 END, day_key = ?2,
      month_used = CASE WHEN month_key = ?4 THEN month_used + 1 ELSE 1 END, month_key = ?4,
      last_try = ?5
    WHERE id = ?6
      AND (min_key IS NOT ?1 OR min_used < ?7)
      AND (day_key IS NOT ?2 OR (day_used < ?8 AND (?3 = 0 OR day_user < ?9)))
      AND (month_key IS NOT ?4 OR month_used < ?10)
    RETURNING id`)
    .bind(a.minKey, a.dayKey, user ? 1 : 0, a.monthKey, now, source.id, a.minLimit, a.dayLimit,
      a.userDayLimit, user ? a.userMonthLimit : a.autoMonthLimit).first();
  if (got) return null;
  // Someone else took the last one between our look and our claim.
  const again = await db.prepare('SELECT * FROM sources WHERE id = ?1').bind(source.id).first();
  return reached(source, limits(again), user)
    ?? { scope: 'minute', say: `${source.name} is busy; try again shortly`, until: now + MINUTE };
}

/** Gives one back, for services that do not count a failed request. */
export const refund = (db, source, now, user) => db.prepare(`
  UPDATE sources SET min_used = MAX(0, min_used - 1), day_used = MAX(0, day_used - 1),
    day_user = MAX(0, day_user - ?2), month_used = MAX(0, month_used - 1)
  WHERE id = ?1 AND day_key = ?3`).bind(source.id, user ? 1 : 0, istDate(now));

