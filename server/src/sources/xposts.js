// What Southern Railway, its six divisions and a few others post on X, read without an account or a key.
// First choice: FxTwitter's public interface, whose makers allow such use. It gives whole posts.
// Backup: the page X itself serves for showing an account on other websites. It is quick, but it
// is weeks old for some accounts and cuts long posts short without saying so.
//
// Accounts are known by X's number, which stays the same when a name changes and cannot be taken
// over by somebody else. Only words written by these numbers ever become a notice.
import { BadData, arr, need, num, obj, str } from '../check.js';

/**
 * `embed`: X's own page was seen to be up to date for this account. `id`: what alerts call the source.
 * `every`: minutes between looks. `label`: "unconfirmed" for an account that is not the railway's own; the phone says so
 * beside every word of it. `wants`: which of its posts are news, where the usual test does not fit.
 * How each was chosen, and which were turned down: docs/x-accounts.md.
 */
export const ACCOUNTS = [
  { x: '3300204362', id: 'gmsr-x', handle: 'GMSRailway', name: 'GM Southern Railway on X', embed: true, every: 5 },
  { x: '915594331607543808', id: 'tnri-x', handle: 'TNRailinfo', name: 'Tamil Nadu Railway Info on X', embed: false, every: 5, label: 'unconfirmed', wants: told },
  { x: '3280461572', id: 'mas-x', handle: 'DrmChennai', name: 'DRM Chennai on X', embed: true },
  { x: '3384044691', id: 'mdu-x', handle: 'drmmadurai', name: 'DRM Madurai on X', embed: false },
  { x: '3287199386', id: 'tpj-x', handle: 'DRMTPJ', name: 'DRM Tiruchirappalli on X', embed: false },
  { x: '2294080368', id: 'sa-x', handle: 'SalemDRM', name: 'DRM Salem on X', embed: true },
  { x: '3145899408', id: 'tvc-x', handle: 'drm_tvc', name: 'DRM Thiruvananthapuram on X', embed: true },
  { x: '3259787654', id: 'pgt-x', handle: 'DRMPalghat', name: 'DRM Palakkad on X', embed: true },
  { x: '551572402', id: 'cmrl-x', handle: 'cmrlofficial', name: 'Chennai Metro Rail on X', embed: false, every: 15, wants: metro },
].map((a) => ({ every: 15, label: 'official', wants: useful, ...a }));
export const byNumber = new Map(ACCOUNTS.map((a) => [a.x, a]));

const MOST = 5; // accounts in one run, so that it stays far below the free plan's 50 requests
/**
 * Whose turn it is. Everybody with the same rhythm is spread over it, so that no run has more to do than another.
 * `read`: when each was last read. One whose last turn failed is asked again in the next run instead of waiting a whole round.
 */
export function due(now, read = null) {
  const turn = Math.floor(now / 300_000), place = new Map();
  const mine = ACCOUNTS.filter((a) => {
    const n = a.every / 5, k = place.get(n) ?? 0;
    place.set(n, k + 1);
    return turn % n === k % n;
  });
  if (!read?.size) return mine;
  const at = (a) => read.get(a.x) ?? 0;
  const late = ACCOUNTS.filter((a) => !mine.includes(a) && now - at(a) > (a.every + 3) * 60_000).sort((a, b) => at(a) - at(b));
  // The service rests after a few failures in a row, and whoever comes last then goes without. So the one that has waited longest comes first, right after the main one.
  const [main, ...others] = mine;
  return [main, ...late, ...others].slice(0, MOST);
}

