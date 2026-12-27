// RailRadar. Documented at https://railradar.in/docs and https://api.railradar.in/openapi.json
// (read 27 Dec 2026). 500 requests a month, 30 a minute; failed requests count.
import * as c from '../check.js';
import { SourceError } from '../call.js';
import { addDays, at, clock, istDate, MONTHS, toIst } from '../time.js';

const BASE = 'https://api.railradar.in/v1';
const enc = encodeURIComponent;
const get = (path, query = {}) => {
  const q = new URLSearchParams(Object.entries(query).filter(([, v]) => v !== null && v !== undefined));
  return { url: BASE + path + (q.size ? `?${q}` : '') };
};
const data = (j) => { c.need(j?.success === true, 'success'); return c.obj(j.data, 'data'); };
const place = (v, f) => (v === undefined || v === null ? null : c.code(c.obj(v, f).code, f + '.code'));

const RUN = { running: 'running', 'not-started': 'not_started', completed: 'arrived', cancelled: 'cancelled' };

export const railradar = {
  id: 'railradar', name: 'RailRadar', label: 'third_party', home: 'https://railradar.in', keyName: 'RAILRADAR_KEY',
  quota: { minute: 30, month: 500, auto: 8 },
  address: (req, key) => ({ ...req, headers: { authorization: `Bearer ${key}` } }),
  codeOf: (j) => j?.error?.code ?? null,
  notFound: ['NOT_FOUND', 'TRAIN_NOT_FOUND', 'STATION_NOT_FOUND', 'TRAIN_NOT_RUNNING', 'COACH_DATA_UNAVAILABLE', 'LIVE_DATA_UNAVAILABLE', 'HISTORICAL_NOT_INCLUDED'],
  final: ['TRAIN_NOT_RUNNING'],
  spent: (h) => (h.get('x-ratelimit-remaining-month') === '0' ? 'month' : 'minute'),
  left: (h) => {
    const n = h.get('x-ratelimit-remaining-month');
    return n !== null && /^\d+$/.test(n) ? { month: Number(n) } : {};
  },

  live: {
    keep: 150,
    ask: (p) => get(`/trains/${enc(p.train)}/live`, { date: p.date, haltsOnly: 'true', includeCoordinates: 'false' }),
    read(j, p) {
      const d = data(j);
      c.same(d.trainNumber, p.train, 'trainNumber');
      const real = c.bool(d.isLive, 'isLive') && d.trackingMode !== 'simulated';
      let state = RUN[c.str(d.status, 'status')] ?? 'unknown';
      // Without a live report, "running" is only the timetable talking.
      if (!real && (state === 'running' || state === 'arrived')) state = 'unknown';
      const loc = real ? c.optObj(d.currentLocation, 'currentLocation') : null;
      const route = c.arr(d.route, 'route', 600);
      const stops = route.filter((s) => c.bool(s.isHalt, 'route.isHalt')).map((s, i, all) => {
        const status = c.str(s.status, 'route.status');
        const arr = c.optInt(s.delayArrival, 'route.delayArrival'), dep = c.optInt(s.delayDeparture, 'route.delayDeparture');
        return {
          code: c.code(s.stationCode, 'route.stationCode'),
          schArr: c.optInstant(s.scheduledArrival, 'route.scheduledArrival'),
          schDep: c.optInstant(s.scheduledDeparture, 'route.scheduledDeparture'),
          expArr: real ? c.optInstant(s.actualArrival, 'route.actualArrival') : null,
          expDep: real ? c.optInstant(s.actualDeparture, 'route.actualDeparture') : null,
          delayMin: real ? dep ?? arr : null,
          platform: c.platform(s.platform), platformConfirmed: false,
          done: real && (status === 'departed' || (i === all.length - 1 && status === 'at-station')),
        };
      });
      const here = loc && route.find((s) => s.stationCode === loc.stationCode);
      const where = loc?.coordinates ? c.obj(loc.coordinates, 'coordinates') : {};
      return {
        trainNo: p.train, trainName: c.str(d.trainName, 'trainName'), startDate: c.date(d.startDate, 'startDate'), state,
        delayMin: real ? c.optInt(d.delayMinutes, 'delayMinutes') : null,
        lastStation: loc ? c.code(loc.stationCode, 'currentLocation.stationCode') : null,
        lastStationTime: here ? toIst(here.actualDeparture) ?? toIst(here.actualArrival) : null,
        nextStation: real && d.nextHalt ? c.code(d.nextHalt.stationCode, 'nextHalt.stationCode') : null,
        lat: c.optNum(where.lat, 'lat'), lon: c.optNum(where.lng, 'lng'),
        reportedAt: real ? c.optInstant(d.lastUpdatedAt, 'lastUpdatedAt') : null,
        stops,
      };
    },
  },

  board: {
    keep: 150,
    ask: (p) => get(`/stations/${enc(p.station)}/live`, { hours: '4' }),
    read(j, p) {
      const d = data(j);
      c.same(c.obj(d.station, 'station').code, p.station, 'station.code');
      return {
        station: p.station,
        rows: c.arr(d.trains, 'trains', 1000).map((t) => {
          const tr = c.obj(t.train, 'train'), st = c.obj(t.stop, 'stop'), lv = c.obj(t.live, 'live');
          const start = c.date(lv.startDate, 'live.startDate'), day = c.int(st.day, 'stop.day');
          const a = c.optTime(st.arrival, 'stop.arrival'), dep = c.optTime(st.departure, 'stop.departure');
          const type = c.str(lv.type, 'live.type');
          const when = (m, plus = 0) => (m === null ? null : at(addDays(start, day - 1 + plus), m));
          return {
            trainNo: c.str(tr.number, 'train.number'), trainName: c.str(tr.name, 'train.name'),
            from: c.code(tr.source, 'train.source'), to: c.code(tr.destination, 'train.destination'),
            schArr: when(a), schDep: when(dep, a !== null && dep !== null && dep < a ? 1 : 0),
            expArr: c.optInstant(lv.expectedArrivalTime, 'live.expectedArrivalTime'),
            expDep: c.optInstant(lv.departedAt ?? lv.expectedDepartureTime, 'live.expectedDepartureTime'),
            delayMin: c.optInt(lv.delayMinutes, 'live.delayMinutes'),
            // Its documentation calls this the scheduled platform: the usual one, not today's.
            ...c.track(type === 'cancelled' ? null : st.platform, false, true),
            state: { 'at-station': 'running', upcoming: 'running', departed: 'running', 'not-started': 'not_started', cancelled: 'cancelled' }[type] ?? 'unknown',
          };
        }),
      };
    },
  },

  coach: {
    keep: 6 * 3600,
    // The page about the train has the order at every halt in a few kilobytes. The one about its coaches says the same in up to 1.3 megabytes.
    ask: (p) => get(`/trains/${enc(p.train)}`, { haltsOnly: 'true' }),
    read(j, p) {
      const d = data(j);
      c.same(c.obj(d.train, 'train').number, p.train, 'train.number');
      const halts = c.arr(d.route, 'route', 600).filter((s) => c.bool(s.isHalt, 'route.isHalt'))
        .sort((a, b) => c.int(a.sequence, 'route.sequence') - c.int(b.sequence, 'route.sequence'));
      const first = halts.findIndex((s) => s.isReversal === true || s.isReversed === true);
      const said = halts.slice(0, first < 0 ? undefined : first).map((s) => c.optStr(s.coachPosition, 'route.coachPosition')).find(Boolean);
      if (!said) throw new SourceError('not_found', 'RailRadar has nothing for this');
      return {
        trainNo: p.train, coaches: c.rake(said.split('-'), 'route.coachPosition'), confirmed: false,
        turns: halts.filter((s) => s.isReversal === true).map((s) => c.code(c.obj(s.station, 'route.station').code, 'route.station.code')),
      };
    },
  },

  pnr: {
    ask: (p) => get(`/pnr/${p.pnr}`),
    read(j, p) {
      const d = data(j);
      c.same(d.pnrNumber, p.pnr, 'pnrNumber');
      const t = c.obj(d.train, 'train'), jn = c.obj(d.journey, 'journey');
      return {
        trainNo: c.str(t.number, 'train.number'), trainName: c.str(t.name, 'train.name'), date: c.date(jn.date, 'journey.date'),
        from: place(t.boardingPoint, 'boardingPoint') ?? place(c.obj(t.source, 'source'), 'source'),
        to: place(t.reservationUpto, 'reservationUpto') ?? place(c.obj(t.destination, 'destination'), 'destination'),
        class: c.str(jn.class, 'journey.class'), chart: c.bool(c.obj(d.charting, 'charting').isPrepared, 'charting.isPrepared'),
        passengers: c.arr(d.passengers, 'passengers', 12).map((x) => {
          return {
            booking: c.str(x.bookingStatus, 'bookingStatus'), current: c.str(x.currentStatus, 'currentStatus'),
            ...c.berth(c.optStr(x.coach, 'coach'), x.berthNumber, c.optStr(x.berthCode, 'berthCode')),
          };
        }),
      };
    },
  },

  seats: {
    keep: 300,
    ask: (p) => get(`/trains/${enc(p.train)}/seats`, { source: p.from, destination: p.to, journeyDate: p.date, classCode: p.class, quotaCode: p.quota }),
    read(j, p) {
      const d = data(j);
      c.same(d.trainNumber, p.train, 'trainNumber'); c.same(d.classCode, p.class, 'classCode'); c.same(d.quotaCode, p.quota, 'quotaCode');
      return {
        days: c.arr(d.calendar, 'calendar', 60).map((x) => ({
          date: c.date(x.date, 'calendar.date'), status: c.str(x.status, 'calendar.status'),
          count: c.optInt(x.availableSeats, 'availableSeats') ?? c.optInt(x.waitlistNumber, 'waitlistNumber'),
        })),
      };
    },
  },

  fare: {
    keep: 24 * 3600,
    // RailRadar insists on a journey date. Without one from the phone we do not make one up.
    can: (p) => p.date !== null,
    ask: (p) => get(`/trains/${enc(p.train)}/fare`, { source: p.from, destination: p.to, journeyDate: p.date, classCode: p.class, quotaCode: p.quota }),
    read(j, p) {
      const d = data(j);
      c.same(d.trainNumber, p.train, 'trainNumber');
      const b = c.obj(d.breakdown, 'breakdown');
      const money = (v, f) => {
        if (v === undefined || v === null) return null;
        const n = typeof v === 'string' && /^-?\d+(\.\d+)?$/.test(v) ? Number(v) : v;
        return c.num(n, f);
      };
      const names = {
        baseFare: 'Base fare', reservationCharge: 'Reservation', superfastCharge: 'Superfast', otherCharge: 'Other charges',
        tatkalFare: 'Tatkal', goodsServiceTax: 'GST', cateringCharge: 'Catering', dynamicFare: 'Dynamic fare', fuelAmount: 'Fuel',
      };
      const total = money(b.totalFare, 'totalFare');
      c.need(total !== null && total > 0, 'totalFare');
      return { total, parts: Object.entries(names).map(([k, name]) => ({ name, amount: money(b[k], k) })).filter((x) => x.amount) };
    },
  },

  schedule: {
    keep: 7 * 86400,
    ask: (p) => get(`/trains/${enc(p.train)}`, { haltsOnly: 'true' }),
    read(j, p) {
      const d = data(j), t = c.obj(d.train, 'train');
      c.same(t.number, p.train, 'train.number');
      const halts = c.arr(d.route, 'route', 600).filter((s) => c.bool(s.isHalt, 'route.isHalt'))
        .sort((a, b) => c.int(a.sequence, 'route.sequence') - c.int(b.sequence, 'route.sequence'));
      return {
        no: p.train, name: c.str(t.name, 'train.name'), type: c.trainType(t.type), days: c.week(t.runDays, 'train.runDays'),
        classes: t.classes === undefined ? null : c.arr(t.classes, 'train.classes', 20).map((x) => c.str(x, 'train.classes')),
        validFrom: null, validTo: null, src: 'railradar',
        stops: c.unroll(halts.map((s) => ({
          c: c.code(c.obj(s.station, 'route.station').code, 'route.station.code'),
          a: c.optTime(s.arrival, 'route.arrival'), d: c.optTime(s.departure, 'route.departure'),
          aDay: c.optInt(s.arrivalDay, 'route.arrivalDay'), dDay: c.optInt(s.departureDay, 'route.departureDay'),
          km: c.optNum(s.distance, 'route.distance'), p: c.platform(s.platform),
        })), 'route'),
      };
    },
  },

  between: {
    keep: 7 * 86400,
    ask: (p) => get(`/trains/between/${enc(p.from)}/${enc(p.to)}`, { date: p.date }),
    read(j, p) {
      const d = data(j);
      c.same(c.obj(d.from, 'from').code, p.from, 'from.code'); c.same(c.obj(d.to, 'to').code, p.to, 'to.code');
      const trains = c.arr(d.trains, 'trains', 1000).map((x) => {
        const t = c.obj(x.train, 'train'), f = c.obj(x.from, 'trains.from'), g = c.obj(x.to, 'trains.to');
        const dep = c.optTime(f.departure, 'from.departure'), ar = c.optTime(g.arrival, 'to.arrival');
        const day = c.int(f.day, 'from.day');
        return {
          no: c.str(t.number, 'train.number'), name: c.str(t.name, 'train.name'), type: c.trainType(t.type),
          from: c.optCode(f.code, 'from.code') ?? p.from, to: c.optCode(g.code, 'to.code') ?? p.to,
          dep, arr: dep === null || ar === null ? null : c.arrival(dep, ar, c.optNum(x.duration, 'duration'), c.int(g.day, 'to.day') - day, 'to.arrival'),
          // runDays are the days it leaves its first station; `day` says how many days later it is here.
          days: c.week(t.runDays, 'train.runDays', day - 1), classes: null,
        };
      });
      c.same(d.count, trains.length, 'count');
      return { trains };
    },
  },

  /** System-wide list of cancelled, part-cancelled, diverted and rescheduled trains. */
  sweep: {
    ask: () => get('/trains/exceptions'),
    // Only trains with an exception that is still active are listed, so a train that has finished
    // its run simply leaves. Being absent therefore proves nothing and never means "restored".
    absence: 'ignored',
    volatile: null, // every train carries its own "last updated", so no two lists are alike
    read(j, now) {
      const d = data(j), s = c.obj(d.summary, 'summary');
      const trains = c.arr(d.trains, 'trains', 8000);
      const items = [];
      let bad = 0;
      for (const t of trains) {
        try { items.push(...exceptions(t)); } catch (e) { if (!(e instanceof c.BadData)) throw e; bad++; }
      }
      if (bad > Math.max(2, trains.length * 0.05)) throw new c.BadData('trains.exceptions');
      return { date: istDate(now), items, complete: bad === 0 && trains.length > 0 && s.total === trains.length, archived: false };
    },
  },
};

