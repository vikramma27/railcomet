// Turns "what a source lists now" into "what changed", once, without ever inventing good news.
//
// A slot is what an event is about: one train, one subject (S service, T timing, R route) and
// one starting date. The detail is what is said about it. For every source we remember the
// slots it listed last time; only a difference is looked at further.
import { callSource, SourceError, unusable } from './call.js';
import { sha256 } from './hash.js';
import { byNumber, xone, xposts } from './sources/xposts.js';
import { DAY, HOUR, istDate, addDays, ist, MINUTE, spoken, toIst } from './time.js';

export const KEEP_DAYS = 60;
export const PAGE = 200;
/** New facts handled in one run; the rest wait for the next. Keeps a run inside 10 ms of CPU. */
export const MOST = 250;

const RANK = { official: 3, third_party: 2, unconfirmed: 1 };
const GROUP = { cancelled: 'S', partly_cancelled: 'S', restored: 'S', rescheduled: 'T', delayed: 'T', diverted: 'R' };
/** Trains numbered by the southern zones first, if there is more than one run can take. */
/** News that somebody is waiting for: a special train, a word of Southern Railway itself, or trouble with one of its trains. It may wake a sleeping phone. */
export const urgent = (ev) => ev.kind === 'special' || /special|சிறப்பு/i.test(ev.original ?? '') || (ev.kind === 'notice' ? ev.source.label === 'official' : ev.source.label !== 'unconfirmed' && southern(ev.trainNo ?? '') === 0);
const southern = (no) => (/^(0[67]|1[67]|2[06]|4|5[67]|[12]2[67]|6[67])/.test(no) ? 0 : 1);

const nameOf = (i) => (i.trainName ? `${i.trainNo} ${i.trainName}` : `Train ${i.trainNo}`);
const clockOf = (t) => `${t.slice(11, 16)} on ${spoken(t.slice(0, 10))}`;
function late(min) {
  const h = Math.floor(min / 60), m = min % 60;
  return [h ? `${h} h` : '', m || !h ? `${m} min` : ''].filter(Boolean).join(' ');
}

export function sentence(i) {
  const who = nameOf(i), on = spoken(i.date);
  switch (i.kind) {
    case 'cancelled': return `${who} is cancelled on ${on}.`;
    case 'partly_cancelled': return i.from && i.to ? `${who} will not run between ${i.from} and ${i.to} on ${on}.` : `${who} is cancelled for part of its way on ${on}.`;
    case 'diverted': return `${who} of ${on} is diverted${i.from && i.to ? ` between ${i.from} and ${i.to}` : ''}.${i.skips.length ? ` It will not call at ${i.skips.slice(0, 8).join(', ')}${i.skips.length > 8 ? ' and others' : ''}.` : ''}`;
    case 'rescheduled': return `${who} of ${on} ${i.newTime ? `will now leave at ${clockOf(i.newTime)}` : 'has a new starting time'}${i.delayMin ? `, ${late(i.delayMin)} late` : ''}.`;
    case 'restored': return `${who} is no longer on the cancelled list for ${on}.`;
    default: return `${who}: a change on ${on}.`;
  }
}

/** True when `less` says nothing that `full` does not: the same kind, and each part equal or left out. */
const says = (full, less) => {
  const a = full.split('~'), b = less.split('~');
  return a[0] === b[0] && b.every((v, n) => v === '' || v === a[n]);
};
const detailOf = (i) => [i.kind, i.from ?? '', i.to ?? '', i.newTime ?? '', i.skips.join(',')].join('~');

/** The event as the phone receives it. The id covers source, train, kind and dates; a corrected
 *  version adds what it replaces and what it says, or it would carry the id it corrects. */
function toEvent(source, i, label, stamp, replaces, slot) {
  const plainSlot = `${i.trainNo}|${GROUP[i.kind]}|${i.date}`;
  const extra = [replaces ? `${replaces}|${detailOf(i)}` : '', slot === plainSlot ? '' : slot].filter(Boolean);
  return {
    id: sha256([source.id, i.trainNo, i.kind, i.date, ...extra].join('|')),
    kind: i.kind, trainNo: i.trainNo, trainName: i.trainName, dates: [i.date], from: i.from, to: i.to, skips: i.skips,
    delayMin: i.delayMin, newTime: i.newTime, text: sentence(i), original: i.original,
    source: { id: source.id, name: source.name, label, url: source.home },
    otherSources: [], publishedAt: null, fetchedAt: stamp, replaces, parsed: true,
  };
}

