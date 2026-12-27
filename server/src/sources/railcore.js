// RailCore. Documented at https://railcore.tech/docs and https://railcore.tech/llms-full.txt
// (read 27 Dec 2026). Free plan: 500 requests a month, 100 a day (IST), 60 a minute; failed
// requests are not counted. PNR and seat availability need a paid plan, so they are not used.
// Its terms: live data may be kept 24 hours at most, timetables and fares 30 days.
import * as c from '../check.js';

const BASE = 'https://ir.railcore.tech/v1';
const enc = encodeURIComponent;
const get = (path, query = {}) => {
  const q = new URLSearchParams(Object.entries(query).filter(([, v]) => v !== null && v !== undefined));
  return { url: BASE + path + (q.size ? `?${q}` : '') };
};
const data = (j) => { c.need(j?.success === true, 'success'); return c.obj(j.data, 'data'); };

const RUN = {
  NOT_STARTED: 'not_started', RUNNING: 'running', AT_STATION: 'running', DIVERTED: 'running', ON_ROUTE: 'running',
  DEPARTED: 'running', SEVERELY_DELAYED: 'running', COMPLETED: 'arrived', ARRIVED: 'arrived', CANCELLED: 'cancelled',
};

export const railcore = {
  id: 'railcore', name: 'RailCore', label: 'third_party', home: 'https://railcore.tech', keyName: 'RAILCORE_KEY',
  quota: { minute: 60, day: 100, month: 500 },
  freeFailures: true,
  address: (req, key) => ({ ...req, headers: { 'x-railcore-key': key } }),
  codeOf: (j) => j?.error?.code ?? null,
  notFound: ['NOT_FOUND', 'TRAIN_NOT_FOUND', 'STATION_NOT_FOUND', 'COACH_POSITION_NOT_FOUND', 'NO_TRAINS_FOUND', 'TRAIN_NOT_RUNNING', 'CLASS_NOT_AVAILABLE', 'QUOTA_NOT_AVAILABLE'],
  final: ['TRAIN_NOT_RUNNING'],
  notInPlan: ['PLAN_ENDPOINT_DISABLED', 'SCOPE_MISSING'],
  keyDead: ['PLAN_INACTIVE', 'IP_NOT_ALLOWED'],
  spent: (h) => (h.get('x-railcore-ratelimit-day-remaining') === '0' ? 'day' : 'minute'),
  left(h) {
    const n = (k) => { const v = h.get(k); return v !== null && /^\d+$/.test(v) ? Number(v) : undefined; };
    return { day: n('x-railcore-ratelimit-day-remaining'), month: n('x-railcore-credits-remaining') };
  },

  live: {
    keep: 150,
    ask: (p) => get(`/trains/${enc(p.train)}/live`, { date: p.date }),
    read(j, p) {
      const d = data(j);
      c.same(d.train_number, p.train, 'train_number');
      const all = c.arr(d.stations, 'stations', 900);
      const here = c.optCode(d.current_station_code, 'current_station_code');
      const at = here && all.find((s) => s.station_code === here);
      return {
        trainNo: p.train, trainName: c.str(d.train_name, 'train_name'), startDate: c.date(d.journey_date, 'journey_date'),
        state: RUN[c.str(d.status, 'status')] ?? 'unknown',
        delayMin: c.optInt(d.delay_minutes, 'delay_minutes'),
        lastStation: here,
        lastStationTime: at ? c.optInstant(at.actual_departure ?? at.actual_arrival ?? at.last_reported_at, 'stations.actual') : null,
        nextStation: c.optCode(d.next_station_code, 'next_station_code'),
        lat: c.optNum(d.latitude, 'latitude'), lon: c.optNum(d.longitude, 'longitude'),
        reportedAt: c.optInstant(d.last_reported_at, 'last_reported_at'),
        stops: all.filter((s) => c.bool(s.is_stopping, 'stations.is_stopping')).map((s) => ({
          code: c.code(s.station_code, 'stations.station_code'),
          schArr: c.optInstant(s.scheduled_arrival, 'stations.scheduled_arrival'),
          schDep: c.optInstant(s.scheduled_departure, 'stations.scheduled_departure'),
          expArr: c.optInstant(s.eta, 'stations.eta'), expDep: c.optInstant(s.etd, 'stations.etd'),
          delayMin: c.optInt(s.delay_departure_minutes, 'stations.delay_departure_minutes') ?? c.optInt(s.delay_arrival_minutes, 'stations.delay_arrival_minutes'),
          platform: c.platform(s.platform_number), platformConfirmed: false,
          done: c.bool(s.has_departed, 'stations.has_departed') || (s.stop_type === 'DESTINATION' && c.bool(s.has_arrived, 'stations.has_arrived')),
        })),
      };
    },
  },

  board: {
    keep: 150,
    ask: (p) => get(`/stations/${enc(p.station)}/live`, { window_hours: '4' }),
    read(j, p) {
      const d = data(j);
      c.same(d.station_code, p.station, 'station_code');
      return {
        station: p.station,
        rows: c.arr(d.trains, 'trains', 1000).map((t) => ({
          trainNo: c.str(t.train_number, 'trains.train_number'), trainName: c.str(t.train_name, 'trains.train_name'),
          from: c.optCode(t.source_station_code, 'trains.source_station_code'), to: c.optCode(t.destination_station_code, 'trains.destination_station_code'),
          schArr: c.optInstant(t.scheduled_arrival, 'trains.scheduled_arrival'), schDep: c.optInstant(t.scheduled_departure, 'trains.scheduled_departure'),
          expArr: c.optInstant(t.estimated_arrival, 'trains.estimated_arrival'), expDep: c.optInstant(t.estimated_departure, 'trains.estimated_departure'),
          delayMin: c.optInt(t.departure_delay_minutes, 'trains.departure_delay_minutes') ?? c.optInt(t.arrival_delay_minutes, 'trains.arrival_delay_minutes'),
          // "announced": the station's live board names it. "expected": the running report does. "usual": only the timetable does.
          ...c.track(t.status === 'CANCELLED' ? null : t.platform_number, t.platform_basis === 'announced', t.platform_basis === 'usual'),
          state: RUN[c.str(t.status, 'trains.status')] ?? 'unknown',
        })),
      };
    },
  },

  coach: {
    keep: 6 * 3600,
    ask: (p) => get(`/trains/${enc(p.train)}/coach-position`),
    read(j, p) {
      const d = data(j);
      c.same(d.train_number, p.train, 'train_number');
      const list = c.arr(d.coach_position, 'coach_position', 60);
      return {
        trainNo: p.train,
        coaches: c.rake([...list].sort((a, b) => c.int(a.position_from_engine, 'position_from_engine') - c.int(b.position_from_engine, 'position_from_engine'))
          .map((x) => x.coach_name), 'coach_position'),
        confirmed: false,
        // Where the engine changes ends. The list is the order from the train's first station to there.
        turns: c.arr(d.reversal_stations ?? [], 'reversal_stations', 20).map((s) => c.code(s.station_code, 'reversal_stations.station_code')),
      };
    },
  },

  fare: {
    keep: 24 * 3600,
    can: (p) => ['GN', 'TQ'].includes(p.quota) && ['1A', '2A', '3A', '3E', 'CC', 'EC', 'SL', '2S', 'GS', 'FC'].includes(p.class),
    ask: (p) => get('/fares/estimate', { train_number: p.train, from: p.from, to: p.to, class: p.class, quota: p.quota }),
    read(j, p) {
      const d = data(j);
      c.same(d.train_number, p.train, 'train_number'); c.same(d.quota, p.quota, 'quota');
      const f = c.arr(d.fares, 'fares', 20).find((x) => x.class_code === p.class);
      c.need(f !== undefined && f.currency === 'INR', 'fares');
      return { total: c.num(f.fare, 'fares.fare'), parts: [] };
    },
  },

  schedule: {
    keep: 7 * 86400,
    ask: (p) => get(`/trains/${enc(p.train)}/schedule`),
    read(j, p) {
      const d = data(j);
      c.same(d.train_number, p.train, 'train_number');
      const stops = c.arr(d.stops, 'stops', 600).filter((s) => c.bool(s.is_stop, 'stops.is_stop'));
      const classes = c.arr(d.classes, 'classes', 20).map((x) => c.str(x, 'classes'));
      return {
        no: p.train, name: c.str(d.train_name, 'train_name'), type: c.trainType(d.train_type), days: c.week(d.running_days, 'running_days'),
        classes: classes.length ? classes : null,
        validFrom: d.valid_from === undefined ? null : c.date(d.valid_from, 'valid_from'),
        validTo: d.valid_to === undefined ? null : c.date(d.valid_to, 'valid_to'), src: 'railcore',
        stops: c.unroll(stops.map((s) => ({
          c: c.code(s.station_code, 'stops.station_code'),
          a: c.optTime(s.arrival_time, 'stops.arrival_time'), d: c.optTime(s.departure_time, 'stops.departure_time'),
          day: c.int(s.day, 'stops.day'), km: c.optNum(s.distance_km, 'stops.distance_km'), p: c.platform(s.platform_number),
        })), 'stops'),
      };
    },
  },

  between: {
    keep: 7 * 86400,
    none: { code: 'NO_TRAINS_FOUND', data: { trains: [] } },
    ask: (p) => get('/routes/trains', { from: p.from, to: p.to, date: p.date, match: 'station', trains: 'all' }),
    read(j, p) {
      const d = data(j);
      c.same(d.from_station_code, p.from, 'from_station_code'); c.same(d.to_station_code, p.to, 'to_station_code');
      c.same(d.journey_date, p.date, 'journey_date');
      return {
        trains: c.arr(d.trains, 'trains', 1000).map((t) => {
          const dep = c.time(t.departure_time, 'trains.departure_time');
          const classes = c.arr(t.classes, 'trains.classes', 20).map((x) => c.str(x, 'trains.classes'));
          return {
            no: c.str(t.train_number, 'trains.train_number'), name: c.optStr(t.extended_train_name, 'trains.extended_train_name') ?? c.str(t.train_name, 'trains.train_name'),
            type: c.trainType(t.train_type), from: c.code(t.from_station_code, 'trains.from_station_code'), to: c.code(t.to_station_code, 'trains.to_station_code'),
            dep, arr: c.arrival(dep, c.time(t.arrival_time, 'trains.arrival_time'), c.int(t.duration_minutes, 'trains.duration_minutes'), 0, 'trains.arrival_time'),
            days: c.week(t.running_days, 'trains.running_days'), classes: classes.length ? classes : null,
          };
        }),
      };
    },
  },
};
