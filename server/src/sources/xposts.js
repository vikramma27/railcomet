// What Southern Railway and its six divisions post on X, read without an account or a key.
// First choice: FxTwitter's public interface, whose makers allow such use. It gives whole posts.
// Backup: the page X itself serves for showing an account on other websites. It is quick, but it
// is weeks old for some accounts and cuts long posts short without saying so.
//
// Accounts are known by X's number, which stays the same when a name changes and cannot be taken
// over by somebody else. Only words written by these numbers ever become a notice.
import { BadData, arr, need, num, obj, str } from '../check.js';

/** `embed`: X's own page was seen to be up to date for this account. `id`: what alerts call the source. */
export const ACCOUNTS = [
  { x: '3300204362', id: 'gmsr-x', handle: 'GMSRailway', name: 'GM Southern Railway on X', embed: true },
  { x: '3280461572', id: 'mas-x', handle: 'DrmChennai', name: 'DRM Chennai on X', embed: true },
  { x: '3384044691', id: 'mdu-x', handle: 'drmmadurai', name: 'DRM Madurai on X', embed: false },
  { x: '3287199386', id: 'tpj-x', handle: 'DRMTPJ', name: 'DRM Tiruchirappalli on X', embed: false },
  { x: '2294080368', id: 'sa-x', handle: 'SalemDRM', name: 'DRM Salem on X', embed: true },
  { x: '3145899408', id: 'tvc-x', handle: 'drm_tvc', name: 'DRM Thiruvananthapuram on X', embed: true },
  { x: '3259787654', id: 'pgt-x', handle: 'DRMPalghat', name: 'DRM Palakkad on X', embed: true },
];
export const byNumber = new Map(ACCOUNTS.map((a) => [a.x, a]));

const FX = 'https://api.fxtwitter.com/2/';
const open = (req) => ({ ...req, headers: { 'user-agent': 'feed-reader/1.0', ...req.headers } });
const number = (v, f) => { need(typeof v === 'string' && /^\d{5,25}$/.test(v), f); return v; };
const handleOf = (v, f) => { need(typeof v === 'string' && /^\w{1,20}$/.test(v), f); return v; };
/** Pictures and videos leave a short link at the end of the text. It says nothing. */
const words = (s) => s.replace(/(?:\s*https:\/\/t\.co\/\w+)+\s*$/, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').trim();

/** One post as FxTwitter tells it, or null for one that is not ours to use. */
function whole(p) {
  const a = obj(p.author, 'author');
  if (!byNumber.has(a.id)) return null;
  const handle = handleOf(a.screen_name, 'author.screen_name'), to = p.replying_to?.screen_name;
  if (to && to.toLowerCase() !== handle.toLowerCase()) return null; // an answer to a passenger
  return { id: number(p.id, 'id'), author: a.id, handle, at: num(p.created_timestamp, 'created_timestamp') * 1000, text: words(p.text ?? ''), cut: false };
}

export const xposts = {
  id: 'x-posts', name: 'Railway posts on X (FxTwitter)', label: 'official', home: 'https://docs.fxembed.com/api/introduction', keyName: null,
  // They allow 1,000 a minute. This asks for three every five minutes.
  quota: { minute: 12, day: 2500, auto: 2500 }, unmetered: true, alwaysThere: true, longestRest: 15,
  address: open,
  posts: {
    /** `with_replies` because the plain list has failed for everyone since 10 December 2026. */
    ask: (account, since, cursor) => ({
      url: `${FX}profile/id:${account.x}/statuses?count=20&with_replies=1` + (cursor ? `&cursor=${encodeURIComponent(cursor)}` : since ? `&since=${Math.floor(since / 1000)}` : ''),
    }),
    read(json) {
      const list = arr(json.results, 'results', 200);
      need(json.code === 200 && list.length > 0, 'results'); // these accounts always have posts
      const times = list.map((p) => p?.created_timestamp * 1000).filter(Number.isFinite);
      return {
        posts: list.filter((p) => p?.type === 'status').map(whole).filter(Boolean),
        top: Math.max(0, ...times), oldest: times.length ? Math.min(...times) : null,
        next: typeof json.cursor?.bottom === 'string' ? json.cursor.bottom : null,
      };
    },
  },
};
/** One post in full. It rests on its own after errors, because it mostly works while the lists do not. */
export const xone = {
  ...xposts, id: 'x-one', posts: undefined,
  one: {
    ask: (id) => ({ url: `${FX}status/${id}` }),
    read(json, id) {
      const p = obj(json.status, 'status');
      need(p.id === id, 'status.id');
      return whole(p);
    },
  },
};

const FULL = 262; // X cuts at 280 characters, link included
export const xembed = {
  id: 'x-embed', name: "Railway posts on X (X's own page, backup)", label: 'official', home: 'https://publish.x.com/', keyName: null,
  quota: { minute: 8, day: 1500, auto: 1500 }, unmetered: true, alwaysThere: true, longestRest: 60,
  address: (req) => ({ ...open(req), headers: { ...open(req).headers, accept: 'text/html' } }),
  posts: {
    ask: (handle) => ({ url: `https://syndication.twitter.com/srv/timeline-profile/screen-name/${handle}` }),
    read(html) {
      const from = html.indexOf('<script id="__NEXT_DATA__"'), a = html.indexOf('>', from) + 1, b = html.indexOf('</script>', a);
      need(from >= 0 && a > 0 && b > a, 'page');
      let data;
      try { data = JSON.parse(html.slice(a, b)); } catch { throw new BadData('json'); }
      const out = [];
      for (const e of arr(data.props?.pageProps?.timeline?.entries, 'entries', 400)) {
        const shown = e?.content?.tweet;
        if (!shown) continue;
        const t = shown.retweeted_status ?? shown, u = obj(t.user, 'user');
        if (!byNumber.has(u.id_str)) continue;
        const handle = handleOf(u.screen_name, 'user.screen_name'), at = Date.parse(str(t.created_at, 'created_at'));
        need(!Number.isNaN(at), 'created_at');
        if (t.in_reply_to_screen_name && t.in_reply_to_screen_name.toLowerCase() !== handle.toLowerCase()) continue;
        const text = words(t.full_text ?? t.text ?? '');
        out.push({ id: number(t.id_str, 'id_str'), author: u.id_str, handle, at, text, cut: text.length >= FULL });
      }
      return { posts: out };
    },
  },
};

const NUMBER = /(?<!\d)\d{5}(?!\d)/;
const CHANGE = /\b(?:cancel|divert|diversion|partial|short.?terminat|short.?originat|re-?schedul|re-?tim|revis|block|specials\b|special\W+(?:\w+\W+){0,3}(?:trains?|services?|memu|express|coach)|express special|delay|late|suspend|regulat|augment|restor|resum|platform|stoppage|additional|extend|extension|withdraw|temporar|chang(?:e|es|ed)\b|new (?:train|service)|introduc)|ரத்து|சிறப்பு|மாற்ற|தாமத|நிறுத்த|रद्द|विशेष|परिवर्तन/i;
const TRAIN = /\b(?:trains?|memu|demu|emu|express|mail|passenger train|services?|coach(?:es)?|line block|power block)\b|ரயில்|गाड़ी|ट्रेन/i;
/** Whether a post may be about trains. Greetings, quizzes and ceremonies must not wake a phone. Hashtags prove nothing. */
export function useful(text) {
  const t = text.replace(/[#@]\w+/g, ' ');
  return TRAIN.test(t) && (NUMBER.test(t) || CHANGE.test(t));
}