/** Remembered lines: slot, detail, runs without it, 1 if only known from an archived list.
 *  They stay text until one is needed: most lines are only compared. */
const load = (text) => new Map((text ? text.split('\n') : []).map((l) => [l.slice(0, l.indexOf('\t')), l]));
const line = (slot, detail, misses = 0, old = false) => `${slot}\t${detail}\t${misses}\t${old ? 1 : 0}`;
const unpack = (l) => {
  const [, detail, misses, old] = l.split('\t');
  return { detail, misses: Number(misses), old: old === '1' };
};
const dump = (map) => [...map.values()].join('\n');

/** The part of an answer that matters, for spotting "nothing changed" before any parsing.
 *  Null for a source whose list is never the same twice: there the look would be wasted. */
export function essence(text, volatile) {
  if (!volatile) return null;
  const a = text.indexOf('"trains"'), b = text.lastIndexOf(']');
  if (a < 0 || b < a) return sha256(text);
  return sha256(text.slice(0, a).replace(volatile, '') + text.slice(a, b) + text.slice(b).replace(volatile, ''));
}

export const remembered = (db, id) => db.prepare('SELECT * FROM lists WHERE source = ?1').bind(id).first();

/**
 * list: { date, items, complete, archived } as a source's sweep.read returns it.
 * Returns { news, more }: how many events phones should hear about, and whether some wait.
 */