/** Places of Tamil Nadu, Kerala and Puducherry, and the bigger ones just outside whose trains come here. */
const HERE = new RegExp('\\b(?:chennai|madras|egmore|tambaram|perambur|avadi|arakkonam|tiruvallur|thiruvallur|tiruttani|velachery|kodambakkam|guindy|chengalpat\\w*|kanchi?e?e?puram|melmaruvathur|tindivanam|vill?upp?uram|vellore|katpadi|jolarpett?ai?|tirup+at+ur|tiruvannamalai|puducherry|pondicherry|cuddalore|chidambaram|mayiladuthurai|kumbakonam|thanjavur|th?iruvarur|mannargudi|nagapp?attinam|velankanni|karaikk?al|v(?:riddh|irudh)achalam|ariyalur|tiruch\\w*|trichy|srirangam|lalgudi|karur|namakkal|salem|erode|tirupp?ur|coimbatore|podanur|mettupalayam|ooty|coonoor|nilgiri|pollachi|palani|dindigul|kodaikanal|madurai|virudhunagar|sivakasi|rajapalayam|tenkasi|sengottai|manamadurai|ramanathapuram|rames[hw]*aram|pamban|karaikk?udi|pudukkottai|tirunelveli|tiruchendur|tuticorin|thoothukudi|kovilpatti|nagercoil|kann?iyakumari|bodinay\\w*|theni|hosur|dharmapuri|tamil ?nadu|kerala|thiruvananthapuram|trivandrum|kochuveli|kollam|kayamkulam|alappuzha|kottayam|ernakulam|kochi|aluva|thrissur|guruvayur|shoranur|palakkad|nilambur|kozhikode|kannur|kasaragod|mangaluru|punalur|southern railway)\\b'
  + '|சென்னை|எழும்பூர்|தாம்பரம்|பெரம்பூர்|ஆவடி|அரக்கோணம்|செங்கல்பட்டு|மேல்மருவத்தூர்|திண்டிவனம்|விழுப்புரம்|திருவண்ணாமலை|புதுச்சேரி|கடலூர்|சிதம்பரம்|மயிலாடுதுறை|கும்பகோணம்|தஞ்சாவூர்|திருவாரூர்|மன்னார்குடி|நாகப்பட்டினம்|வேளாங்கண்ணி|காரைக்கால்|விருத்தாசலம்|அரியலூர்|திருச்சி|கரூர்|நாமக்கல்|சேலம்|ஈரோடு|திருப்பூர்|கோவை|கோயம்புத்தூர்|போத்தனூர்|மேட்டுப்பாளையம்|ஊட்டி|பொள்ளாச்சி|பழனி|திண்டுக்கல்|மதுரை|விருதுநகர்|சிவகாசி|ராஜபாளையம்|தென்காசி|செங்கோட்டை|மானாமதுரை|ராமநாதபுரம்|ராமேஸ்வர|காரைக்குடி|புதுக்கோட்டை|நெல்லை|திருச்செந்தூர்|தூத்துக்குடி|கோவில்பட்டி|நாகர்கோவில்|கன்னியாகுமரி|போடி|தேனி|ஓசூர்|தருமபுரி|தர்மபுரி|வேலூர்|காட்பாடி|ஜோலார்பேட்டை|தமிழ|தெற்கு ரயில்வே|திருவனந்தபுரம்|கொல்லம்|கோட்டயம்|எர்ணாகுளம்|குருவாயூர்|பாலக்காடு|கேரள', 'i');
const TOLD = /ரத்து|தாமத|லேட்|நேர(?:ம்|த்தில்)? மாற்ற|மாற்றுப் ?பாதை|மட்டுமே|நிற்கும்|நீட்டிப்பு|சிறப்பு (?:அதிவிரைவு )?(?:ரயில்|MEMU|EMU)|வந்தே பாரத் சிறப்பு|கூடுதல்|எண் மாற்றம்|சிக்னல் கோளாறு|நிறுத்தம்|சேவை(?:களில்)?[^\n]{0,12} மாற்றம்|வேகம் அதிகரிப்பு|cancel|re-?schedul|delay|\blate\b|divert|short.?terminat|stop short|special trains?|suspend/i;
const TALK = /டெண்டர்|கோரிக்கை|DPR|மனு|வருவாய்|கைது|பறிமுதல்|வைரல்|வீடியோ|திருட்டு|அபராத|மசோதா|வேலை|முனைய|வருமா|இயக்கப்படுமா|புதிய (?:ரயில் )?பாதை|திட்ட|ஆய்வு|வரவேற்பு|\?!|tender|petition|arrest|viral|video/i;
const LOCAL = /\bEMU\b|மின்சார ரயில்|புறநகர்|suburban/i;
/**
 * A busy account that also writes about tenders, plans and crime. Its first line says what a post is about, so that line
 * decides; a train number and a place of our region must be somewhere in the post.
 */
export function told(text) {
  const head = text.split('\n').find((s) => s.replace(/[^\p{L}]/gu, '').length > 12) ?? text;
  return TOLD.test(head) && !TALK.test(head) && (NUMBER.test(text) || LOCAL.test(text)) && HERE.test(text);
}
/** The metro posts about tickets, contracts and art as well. */
export function metro(text) {
  return /(?:train|metro) (?:services?|trains?)[\s\S]{0,160}(?:delay|resum|suspend|disrupt|modified|frequenc|rectif|extend)|(?:trains?|services?)[\s\S]{0,80}time.?table|time.?table will be|technical (?:issue|glitch|fault)[\s\S]{0,120}\bline\b|கால அட்டவணை|மாற்றியமைக்கப்பட்ட நேர|சேவை[\s\S]{0,60}(?:தாமத|பாதிப்பு|நிறுத்த|நீட்டி)/i.test(text) && !/ticketing/i.test(text);
}

