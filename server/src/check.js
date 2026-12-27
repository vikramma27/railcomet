// Strict readers for other people's answers. A field that is missing or of the wrong
// kind throws BadData with OUR name for the field, never the source's text.
import { clock, isDate, toIst } from './time.js';

export class BadData extends Error {
  constructor(field) { super('bad_data'); this.field = field; }
}
export const need = (ok, field) => { if (!ok) throw new BadData(field); };

const gone = (v) => v === undefined || v === null || v === '';
export const str = (v, f) => { need(typeof v === 'string' && v.trim() !== '', f); return v.trim(); };
export const optStr = (v, f) => (gone(v) ? null : str(v, f));
export const num = (v, f) => { need(typeof v === 'number' && Number.isFinite(v), f); return v; };
export const optNum = (v, f) => (gone(v) ? null : num(v, f));
export const int = (v, f) => { need(Number.isInteger(v), f); return v; };
export const optInt = (v, f) => (gone(v) ? null : int(v, f));
export const bool = (v, f) => { need(typeof v === 'boolean', f); return v; };
export const obj = (v, f) => { need(v !== null && typeof v === 'object' && !Array.isArray(v), f); return v; };
export const optObj = (v, f) => (gone(v) ? null : obj(v, f));
export const arr = (v, f, max = 5000) => { need(Array.isArray(v) && v.length <= max, f); return v; };
export const date = (v, f) => { need(isDate(v), f); return v; };
export const instant = (v, f) => { const t = toIst(v); need(t !== null, f); return t; };
export const optInstant = (v, f) => (gone(v) ? null : instant(v, f));
export const time = (v, f) => { const t = clock(v); need(t !== null, f); return t; };
export const optTime = (v, f) => (gone(v) ? null : time(v, f));
export const code = (v, f) => {
  need(typeof v === 'string' && /^[A-Z0-9]{1,8}$/.test(v.trim().toUpperCase()), f);
  return v.trim().toUpperCase();
};
export const optCode = (v, f) => (gone(v) ? null : code(v, f));
export const same = (a, b, f) => need(String(a) === String(b), f);

const WEEK = ['mon', 'tue', 'wed', 'thu', 'fri', 'sat', 'sun'];
/** ["Mon","WED"] to 1010000. `shift` moves each day on, for a station reached days later. */
export function week(list, f, shift = 0) {
  const out = Array(7).fill('0');
  for (const d of arr(list, f, 7)) {
    const i = WEEK.indexOf(String(d).slice(0, 3).toLowerCase());
    need(i >= 0, f);
    out[(i + shift) % 7] = '1';
  }
  need(out.includes('1'), f);
  return out.join('');
}

/** A source's word for the kind of train, as one of the codes in docs/contracts.md. */
export function trainType(raw) {
  if (gone(raw)) return null;
  const t = String(raw).toUpperCase().replace(/[^A-Z]+/g, ' ').trim();
  const table = [
    [/VANDE/, 'VB'], [/TEJAS/, 'TEJ'], [/RAJDHANI/, 'RAJ'], [/DURONTO/, 'DUR'], [/GARIB/, 'GR'],
    [/JAN SHATABDI/, 'JS'], [/HUMSAFAR/, 'HUM'], [/SHATABDI/, 'OTH'], [/MEMU/, 'MEMU'],
    [/SUBURBAN|LOCAL|\bEMU\b/, 'SUB'], [/PASSENGER|DEMU/, 'PAS'], [/SUPERFAST|^SF$/, 'SF'],
    [/MAIL|EXPRESS|^EXP$/, 'EXP'],
  ];
  for (const [re, out] of table) if (re.test(t)) return out;
  return 'OTH';
}

/**
 * Clock times along a route to minutes after the first midnight, using the source's own day
 * numbers (1 = the starting day). Time must never run backwards, or it is bad data.
 * rows: [{c, a, d, km, aDay, dDay}], or `day` when the source gives one day for both times.
 */
export function unroll(rows, f) {
  need(rows.length >= 2, f);
  let last = 0, km = 0;
  return rows.map((r, i) => {
    let { aDay = null, dDay = null } = r;
    if (r.day !== undefined) {
      aDay = dDay = r.day;
      // A halt across midnight has one day number for two dates. The next stop tells which it was.
      if (r.a !== null && r.d !== null && r.d < r.a) {
        if (rows[i + 1]?.day === r.day) aDay -= 1; else dDay += 1;
      }
    }
    const step = (t, day, what) => {
      if (t === null) return null;
      need(Number.isInteger(day) && day >= 1 && day <= 7, `${f}.${what}Day`);
      const m = (day - 1) * 1440 + t;
      need(m >= last, `${f}.${what}`);
      return (last = m);
    };
    const a = step(r.a, aDay, 'arrival'), d = step(r.d, dDay, 'departure');
    need(a !== null || d !== null, f);
    if (r.km !== null) { need(r.km >= km, f + '.distance'); km = r.km; }
    return { c: r.c, a, d, km: r.km, ...(r.p ? { p: r.p } : {}) };
  });
}

/** Arrival counted from the same midnight as the departure; the two sources of truth must agree. */
export function arrival(dep, arrClock, duration, days, f) {
  const out = Number.isInteger(duration) ? dep + duration : arrClock + days * 1440;
  need(out >= dep && out % 1440 === arrClock, f);
  return out;
}
/** A platform as it is painted: "2", "10A", or "3/4" when it can be either. Anything else, such as 0 or a dash, means that nobody knows it yet. */
export const platform = (v) => {
  const l = String(v ?? '').split(/[,/&]/).map((x) => /^(?:(?:PLATFORM|PF)[\s.#:-]*(?:NO[\s.:-]*)?)?0*([1-9]\d?[A-Z]?)$/i.exec(x.trim())?.[1].toUpperCase());
  return l.length <= 4 && l.every(Boolean) ? [...new Set(l)].join('/') : null;
};
/** The platform on a board with how sure it is. */
export const track = (v, announced, usual) => { const p = platform(v); return { platform: p, platformConfirmed: p !== null && announced, platformUsual: p !== null && usual }; };
/** Coach names as they are painted: "S5", never "S05" or "S-5". */
export const rake = (list, f) => {
  need(list.length > 1 && list.length <= 60, f);
  return list.map((x) => str(x, f).trim().toUpperCase().replace(/^([A-Z]{1,3})[\s-]*0*(\d{1,2})$/, '$1$2'));
};
/** Coach, seat number and berth word, each on its own. The railway writes 0 and -1 where nothing has been given yet, and those are never shown as a seat. */
export const berth = (coach, no, word) => {
  const c = String(coach ?? '').trim().toUpperCase(), n = Number(/^0*(\d{1,3})(?!\d)/.exec(String(no ?? '').trim())?.[1] ?? 0), w = String(word ?? '').trim().toUpperCase();
  const has = /^[A-Z]{1,3}\d{0,2}$/.test(c);
  return { coach: has ? c : null, berth: has && n > 0 ? String(n) : null, spot: has && n > 0 && /^[A-Z][A-Z ]{1,20}$/.test(w) ? w : null };
};