export async function takeIn(ctx, source, list, hash) {
  const now = ctx.now(), today = istDate(now), stamp = ist(now), { db } = ctx;
  const { results: lists } = await db.prepare('SELECT source, items, updated_at FROM lists').all();
  const before = load(lists.find((l) => l.source === source.id)?.items);

  // 1. What the source says now, without junk: odd numbers, long past or far future dates.
  const current = new Map(), oldest = addDays(today, -1), furthest = addDays(today, 130);
  for (const i of list.items) {
    if (!/^\d{5}$/.test(i.trainNo) || i.date < oldest || i.date > furthest) continue;
    let slot = `${i.trainNo}|${GROUP[i.kind]}|${i.date}`;
    const detail = detailOf(i);
    const twin = current.get(slot);
    if (twin?.detail === detail) continue;
    if (twin) slot += '|2'; // cut short at both ends: two facts about one train
    if (!current.has(slot)) current.set(slot, { item: i, detail });
  }

  // 2. Compare with last time.
  const next = new Map(), changed = [], gone = [];
  let waiting = false;
  const keep = (slot, v, misses = v.misses) => { waiting ||= misses > 0; next.set(slot, line(slot, v.detail, misses, v.old)); };
  for (const [slot, now_] of current) {
    const raw = before.get(slot);
    if (raw === line(slot, now_.detail)) { next.set(slot, raw); continue; } // nearly always
    const was = raw && unpack(raw);
    if (was && was.detail === now_.detail && (list.archived || !was.old)) keep(slot, was, 0);
    else if (list.archived && was && !was.old) keep(slot, was); // old news never overrides fresh news
    else changed.push([slot, now_]);
  }
  const missing = [...before].filter(([slot]) => !current.has(slot));
  const dayOf = (slot) => slot.slice(8, 18); // 12657|S|2026-12-27
  const judged = missing.filter(([slot]) => dayOf(slot) === list.date);
  let wasListed = 0;
  for (const slot of before.keys()) if (dayOf(slot) === list.date) wasListed++;
  // Half the list vanishing at once is a broken list, not good news.
  const believable = list.complete && judged.length <= Math.max(10, wasListed / 2);
  for (const [slot, raw] of missing) {
    const day = dayOf(slot), was = unpack(raw);
    if (day < today) continue;                       // over: forget it quietly
    if (source.sweep.absence !== 'restores') { if (!list.complete) keep(slot, was); continue; }
    if (day !== list.date) { keep(slot, was); continue; } // this list says nothing about that day
    if (!believable) { keep(slot, was, 0); continue; }
    if (was.old) continue;                           // only ever known from an archived list
    if (was.misses + 1 < 2) keep(slot, was, was.misses + 1);
    else gone.push([slot, was]);
  }

  // 3. Only so many per run.
  changed.sort((a, b) => southern(a[1].item.trainNo) - southern(b[1].item.trainNo));
  const more = changed.length > MOST;
  for (const [slot] of changed.splice(MOST)) if (before.has(slot)) keep(slot, unpack(before.get(slot)));

  // 4. What is already known about these slots, from anyone.
  const slots = [...changed, ...gone].map(([slot]) => slot);
  const known = new Map();
  if (slots.length) {
    const { results } = await db.prepare('SELECT id, slot, detail, source, rank, body FROM events WHERE active = 1 AND slot IN (SELECT value FROM json_each(?1))')
      .bind(JSON.stringify(slots)).all();
    for (const r of results) known.set(r.slot, [...(known.get(r.slot) ?? []), r]);
  }

  const label = list.archived ? 'unconfirmed' : source.label, rank = RANK[label];
  const insert = [], retire = [], rewrite = [];
  let loud = false;
  const add = (slot, detail, ev) => (loud ||= urgent(ev)) !== null && insert.push([ev.id, slot, detail, ev.source.id, RANK[ev.source.label], ev.dates[0], JSON.stringify(ev)]);

  for (const [slot, { item, detail }] of changed) {
    next.set(slot, line(slot, detail, 0, list.archived));
    const others = known.get(slot) ?? [];
    const same = others.find((e) => e.detail === detail) ?? others.find((e) => says(e.detail, detail));
    if (same) {
      const ev = JSON.parse(same.body);
      const mine = { id: source.id, name: source.name, label, url: source.home };
      if (rank > same.rank) {
        // Better standing for the same fact: the phone should hear that it is now confirmed.
        ev.otherSources = [ev.source, ...ev.otherSources].filter((s) => s.id !== source.id);
        ev.source = mine;
        ev.fetchedAt = stamp;
        add(slot, same.detail, ev);
      } else if (same.source !== source.id && !ev.otherSources.some((s) => s.id === source.id)) {
        ev.otherSources.push(mine);
        rewrite.push([same.id, JSON.stringify(ev)]);
      }
      continue;
    }
    const best = [...others].sort((a, b) => b.rank - a.rank)[0];
    if (best && list.archived) continue; // unconfirmed talk never joins or replaces better news
    // Official news stands against third parties; a source may always correct itself.
    const beaten = best && rank >= best.rank ? best : others.find((e) => e.source === source.id && e.rank <= rank);
    for (const e of others) if (beaten === best ? e.rank <= rank : e === beaten) retire.push(e.id);
    add(slot, detail, toEvent(source, item, label, stamp, beaten?.id ?? null, slot));
  }

  // 5. Missing from two good lists in a row. Still not good news while another source lists it
  //    or an official notice stands.
  const elsewhere = lists.filter((l) => l.source !== source.id && l.updated_at > now - DAY);
  for (const [slot, was] of gone) {
    const old = (known.get(slot) ?? []).sort((a, b) => b.rank - a.rank)[0];
    if (!old || JSON.parse(old.body).kind === 'restored') continue;
    if (old.rank > rank || elsewhere.some((l) => ('\n' + l.items).includes(`\n${slot}\t`))) { keep(slot, was, 1); continue; }
    const prev = JSON.parse(old.body);
    const item = {
      kind: 'restored', trainNo: prev.trainNo, trainName: prev.trainName, date: prev.dates[0], from: prev.from, to: prev.to, skips: [], delayMin: null, newTime: null,
      original: `Not on ${source.name}'s cancelled list in two checks one after the other`,
    };
    retire.push(old.id);
    add(slot, detailOf(item), toEvent(source, item, label, stamp, old.id, slot));
  }

  // 6. All of it, or none of it.
  const pending = more || waiting ? 1 : 0;
  const work = [];
  if (retire.length) work.push(db.prepare('UPDATE events SET active = 0 WHERE id IN (SELECT value FROM json_each(?1))').bind(JSON.stringify(retire)));
  if (rewrite.length) {
    work.push(db.prepare(`UPDATE events SET body = j.b FROM (SELECT json_extract(value, '$[0]') AS i, json_extract(value, '$[1]') AS b FROM json_each(?1)) AS j WHERE events.id = j.i`)
      .bind(JSON.stringify(rewrite)));
  }
  if (insert.length) work.push(store(db, insert, now));
  work.push(db.prepare(`INSERT INTO lists(source, hash, items, pending, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)
    ON CONFLICT(source) DO UPDATE SET hash = excluded.hash, items = excluded.items, pending = excluded.pending, updated_at = excluded.updated_at`)
    .bind(source.id, hash, dump(next), pending, now));
  await db.batch(work);
  return { news: insert.length, more, loud };
}

