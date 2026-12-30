// The clock. Three triggers, each doing one small job, so no run comes near 10 ms of CPU.
import { callSource, rowOf, SourceError, unusable } from './call.js';
import { BadData } from './check.js';
import { cursorNow, essence, remembered, takeIn, takeNotices, takePosts, tidy } from './events.js';
import { forget } from './installs.js';
import { collect } from './local.js';
import { owe, pay } from './push.js';
import { allowance } from './quota.js';
import { indianrailapi, irctcdev, railradar, srpress, xembed, xposts } from './sources/index.js';
import { granted } from './sources/srpress.js';
import { due } from './sources/xposts.js';
import { DAY, istMinute, MINUTE } from './time.js';
import { beat } from './up.js';

export const CRONS = {
  list: '*/15 * * * *',
  hour: '37 * * * *',
  tick: '3,8,13,18,23,28,33,38,43,48,53,58 * * * *',
};
/** IST hours, at 7 past, for RailRadar's eight looks a day. */
export const SWEEPS = [4, 6, 8, 10, 13, 16, 19, 21];
/** While RailRadar has little left this month, only every second look is taken, or two a day. irctc.dev's list still comes every quarter of an hour. */
const turn = async (ctx, hour) => {
  const n = allowance(ctx.env, railradar, await rowOf(ctx.db, railradar.id), ctx.now()).auto;
  return n >= SWEEPS.length || (n > 2 ? [6, 10, 16, 21] : [6, 16]).includes(hour);
};
const BIG = 400_000; // characters; after a list this long the pushes wait for the next tick

/** Reads one country-wide list. Unchanged since last time: no parsing, no writing, no pushes. */
export async function sweep(ctx, source) {
  if (unusable(ctx.env, source)) return null;
  const was = await remembered(ctx.db, source.id);
  let size = 0;
  const found = await callSource(ctx, source, source.sweep.ask(), (text) => {
    size = text.length;
    const hash = essence(text, source.sweep.volatile);
    if (hash && was?.hash === hash && !was.pending) return null;
    let json;
    try { json = JSON.parse(text); } catch { throw new BadData('json'); }
    return { hash, list: source.sweep.read(json, ctx.now()) };
  }, { user: false, raw: true, timeout: ctx.within ? ctx.within + 4000 : 25_000 });
  if (!found) {
    await ctx.db.prepare('UPDATE lists SET updated_at = ?2 WHERE source = ?1').bind(source.id, ctx.now()).run();
    return { news: 0, more: false, same: true };
  }
  const out = await takeIn(ctx, source, found.list, found.hash);
  if (out.news) {
    await owe(ctx, out.news, out.loud);
    if (size < BIG) await pay(ctx, () => cursorNow(ctx.db));
  }
  return out;
}

/** Southern Railway's page. Without written permission this returns before anything else happens. */
export async function pressReleases(ctx) {
  if (!granted(ctx.env) || unusable(ctx.env, srpress)) return null;
  const seen = await remembered(ctx.db, srpress.id);
  let headers;
  const page = await callSource(ctx, srpress, srpress.page.ask(ctx.env, seen), (html, _, h) => {
    headers = h;
    return srpress.page.read(html, ctx.now());
  }, { user: false, page: true });
  if (!page) return { news: 0 };
  const out = await takeNotices(ctx, srpress, page, headers);
  if (out.news) await owe(ctx, out.news, true);
  return out;
}

/** The newest posts of one account from FxTwitter, going back page by page to the last one known. */
async function newestPosts(ctx, account, was) {
  const posts = [];
  let cursor = null, top = was.newest ?? 0;
  for (let page = 0; page < 3; page++) {
    const got = await callSource(ctx, xposts, xposts.posts.ask(account, was.newest, cursor), (_, json) => xposts.posts.read(json), { user: false, timeout: 22_000 });
    if (!got) break; // nothing newer
    posts.push(...got.posts);
    top = Math.max(top, got.top);
    if (!was.newest || !got.next || got.oldest === null || got.oldest <= was.newest) break;
    cursor = got.next;
  }
  return { posts, newest: Math.min(top, ctx.now()) || null, via: xposts.id };
}

