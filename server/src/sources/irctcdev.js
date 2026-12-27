// irctc.dev, an independent service, not IRCTC. Documented at https://irctc.dev/llms-full.txt
// (read 27 Dec 2026). 10,000 credits once at sign-up, 600 requests in 10 minutes.
// No other free service answers PNR and seat questions, so the last 1,500 credits are kept for those people ask.
// Its terms allow only temporary caching for speed, so live answers from here are never kept
// and timetables are kept one day, not seven.
import * as c from '../check.js';
import { addDays, at, clock, fromDmy, istDate, MONTHS, toDmy } from '../time.js';

const BASE = 'https://api.irctc.dev/api/v1';
const enc = encodeURIComponent;
const get = (path, query = {}) => {
  const q = new URLSearchParams(query);
  return { url: BASE + path + (q.size ? `?${q}` : '') };
};
const ok = (j) => { c.need(j?.success === true, 'success'); return c.obj(j, 'answer'); };

/** "Nov 23, 2026 10:05:00 AM" to a date. */
function wordDate(s, f) {
  const m = /^([A-Z][a-z]{2}) (\d{1,2}), (\d{4})\b/.exec(c.str(s, f));
  const month = m ? MONTHS.indexOf(m[1]) + 1 : 0;
  return c.date(m && `${m[3]}-${String(month).padStart(2, '0')}-${m[2].padStart(2, '0')}`, f);
}
/** "12:16*" is an estimate; the star is the only difference. */
const starred = (v, f) => {
  if (v === null || v === undefined) return null;
  const m = clock(c.str(v, f).replace(/\*$/, ''));
  c.need(m !== null, f);
  return m;
};
/** A clock time without a date: the instant nearest to now. The board covers only a few hours. */
function nearest(minutes, now) {
  if (minutes === null) return null;
  const today = istDate(now);
  return [-1, 0, 1].map((n) => at(addDays(today, n), minutes))
    .sort((a, b) => Math.abs(Date.parse(a) - now) - Math.abs(Date.parse(b) - now))[0];
}

