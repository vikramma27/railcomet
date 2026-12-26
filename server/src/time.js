// Everything in Indian Standard Time. India has no daylight saving, so a fixed offset is exact.
const OFFSET = 330 * 60_000;
export const MINUTE = 60_000;
export const HOUR = 3_600_000;
export const DAY = 86_400_000;

const pad = (n) => String(n).padStart(2, '0');

/** An instant as 2026-12-27T17:42:00+05:30. */
export const ist = (ms) => new Date(ms + OFFSET).toISOString().slice(0, 19) + '+05:30';
export const istDate = (ms) => new Date(ms + OFFSET).toISOString().slice(0, 10);
/** Minutes after midnight, IST. */
export const istMinute = (ms) => Math.floor((((ms + OFFSET) % DAY) + DAY) % DAY / MINUTE);
/** The instant a date begins in India. */
export const midnight = (date) => Date.parse(date + 'T00:00:00Z') - OFFSET;

const LENGTH = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
/** Plain arithmetic, no Date objects: a long list asks this thousands of times. */
export function isDate(s) {
  if (typeof s !== 'string' || !/^\d{4}-\d\d-\d\d$/.test(s)) return false;
  const y = +s.slice(0, 4), m = +s.slice(5, 7), d = +s.slice(8);
  const leap = m === 2 && y % 4 === 0 && (y % 100 !== 0 || y % 400 === 0);
  return m >= 1 && m <= 12 && d >= 1 && d <= LENGTH[m - 1] + (leap ? 1 : 0);
}
export const addDays = (date, n) =>
  new Date(Date.parse(date + 'T00:00:00Z') + n * DAY).toISOString().slice(0, 10);
export const daysBetween = (a, b) =>
  Math.round((Date.parse(b + 'T00:00:00Z') - Date.parse(a + 'T00:00:00Z')) / DAY);

/** 31-01-2027 to 2027-01-31, or null. */
export function fromDmy(s) {
  const m = /^(\d\d)-(\d\d)-(\d{4})$/.exec(typeof s === 'string' ? s : '');
  const d = m && `${m[3]}-${m[2]}-${m[1]}`;
  return d && isDate(d) ? d : null;
}
export const toDmy = (date) => `${date.slice(8)}-${date.slice(5, 7)}-${date.slice(0, 4)}`;

/** 08:25 to 505, or null. */
export function clock(s) {
  const m = /^([01]\d|2[0-3]):([0-5]\d)$/.exec(typeof s === 'string' ? s : '');
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
}
/** An IST instant from a date and minutes after its midnight (which may pass 1440). */
export const at = (date, minutes) => ist(midnight(date) + minutes * MINUTE);

/** Re-writes an instant that carries an offset as IST. Without an offset it is not an instant: null. */
export function toIst(s) {
  if (typeof s !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?(Z|[+-]\d\d:?\d\d)$/.test(s)) return null;
  const ms = Date.parse(s);
  return Number.isNaN(ms) ? null : ist(ms);
}

export const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
/** 2027-01-31 to 31 Jan 2027. */
export const spoken = (date) => `${Number(date.slice(8))} ${MONTHS[Number(date.slice(5, 7)) - 1]} ${date.slice(0, 4)}`;
export const hhmm = (minutes) => `${pad(Math.floor(minutes / 60) % 24)}:${pad(minutes % 60)}`;
