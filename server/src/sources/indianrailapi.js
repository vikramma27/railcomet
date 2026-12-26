// IndianRailAPI. Endpoint list at https://indianrailapi.com/api-collection (read 27 Dec 2026).
// 50 requests a day. The free plan covers "Station & Train Master APIs" only, and the public
// pages show no answer for any endpoint, so its answers are not read for facts: guessing
// field names could put a wrong time on someone's phone. One small question a day finds out
// whether the key still works, and says so if it does not.
import * as c from '../check.js';

export const indianrailapi = {
  id: 'indianrailapi', name: 'IndianRailAPI', label: 'third_party', home: 'https://indianrailapi.com', keyName: 'INDIANRAILAPI_KEY',
  quota: { minute: 5, day: 50, auto: 2 },
  // The key is part of the address, which is why no address is ever logged.
  address: (req, key) => ({ url: `https://api.indianrailapi.com/api/v2/${req.name}/apikey/${encodeURIComponent(key)}/${req.rest}` }),
  codeOf: () => null,
  note: 'The key works. This service does not publish what its answers look like, so nothing is read from it.',

  probe: {
    ask: () => ({ name: 'StationCodeToName', rest: 'StationCode/MAS' }),
    read(j) {
      c.obj(j, 'answer');
      // Assumed: a refused key is named in one of these fields. Any other object counts as an answer.
      const words = ['ResponseCode', 'Status', 'Message', 'status', 'message', 'error'].map((k) => j[k]).filter((v) => ['string', 'number'].includes(typeof v)).join(' ');
      return { refused: /expire|invalid|inactive|unauthori[sz]ed|not valid|\b40[13]\b/i.test(words) };
    },
  },
};