export const irctcdev = {
  id: 'irctcdev', name: 'irctc.dev', label: 'third_party', home: 'https://irctc.dev', keyName: 'IRCTCDEV_KEY',
  quota: { minute: 60, total: 10000, auto: 96, keepForUser: 1500, userDay: 200 },
  address: (req, key) => ({ ...req, headers: { 'x-api-key': key } }),
  codeOf: (j) => (typeof j?.code === 'string' ? j.code : null),
  notFound: ['NOT_FOUND'],
  keyDead: ['FORBIDDEN', 'UNAUTHORIZED'],
  wrong: { INVALID_PNR: 'does not know this PNR. Check the ten digits. The railway also deletes a PNR some days after the journey' },

  board: {
    keep: 0,
    ask: (p) => get(`/live/station/${enc(p.station)}`, { hours: '4' }),
    read(j, p, now) {
      const d = ok(j);
      c.same(d.stationCode, p.station, 'stationCode');
      return {
        station: p.station,
        rows: c.arr(d.trains, 'trains', 1000).map((t) => {
          const a = c.obj(t.arrival, 'arrival'), dp = c.obj(t.departure, 'departure');
          const side = (x, end) => {
            if (c.bool(x[end], end)) return { exp: null, sch: null, late: null };
            const exp = nearest(starred(x.actualOrEstimated, 'actualOrEstimated'), now), s = starred(x.scheduled, 'scheduled');
            const late = c.optInt(x.delayMinutes, 'delayMinutes');
            // The booked time is the expected time less the delay; both must name the same clock time.
            let sch = s === null ? null : nearest(s, now);
            if (exp !== null && s !== null && late !== null) {
              const ms = Date.parse(exp) - late * 60_000;
              sch = [-1, 0, 1].map((n) => at(addDays(istDate(ms), n), s)).sort((m, n) => Math.abs(Date.parse(m) - ms) - Math.abs(Date.parse(n) - ms))[0];
            }
            return { exp, sch, late };
          };
          const A = side(a, 'isSource'), D = side(dp, 'isDestination');
          const route = /^([A-Z0-9]{1,8})-([A-Z0-9]{1,8})$/.exec(c.str(t.route, 'route'));
          const pf = c.optObj(t.platform, 'platform');
          return {
            trainNo: c.str(t.trainNo, 'trainNo'), trainName: c.str(t.trainName, 'trainName'),
            from: route ? route[1] : null, to: route ? route[2] : null,
            schArr: A.sch, schDep: D.sch, expArr: A.exp, expDep: D.exp, delayMin: D.late ?? A.late,
            ...c.track(pf?.number, pf ? !c.bool(pf.isProvisional, 'platform.isProvisional') : false, false),
            // The board says late or on time, never where the train is.
            state: 'unknown',
          };
        }),
      };
    },
  },

  pnr: {
    // The railway's own answer can take several seconds; an impossible number took six.
    timeout: 20_000,
    ask: (p) => get(`/pnr/${p.pnr}`),
    read(j, p) {
      const d = c.obj(ok(j).data, 'data');
      c.same(d.pnr, p.pnr, 'pnr');
      const chart = c.str(d.chartStatus, 'chartStatus').toLowerCase();
      return {
        trainNo: c.str(d.trainNumber, 'trainNumber'), trainName: c.str(d.trainName, 'trainName'), date: wordDate(d.journeyDate, 'journeyDate'),
        from: c.code(c.obj(d.from, 'from').code, 'from.code'), to: c.code(c.obj(d.to, 'to').code, 'to.code'), class: c.str(d.class, 'class'),
        chart: /not prepared/.test(chart) ? false : /prepared/.test(chart) ? true : null,
        passengers: c.arr(d.passengers, 'passengers', 12).map((x) => {
          // "raw" holds the railway's whole wording, such as RAC/S7/31/SL or WL/14/GN. The status alone would lose the place in the queue.
          return { booking: null, current: c.optStr(x.raw, 'raw') ?? c.str(x.status, 'status'), ...c.berth(c.optStr(x.coach, 'coach'), x.seat, c.optStr(x.berth, 'berth')) };
        }),
      };
    },
  },

  seats: {
    keep: 0, timeout: 15_000,
    ask: (p) => get(`/trains/${enc(p.train)}/availability`, { from: p.from, to: p.to, date: toDmy(p.date), class: p.class, quota: p.quota }),
    read(j, p) {
      const d = ok(j);
      c.same(d.trainNumber, p.train, 'trainNumber'); c.same(d.class, p.class, 'class'); c.same(d.quota, p.quota, 'quota');
      return {
        days: c.arr(d.availability, 'availability', 60).map((x) => {
          const status = c.str(x.status, 'availability.status');
          const n = /^AVAILABLE-?\s*0*(\d+)/i.exec(status) ?? /(?:WL|RAC)\s*0*(\d+)$/i.exec(status);
          return { date: c.date(x.date, 'availability.date'), status, count: n && !/^REGRET/i.test(status) ? Number(n[1]) : null };
        }),
      };
    },
  },

  fare: {
    keep: 0,
    ask: (p) => get(`/trains/${enc(p.train)}/fare`, { from: p.from, to: p.to, class: p.class, quota: p.quota }),
    read(j, p) {
      const d = ok(j);
      c.same(d.trainNumber, p.train, 'trainNumber'); c.same(d.quota, p.quota, 'quota');
      const f = c.arr(d.fares, 'fares', 20).find((x) => x.class === p.class);
      c.need(f !== undefined, 'fares');
      const b = c.obj(f.breakup, 'breakup');
      const names = { baseFare: 'Base fare', reservationCharge: 'Reservation', superfastCharge: 'Superfast', gst: 'GST', cateringCharge: 'Catering', dynamicFare: 'Dynamic fare' };
      return {
        total: c.num(f.totalFare, 'totalFare'),
        parts: Object.entries(names).map(([k, name]) => ({ name, amount: c.optNum(b[k], k) })).filter((x) => x.amount),
      };
    },
  },

  schedule: {
    keep: 86400,
    ask: (p) => get(`/trains/${enc(p.train)}`),
    read(j, p) {
      const d = c.obj(ok(j).data, 'data');
      c.same(d.trainNo, p.train, 'trainNo');
      const day = (v, f) => { const n = c.optInt(v, f); return n === null ? null : n + 1; };
      return {
        no: p.train, name: c.str(d.trainName, 'trainName'), type: c.trainType(d.trainType), days: c.week(d.runningDays, 'runningDays'),
        classes: null, validFrom: null, validTo: null, src: 'irctcdev',
        stops: c.unroll(c.arr(d.stations, 'stations', 600).map((s) => ({
          c: c.code(s.code, 'stations.code'), a: c.optTime(s.arrival, 'stations.arrival'), d: c.optTime(s.departure, 'stations.departure'),
          aDay: day(s.arrivalDayOffset, 'stations.arrivalDayOffset'), dDay: day(s.dayOffset, 'stations.dayOffset'),
          km: c.optNum(s.distanceKm, 'stations.distanceKm'),
        })), 'stations'),
      };
    },
  },

  between: {
    keep: 86400,
    ask: (p) => get('/trains/search', { from: p.from, to: p.to, date: p.date }),
    read(j) {
      return {
        trains: c.arr(ok(j).data, 'data', 1000).map((t) => {
          const dep = c.time(t.departure, 'departure');
          const days = c.int(t.toStationDayOffset, 'toStationDayOffset') - c.int(t.fromStationDayOffset, 'fromStationDayOffset');
          const classes = c.arr(t.classes, 'classes', 20).map((x) => c.str(x, 'classes'));
          return {
            no: c.str(t.trainNo, 'trainNo'), name: c.str(t.trainName, 'trainName'), type: c.trainType(t.trainType),
            from: c.code(t.fromStation, 'fromStation'), to: c.code(t.toStation, 'toStation'),
            dep, arr: c.arrival(dep, c.time(t.arrival, 'arrival'), c.optInt(t.durationMin, 'durationMin'), days, 'arrival'),
            // The docs do not say whether runningDays count from the first station or from here.
            days: null, classes: classes.length ? classes : null,
          };
        }),
      };
    },
  },

  /** Today's cancelled and part-cancelled trains, the whole country. */
  sweep: {
    ask: () => get('/trains/cancelled'),
    absence: 'restores',
    volatile: /"(syncedAt|_time)"\s*:\s*("[^"]*"|[\d.]+)/g,
    read(j, now) {
      const d = ok(j), trains = c.arr(d.trains, 'trains', 8000);
      const date = d.dateISO === undefined ? fromDmy(d.date) : c.date(d.dateISO, 'dateISO');
      c.need(date !== null, 'date');
      const total = c.int(d.total, 'total');
      // An archived list is old news under today's date. It is passed on only as unconfirmed.
      const archived = d.isArchivedFallback === undefined ? false : c.bool(d.isArchivedFallback, 'isArchivedFallback');
      const items = [];
      let bad = 0;
      for (const t of trains) {
        try {
          const part = c.bool(t.isPartial, 'isPartial');
          const day = t.startDate === undefined ? date : fromDmy(t.startDate);
          c.need(day !== null, 'startDate');
          const from = part ? c.optCode(t.cancelledFromStation, 'cancelledFromStation') : null;
          const to = part ? c.optCode(t.cancelledToStation, 'cancelledToStation') : null;
          const word = c.str(t.cancellationType, 'cancellationType');
          c.need(part === word.startsWith('PARTIALLY'), 'cancellationType');
          items.push({
            trainNo: c.str(t.trainNumber, 'trainNumber'), trainName: c.optStr(t.trainName, 'trainName'), date: day,
            kind: part ? 'partly_cancelled' : 'cancelled', from, to, skips: [], delayMin: null, newTime: null,
            original: `${word}${from && to ? ` ${from} to ${to}` : ''}, start date ${toDmy(day)}`,
          });
        } catch (e) { if (!(e instanceof c.BadData)) throw e; bad++; }
      }
      if (bad > Math.max(2, trains.length * 0.05)) throw new c.BadData('trains');
      const complete = bad === 0 && trains.length > 0 && total === trains.length && date === istDate(now) && !archived;
      return { date, items, complete, archived };
    },
  },
};