const FX = 'https://api.fxtwitter.com/2/';
const open = (req) => ({ ...req, headers: { 'user-agent': 'feed-reader/1.0', ...req.headers } });
const number = (v, f) => { need(typeof v === 'string' && /^\d{5,25}$/.test(v), f); return v; };
const handleOf = (v, f) => { need(typeof v === 'string' && /^\w{1,20}$/.test(v), f); return v; };
/** Pictures and videos leave a short link at the end of the text. It says nothing. */
const words = (s) => s.replace(/(?:\s*https:\/\/t\.co\/\w+)+\s*$/, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').trim();

/** The names of a post's pictures. The railway often writes the trains, days and times only there. Nothing but X's own picture store counts. */
const pics = (urls) => (Array.isArray(urls) ? urls : []).map((u) => /^https:\/\/pbs\.twimg\.com\/media\/([\w-]{5,40})(?:\.(jpg|jpeg|png|webp)|\?format=(jpg|jpeg|png|webp))/.exec(u ?? '')).filter(Boolean).map((m) => `${m[1]}.${m[2] ?? m[3]}`).slice(0, 4);
export const PICTURE = /^[\w-]{5,40}\.(?:jpg|jpeg|png|webp)$/;

/** One post as FxTwitter tells it, or null for one that is not ours to use. */
function whole(p) {
  const a = obj(p.author, 'author');
  if (!byNumber.has(a.id)) return null;
  const handle = handleOf(a.screen_name, 'author.screen_name'), to = p.replying_to?.screen_name;
  if (to && to.toLowerCase() !== handle.toLowerCase()) return null; // an answer to a passenger
  return { id: number(p.id, 'id'), author: a.id, handle, at: num(p.created_timestamp, 'created_timestamp') * 1000, text: words(p.text ?? ''), cut: false, pics: pics(p.media?.photos?.map?.((x) => x?.url)) };
}

export const xposts = {
  id: 'x-posts', name: 'Railway posts on X (FxTwitter)', label: 'official', home: 'https://docs.fxembed.com/api/introduction', keyName: null,
  // They allow 1,000 a minute for one address. This asks for about five every five minutes, but Cloudflare's addresses are shared,
  // so "too often" is about others and over with the minute. Resting for longer only made special trains late.
  quota: { minute: 16, day: 3500, auto: 3500 }, unmetered: true, alwaysThere: true, longestRest: 15, burst: 3, byTheMinute: true,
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
        out.push({ id: number(t.id_str, 'id_str'), author: u.id_str, handle, at, text, cut: text.length >= FULL, pics: pics((t.extended_entities ?? t.entities)?.media?.filter?.((x) => x?.type === 'photo').map((x) => x.media_url_https)) });
      }
      return { posts: out };
    },
  },
};

const NUMBER = /(?<!\d)\d{5}(?!\d)/;
const CHANGE = /\b(?:cancel|divert|diversion|partial|short.?terminat|short.?originat|re-?schedul|re-?tim|revis|block|specials\b|special\W+(?:\w+\W+){0,3}(?:trains?|services?|memu|express|coach)|express special|delay|late|suspend|regulat|augment|restor|resum|platform|stoppage|additional|extend|extension|withdraw|temporar|chang(?:e|es|ed)\b|new (?:train|service)|introduc|frequenc|time.?table|disrupt)|ரத்து|சிறப்பு|மாற்ற|தாமத|நிறுத்த|நீட்டி|கூடுதல்|रद्द|विशेष|परिवर्तन/i;
const TRAIN = /\b(?:trains?|memu|demu|emu|express|mail|passenger train|services?|coach(?:es)?|line block|power block)\b|ரயில்|எக்ஸ்பிரஸ்|மெமு|गाड़ी|ट्रेन/i;
/** Whether a post may be about trains. Greetings, quizzes and ceremonies must not wake a phone. Hashtags prove nothing. */
export function useful(text) {
  const t = text.replace(/[#@]\w+/g, ' ');
  return TRAIN.test(t) && (NUMBER.test(t) || CHANGE.test(t));
}