const store = (db, list, now) => db.prepare(`
  INSERT OR REPLACE INTO events(id, slot, detail, source, rank, last_date, body, created_at)
  SELECT json_extract(value, '$[0]'), json_extract(value, '$[1]'), json_extract(value, '$[2]'), json_extract(value, '$[3]'),
    json_extract(value, '$[4]'), json_extract(value, '$[5]'), json_extract(value, '$[6]'), ?2
  FROM json_each(?1) ORDER BY key`).bind(JSON.stringify(list), now);

/** A press-release page: new or re-worded entries become notices for the phone to read itself. */
export async function takeNotices(ctx, source, page, headers) {
  const now = ctx.now(), today = istDate(now), was = await remembered(ctx.db, source.id);
  const before = load(was?.items), next = new Map(), insert = [], retire = [];
  for (const p of page) {
    const slot = `notice|${sha256(p.url).slice(0, 24)}`, detail = sha256(p.title).slice(0, 16);
    const old = before.get(slot);
    next.set(slot, line(slot, detail));
    if (old === next.get(slot)) continue;
    // On the very first look, only what was published today or yesterday is news.
    if (!was && !(p.date && p.date >= addDays(today, -1))) continue;
    const prev = old && await ctx.db.prepare('SELECT id FROM events WHERE slot = ?1 AND active = 1').bind(slot).first();
    if (prev) retire.push(prev.id);
    const ev = {
      id: sha256([source.id, p.url, 'notice', p.date ?? '', ...(prev ? [prev.id, detail] : [])].join('|')),
      kind: 'notice', trainNo: null, trainName: null, dates: [], from: null, to: null, skips: [], delayMin: null, newTime: null,
      text: p.title.length > 140 ? p.title.slice(0, 137) + '...' : p.title, original: p.title,
      source: { id: source.id, name: source.name, label: source.label, url: p.url }, otherSources: [],
      publishedAt: p.date ? toIst(p.date + 'T00:00:00+05:30') : null, fetchedAt: ist(now), replaces: prev?.id ?? null, parsed: false,
    };
    insert.push([ev.id, slot, detail, source.id, RANK[source.label], null, JSON.stringify(ev)]);
  }
  // Entries that left the page are remembered, so they are not news again if they come back.
  for (const [slot, v] of before) if (!next.has(slot) && next.size < 400) next.set(slot, v);
  const work = [];
  if (retire.length) work.push(ctx.db.prepare('UPDATE events SET active = 0 WHERE id IN (SELECT value FROM json_each(?1))').bind(JSON.stringify(retire)));
  if (insert.length) work.push(store(ctx.db, insert, now));
  work.push(ctx.db.prepare(`INSERT INTO lists(source, items, etag, modified, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)
    ON CONFLICT(source) DO UPDATE SET items = excluded.items, etag = excluded.etag, modified = excluded.modified, updated_at = excluded.updated_at`)
    .bind(source.id, dump(next), headers.get('etag'), headers.get('last-modified'), now));
  await ctx.db.batch(work);
  return { news: insert.length };
}

/** The whole of a post that X's own page cut short, or null when it cannot be had just now. */
async function wholePost(ctx, id) {
  if (unusable(ctx.env, xposts)) return null;
  try {
    return await callSource(ctx, xone, xone.one.ask(id), (_, json) => xone.one.read(json, id), { user: false });
  } catch (e) { if (!(e instanceof SourceError)) throw e; return null; }
}

/**
 * Posts by the chosen accounts become notices for the phone to read itself.
 * read: [{ account, was, posts, newest, via }]. Every post's number is kept for good, so none comes twice.
 */
