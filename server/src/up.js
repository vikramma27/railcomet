// Is it working? Public on purpose, for the watch on GitHub and the landing page. It names no phone, key or address.
// Nobody is left unwatched: GitHub and every phone look at this server, and this server notes when GitHub last did.
import { istMinute, ist, HOUR, MINUTE } from './time.js';
import { pushProblem } from './push.js';

/** GitHub starts planned runs late, sometimes by an hour. */
export const WATCH_LATE = 3 * HOUR;
const say = (state, since) => ({ state, since: since ? ist(since) : null });

export async function condition(ctx) {
  const now = ctx.now(), { results } = await ctx.db.prepare(`SELECT 'beat' AS id, CAST(value AS INTEGER) AS ok, NULL AS err, 0 AS fails, NULL AS err_at FROM kv WHERE key = 'beat'
    UNION ALL SELECT 'watch', CAST(value AS INTEGER), NULL, 0, NULL FROM kv WHERE key = 'watch'
    UNION ALL SELECT 'posts', MIN(last_ok), NULL, 0, NULL FROM x_accounts WHERE id = '3300204362'
    UNION ALL SELECT id, last_ok, err_kind, fails, last_err_at FROM sources WHERE id IN ('irctcdev', 'fcm')`).all();
  const at = new Map(results.map((r) => [r.id, r])), age = (id) => now - (at.get(id)?.ok ?? 0), m = istMinute(now);
  const push = at.get('fcm') ?? {};
  const parts = {
    clock: say(age('beat') < 17 * MINUTE ? 'ok' : 'down', at.get('beat')?.ok),
    posts: say(ctx.env.SOURCE_XPOSTS === 'off' ? 'off' : age('posts') < 2 * HOUR ? 'ok' : 'down', at.get('posts')?.ok),
    // Asked from 04:00 to 22:00 only.
    cancelled: say(ctx.env.SOURCE_IRCTCDEV === 'off' ? 'off' : m < 6 * 60 || m > 22 * 60 || age('irctcdev') < 3 * HOUR ? 'ok' : 'down', at.get('irctcdev')?.ok),
    push: say(pushProblem(ctx.env) || push.err === 'key' || (push.err && push.fails >= 4) ? 'down' : 'ok', push.ok),
    // The watch being late does not make the server unwell, so it does not count below.
    watch: say(age('watch') < WATCH_LATE ? 'ok' : 'late', at.get('watch')?.ok),
  };
  const down = Object.values(parts).filter((p) => p.state === 'down').length;
  const c = { ok: down === 0, state: parts.clock.state === 'down' ? 'down' : down ? 'partly' : 'ok', serverTime: ist(now), parts };
  return { said: c, beat: at.get('beat')?.ok ?? null, list: at.get('irctcdev')?.ok ?? null };
}
/** GitHub says who it is when it looks. More than one note in four minutes is not written down. */
export const watched = (ctx) => ctx.db.prepare("INSERT INTO kv(key, value, expires_at) VALUES ('watch', ?1, 9e15) ON CONFLICT(key) DO UPDATE SET value = ?1 WHERE CAST(value AS INTEGER) < ?2").bind(String(ctx.now()), ctx.now() - 4 * MINUTE).run();
export const beat = (ctx) => ctx.db.prepare("INSERT OR REPLACE INTO kv(key, value, expires_at) VALUES ('beat', ?1, 9e15)").bind(String(ctx.now())).run();
