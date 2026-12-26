// The clock. Three triggers, each doing one small job, so no run comes near 10 ms of CPU.
import { callSource, SourceError, unusable } from './call.js';
import { BadData } from './check.js';
import { cursorNow, essence, remembered, takeIn, takeNotices, tidy } from './events.js';
import { owe, pay } from './push.js';
import { indianrailapi, irctcdev, railradar, srpress } from './sources/index.js';
import { granted } from './sources/srpress.js';
import { istMinute } from './time.js';

export const CRONS = {
  list: '*/15 * * * *',
  hour: '37 * * * *',
  tick: '3,8,13,18,23,28,33,38,43,48,53,58 * * * *',
};
/** IST hours, at 7 past, for RailRadar's eight looks a day. */
export const SWEEPS = [4, 6, 8, 10, 13, 16, 19, 21];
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
  }, { user: false, raw: true, timeout: 25_000 });
  if (!found) {
    await ctx.db.prepare('UPDATE lists SET updated_at = ?2 WHERE source = ?1').bind(source.id, ctx.now()).run();
    return { news: 0, more: false, same: true };
  }
  const out = await takeIn(ctx, source, found.list, found.hash);
  if (out.news) {
    await owe(ctx.db, out.news);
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
  if (out.news) await owe(ctx.db, out.news);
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

/** A source failing is normal and already noted in its health. Anything else is our fault. */
const calmly = (work) => work.catch((e) => { if (!(e instanceof SourceError)) throw e; });

export async function onClock(ctx, cron) {
  if (cron === CRONS.list) {
    if (listDue(ctx)) await calmly(sweep(ctx, irctcdev));
  } else if (cron === CRONS.hour) {
    const hour = Math.floor(istMinute(ctx.now()) / 60);
    if (SWEEPS.includes(hour)) await calmly(sweep(ctx, railradar));
    else if (hour === 2) await tidy(ctx.db, ctx.now());
    else if (hour === 3) await calmly(keyCheck(ctx));
  } else if (cron === CRONS.tick) {
    await calmly(pressReleases(ctx));
    await pay(ctx, () => cursorNow(ctx.db));
  }
}
