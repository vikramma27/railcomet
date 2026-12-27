// TomTom Routing. Documented at https://docs.tomtom.com/routing-api/documentation/tomtom-maps/calculate-route
// (read 27 Dec 2026). Free plan without a card: 20,000 ways a month, a few in one second. The owner's other app uses the
// same allowance, so only half of it is taken here. Its terms: answers may not be kept, not even to spare a request,
// and may not guide anybody turn by turn. Railcomet only shows how long a way takes, with "© TomTom" beside it.
import * as c from '../check.js';
import { ist, HOUR } from '../time.js';

const BASE = 'https://api.tomtom.com/routing/1/calculateRoute/';

export const tomtom = {
  id: 'tomtom', name: 'TomTom', label: 'third_party', home: 'https://www.tomtom.com', keyName: 'TOMTOM_KEY',
  quota: { minute: 60, day: 700, month: 10_000 },
  address: (req, key) => ({ url: `${req.url}&key=${encodeURIComponent(key)}` }),
  /** It says "forbidden" both to a wrong key and when the month's requests are used up. A key that worked today is not wrong. */
  refusal: (status, worked, now) => (status === 403 ? (worked ? ['quota', "TomTom's free requests are used up for now", { until: now + HOUR }] : ['key', 'TomTom: your key needs attention'])
    : status === 429 ? ['quota', 'TomTom is busy just now', { until: now + 5000 }] : null),

  way: {
    timeout: 7000,
    /** A hundred metres are close enough to know when to leave, and tell less about where somebody lives. */
    ask: ({ from, to, till }) => ({ url: `${BASE}${from.map((n) => n.toFixed(3)).join(',')}:${to.map((n) => n.toFixed(4)).join(',')}/json?traffic=true&routeType=fastest&travelMode=car&computeTravelTimeFor=all&routeRepresentation=summaryOnly${till ? `&arriveAt=${encodeURIComponent(ist(till))}` : ''}` }),
    read(j) {
      const s = c.obj(c.obj(c.arr(j?.routes, 'routes', 5)[0], 'routes')?.summary, 'summary');
      const seconds = c.int(s.travelTimeInSeconds, 'travelTimeInSeconds'), metres = c.int(s.lengthInMeters, 'lengthInMeters');
      c.need(seconds >= 0 && seconds < 86_400 && metres >= 0, 'travelTimeInSeconds');
      return { seconds, usual: c.optInt(s.historicTrafficTravelTimeInSeconds, 'historicTrafficTravelTimeInSeconds'), metres };
    },
  },
};
