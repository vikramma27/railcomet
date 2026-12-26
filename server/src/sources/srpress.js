// Southern Railway press releases: official, and gated. Until SR_PERMISSION is exactly
// "granted" this file makes no request of any kind; src/cron.js checks, and so does ask().
// ASSUMED: the page has never been fetched. The reader below was written against
// test/fixtures/sr-press.html, which we made up, and must be checked once permission is given.
import { need } from '../check.js';
import { addDays, fromDmy, istDate } from '../time.js';

const PAGE = 'https://sr.indianrailways.gov.in/documents/press-release';
const ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', '#39': "'", nbsp: ' ' };
const plain = (html) => html.replace(/<[^>]*>/g, ' ')
  .replace(/&(amp|lt|gt|quot|#39|nbsp);/g, (_, k) => ENTITIES[k]).replace(/\s+/g, ' ').trim();

export const granted = (env) => env.SR_PERMISSION === 'granted';

export const srpress = {
  id: 'sr-press', name: 'Southern Railway', label: 'official', home: PAGE, keyName: null,
  quota: { minute: 1, day: 288, auto: 288 },
  address: (req) => ({ ...req, headers: { ...req.headers, accept: 'text/html' } }),

  page: {
    ask(env, seen) {
      if (!granted(env)) throw new Error('no permission');
      const headers = {};
      if (seen?.etag) headers['if-none-match'] = seen.etag;
      if (seen?.modified) headers['if-modified-since'] = seen.modified;
      return { url: PAGE, headers };
    },
    /** Newest entries: [{url, title, date}] with the date if the row shows one. */
    read(html, now) {
      const out = [], seen = new Set();
      for (const [row] of html.matchAll(/<(tr|li)\b[\s\S]*?<\/\1>/gi)) {
        const a = /<a\b[^>]*\bhref\s*=\s*"([^"]+)"[^>]*>([\s\S]*?)<\/a>/i.exec(row);
        if (!a || !/press|release|documents|\.pdf/i.test(a[1])) continue;
        let url;
        try { url = new URL(a[1].replace(/&amp;/g, '&'), PAGE); } catch { continue; }
        const title = plain(a[2]).slice(0, 1500);
        if (url.protocol !== 'https:' || !url.hostname.endsWith('.indianrailways.gov.in') || title.length < 8 || seen.has(url.href)) continue;
        seen.add(url.href);
        const day = fromDmy((/\b(\d\d)[-./](\d\d)[-./](\d{4})\b/.exec(plain(row)) ?? []).slice(1).join('-'));
        out.push({ url: url.href, title, date: day && day <= addDays(istDate(now), 1) ? day : null });
        if (out.length === 60) break;
      }
      need(out.length > 0, 'press-release rows');
      return out;
    },
  },
};

