// Open-Meteo. Documented at https://open-meteo.com/en/docs, terms and licence beside it (read 27 Dec 2026). No key.
// Free for private apps without advertising: 10,000 requests a day. The data is CC BY 4.0: "Weather data by Open-Meteo.com",
// linked, wherever it is shown. Only the position of a railway station is ever sent.
import * as c from '../check.js';
import { ist } from '../time.js';

const list = (v, n, f) => { c.need(c.arr(v, f, 200).length === n, f); return v.map((x) => c.optNum(x, f)); };

export const openmeteo = {
  id: 'open-meteo', name: 'Open-Meteo', label: 'third_party', home: 'https://open-meteo.com', keyName: null,
  quota: { minute: 60, day: 2000 },
  address: (req) => ({ url: req.url }),

  sky: {
    keep: 3600, timeout: 7000,
    ask: ({ lat, lon }) => ({ url: `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&hourly=precipitation_probability,precipitation,temperature_2m&timezone=Asia%2FKolkata&forecast_hours=78` }),
    read(j) {
      const h = c.obj(j?.hourly, 'hourly'), first = c.str(c.arr(h.time, 'hourly.time', 200)[0], 'hourly.time'), n = h.time.length;
      c.need(/^\d{4}-\d\d-\d\dT\d\d:\d\d$/.test(first) && c.int(j.utc_offset_seconds, 'utc_offset_seconds') === 19_800, 'hourly.time');
      return { from: ist(Date.parse(first + ':00+05:30')), rain: list(h.precipitation_probability, n, 'hourly.precipitation_probability'), mm: list(h.precipitation, n, 'hourly.precipitation'), temp: list(h.temperature_2m, n, 'hourly.temperature_2m') };
    },
  },
};