function exceptions(t) {
  const trainNo = c.str(t.trainNumber, 'trainNumber'), trainName = c.optStr(t.trainName, 'trainName');
  const day = c.date(t.startDate, 'startDate');
  const flat = c.arr(t.exceptions, 'exceptions', 20)
    .flatMap((x) => (x.type === 'MULTIPLE' ? c.arr(x.multipleExceptions, 'multipleExceptions', 20) : [x]));
  return flat.map((x) => {
    const base = { trainNo, trainName, date: day, from: null, to: null, skips: [], delayMin: null, newTime: null, original: c.str(x.message, 'exceptions.message').slice(0, 500) };
    switch (c.str(x.type, 'exceptions.type')) {
      case 'CANCELLED': return { ...base, kind: 'cancelled' };
      case 'PARTIALLY_CANCELLED': {
        const p = c.obj(x.partiallyCancelled, 'partiallyCancelled');
        return { ...base, kind: 'partly_cancelled', from: place(p.cancelledFrom, 'cancelledFrom'), to: place(p.cancelledTo, 'cancelledTo') };
      }
      case 'DIVERTED': {
        const v = c.obj(x.diverted, 'diverted');
        return {
          ...base, kind: 'diverted', from: place(v.diversionFrom, 'diversionFrom'), to: place(v.diversionTo, 'diversionTo'),
          skips: v.cancelledStationCodes === undefined ? [] : c.arr(v.cancelledStationCodes, 'cancelledStationCodes', 300).map((k) => c.code(k, 'cancelledStationCodes')),
        };
      }
      case 'RESCHEDULED': {
        const r = c.obj(x.rescheduled, 'rescheduled');
        return { ...base, kind: 'rescheduled', delayMin: c.optInt(r.delayMinutes, 'delayMinutes'), newTime: newTime(r, day) };
      }
      default: return null; // UNKNOWN: nothing we could honestly say
    }
  }).filter(Boolean);
}

/** "18:55" and "02-Nov", with no year: the year that puts it nearest the start date. */
function newTime(r, day) {
  const m = clock(r.newDepartureTime);
  const parts = /^(\d\d)-([A-Z][a-z]{2})$/.exec(r.newDepartureDate ?? '');
  const month = parts ? MONTHS.indexOf(parts[2]) + 1 : 0;
  if (m === null || !month) return null;
  const year = Number(day.slice(0, 4));
  const near = [year - 1, year, year + 1].map((y) => `${y}-${String(month).padStart(2, '0')}-${parts[1]}`)
    .filter((d) => !Number.isNaN(Date.parse(d)) && Math.abs(Date.parse(d) - Date.parse(day)) < 40 * 86_400_000);
  return near.length === 1 ? at(near[0], m) : null;
}