/** The newest posts of every account whose turn it is: Southern Railway's own every five minutes. */
export async function railwayPosts(ctx) {
  let fx = !unusable(ctx.env, xposts), page = !unusable(ctx.env, xembed);
  if (!fx && !page) return null;
  const { results } = await ctx.db.prepare('SELECT * FROM x_accounts').all();
  const known = new Map(results.map((r) => [r.id, r]));
  const come = [];
  const list = due(ctx.now(), new Map(results.map((r) => [r.id, r.last_ok ?? 0])));
  const one = async (account) => {
    const was = known.get(account.x) ?? {};
    let got = null;
    // About one answer in four fails there, mostly at random, so a second question right away usually helps.
    for (let go = 0; fx && !got && go < 2; go++) await calmly(newestPosts(ctx, account, was).then((r) => { got = r; }), () => { fx = false; });
    if (!got && page && account.embed) {
      await calmly(callSource(ctx, xembed, xembed.posts.ask(was.handle ?? account.handle), (html) => xembed.posts.read(html), { user: false, page: true }).then((r) => {
        // The backup may leave posts out, so it never moves the mark up to which everything is known.
        // A page with nothing from the last ten days is one of X's old copies, not a quiet account.
        if (r?.posts.some((p) => p.at > ctx.now() - 10 * DAY)) got = { posts: r.posts, newest: was.newest ?? null, via: xembed.id };
      }), () => { page = false; });
    }
    if (got) come.push({ account, was, ...got });
  };
  if (!ctx.within) for (const account of list) await one(account);
  else {
    // In a hurry, four are read side by side, and what has not come in time waits for its next turn.
    let timer, over = false;
    const time = new Promise((r) => { timer = setTimeout(r, ctx.within); });
    const four = [0, 1, 2, 3].map(async () => { while (!over && list.length) await one(list.shift()); });
    await Promise.race([Promise.all(four), time]).finally(() => { over = true; clearTimeout(timer); });
  }
  const read = [...come]; // an answer that comes later than this must not count as read
  if (!read.length) return { news: 0 };
  const out = await takePosts(ctx, read);
  if (out.news) await owe(ctx, out.news, out.loud);
  return out;
}

/** One question a day, to learn that a key has expired before anyone needs it. */
async function keyCheck(ctx) {
  if (unusable(ctx.env, indianrailapi)) return;
  await callSource(ctx, indianrailapi, indianrailapi.probe.ask(), (_, json) => {
    if (indianrailapi.probe.read(json).refused) throw new SourceError('key', `${indianrailapi.name}: your key needs attention`);
  }, { user: false });
}

const listDue = (ctx) => {
  const m = Math.floor(istMinute(ctx.now()) / 15) * 15; // a trigger may come a little late
  const every = Number(ctx.env.CANCELLED_EVERY);
  const gap = [15, 30, 60].includes(every) ? every : 15;
  return m >= 4 * 60 && m <= 22 * 60 && m % gap === 0;
};

/** The cancelled list has missed two of its turns. */
const listLate = (ctx, last) => {
  const m = istMinute(ctx.now());
  return !unusable(ctx.env, irctcdev) && m >= 5 * 60 && m <= 22 * 60 && ctx.now() - (last ?? 0) > 40 * MINUTE;
};
/** Whether Cloudflare's timer has missed a turn. */
const roundLate = (ctx, beaten) => ctx.now() - (beaten ?? 0) > 9 * MINUTE;
export const overdue = (ctx, beaten, list) => roundLate(ctx, beaten) || listLate(ctx, list);
/**
 * Cloudflare's timer can stand still. The next phone or watch that asks for anything then sets off what is due: one job
 * at a time and never two within four minutes, however many ask. Once the answer has left, Cloudflare gives such work
 * 30 seconds and then drops it, so it has to be done well before that, whatever a slow source does.
 */
export async function catchUp({ within = 14_000, ...rest }, beaten, list) {
  const ctx = { ...rest, within }, now = ctx.now(), was = await ctx.db.prepare("SELECT value, expires_at AS till FROM kv WHERE key = 'round'").first();
  if (was?.till > now) return null;
  // The round for posts goes first. If it was the last one tried and is still due, the list gets its turn.
  const job = listLate(ctx, list) && !(roundLate(ctx, beaten) && was?.value !== 'tick') ? 'list' : 'tick';
  const mine = await ctx.db.prepare(`INSERT INTO kv(key, value, expires_at) VALUES ('round', ?1, ?2)
    ON CONFLICT(key) DO UPDATE SET value = ?1, expires_at = ?2 WHERE expires_at <= ?3 RETURNING key`).bind(job, now + 4 * MINUTE, now).first();
  if (!mine) return null;
  if (job === 'list') await calmly(sweep(ctx, irctcdev)); else await round(ctx);
  return job;
}

/** A source failing is normal and already noted in its health. Anything else is our fault. `rests`: called when it is not to be asked for a while. */
const calmly = (work, rests) => work.catch((e) => { if (!(e instanceof SourceError)) throw e; if (e.resting) rests?.(); });

async function round(ctx) {
  await calmly(pressReleases(ctx));
  await railwayPosts(ctx);
  await pay(ctx, () => cursorNow(ctx.db));
  await beat(ctx); // last, so that it proves the whole round went through
}

export async function onClock(ctx, cron) {
  if (cron === CRONS.list) {
    if (listDue(ctx)) await calmly(sweep(ctx, irctcdev));
  } else if (cron === CRONS.hour) {
    const hour = Math.floor(istMinute(ctx.now()) / 60);
    if (SWEEPS.includes(hour) && await turn(ctx, hour)) await calmly(sweep(ctx, railradar));
    else if (hour === 2) { await tidy(ctx.db, ctx.now()); await forget(ctx.db, ctx.now()); }
    else if (hour === 3) await calmly(keyCheck(ctx));
    else await collect(ctx);
  } else if (cron === CRONS.tick) await round(ctx);
}