export async function takePosts(ctx, read) {
  const { db } = ctx, now = ctx.now(), found = new Map();
  for (const { posts, was } of read) {
    // Normally a day and a half back. After a long silence, back to when the account was last read.
    const from = Math.max(now - 7 * DAY, Math.min(now - 36 * HOUR, (was.last_ok ?? now) - HOUR));
    for (const p of posts) if (p.at > from && p.at < now + 10 * MINUTE && p.text && !(found.has(p.id) && p.cut)) found.set(p.id, p);
  }
  const seen = found.size ? new Set((await db.prepare('SELECT id FROM posts WHERE id IN (SELECT value FROM json_each(?1))').bind(JSON.stringify([...found.keys()])).all()).results.map((r) => r.id)) : new Set();
  const fresh = [...found.values()].filter((p) => !seen.has(p.id)).sort((a, b) => a.at - b.at);
  const done = [], insert = [];
  let asks = 3, loud = false;
  for (let p of fresh) {
    const a = byNumber.get(p.author);
    if (a.wants(p.text)) {
      if (p.cut) {
        if (asks-- <= 0) continue; // the next run goes on from here
        const all = await wholePost(ctx, p.id);
        if (!all && now - p.at < 12 * MINUTE) continue; // the whole text may be there in five minutes
        // Better part of a warning than none. The dots tell the phone and its owner that there is more.
        p = all ?? { ...p, text: p.text.replace(/\s+\S*$/, '') + ' …' };
      }
      const ev = {
        id: sha256(`x|${p.id}`), kind: 'notice', trainNo: null, trainName: null, dates: [], from: null, to: null, skips: [], delayMin: null, newTime: null,
        text: p.text.length > 140 ? p.text.slice(0, 137) + '...' : p.text, original: p.text.slice(0, 4000),
        source: { id: a.id, name: a.name, label: a.label, url: `https://x.com/${p.handle}/status/${p.id}` }, otherSources: [],
        publishedAt: ist(p.at), fetchedAt: ist(now), replaces: null, parsed: false, ...(p.pics?.length ? { pics: p.pics } : {}),
      };
      loud ||= urgent(ev);
      // A phone paired later still gets it for two weeks.
      insert.push([ev.id, `post|${p.id}`, sha256(p.text).slice(0, 16), a.id, RANK[a.label], addDays(istDate(p.at), 14), JSON.stringify(ev)]);
    }
    done.push([p.id, p.author, p.at]);
  }
  const work = read.map(({ account, was, posts, newest, via }) => db.prepare(`INSERT INTO x_accounts(id, handle, newest, last_ok, via) VALUES (?1, ?2, ?3, ?4, ?5)
    ON CONFLICT(id) DO UPDATE SET handle = excluded.handle, newest = excluded.newest, last_ok = excluded.last_ok, via = excluded.via`)
    .bind(account.x, posts.find((p) => p.author === account.x)?.handle ?? was.handle ?? account.handle, newest, now, via));
  if (done.length) work.push(db.prepare("INSERT OR IGNORE INTO posts(id, author, at) SELECT json_extract(value, '$[0]'), json_extract(value, '$[1]'), json_extract(value, '$[2]') FROM json_each(?1)").bind(JSON.stringify(done)));
  if (insert.length) work.push(store(db, insert, now));
  await db.batch(work);
  return { news: insert.length, loud };
}

/**
 * One page of the feed, as JSON text: the stored events are passed on without re-reading them. It also says when the server
 * last looked for news and last read Southern Railway's posts, so that a phone can tell "nothing new" from "nobody looks".
 */
export async function feed(db, since, now) {
  const { top, beat, posts, list } = await db.prepare(`SELECT COALESCE(MAX(seq), 0) AS top, (SELECT CAST(value AS INTEGER) FROM kv WHERE key = 'beat') AS beat,
    (SELECT last_ok FROM x_accounts WHERE id = '3300204362') AS posts, (SELECT last_ok FROM sources WHERE id = 'irctcdev') AS list FROM events`).first();
  let from = since;
  // A cursor from an older database would otherwise wait for ever.
  if (from !== null && from > top) from = 0;
  const { results } = from === null
    // A phone's first visit: what still matters, not two months of history.
    ? await db.prepare('SELECT seq, body FROM events WHERE active = 1 AND (last_date IS NULL OR last_date >= ?1) ORDER BY seq LIMIT ?2').bind(addDays(istDate(now), -1), PAGE).all()
    : await db.prepare('SELECT seq, body FROM events WHERE seq > ?1 ORDER BY seq LIMIT ?2').bind(from, PAGE).all();
  const cursor = results.length ? results.at(-1).seq : from ?? top;
  const time = (ms) => (ms ? `"${ist(ms)}"` : 'null');
  return { beat, list, text: `{"events":[${results.map((r) => r.body).join(',')}],"cursor":"${cursor}","looked":${time(beat)},"posts":${time(posts)}}` };
}

export const cursorNow = async (db) => String((await db.prepare('SELECT COALESCE(MAX(seq), 0) AS top FROM events').first()).top);

export const tidy = (db, now) => db.batch([
  db.prepare('DELETE FROM events WHERE created_at < ?1').bind(now - KEEP_DAYS * DAY),
  db.prepare('DELETE FROM cache WHERE expires_at < ?1').bind(now),
  db.prepare('DELETE FROM kv WHERE expires_at < ?1').bind(now - HOUR),
]);
