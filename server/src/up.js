// Is it working? Public on purpose, for the watch on GitHub and the landing page. It names no phone, key or address.
import { istMinute, ist, HOUR, MINUTE } from './time.js';
import { pushProblem } from './push.js';

const say = (state, since) => ({ state, since: since ? ist(since) : null });

export async function condition(ctx) {
  const now = ctx.now(), { results } = await ctx.db.prepare(`SELECT 'beat' AS id, CAST(value AS INTEGER) AS ok, NULL AS err, 0 AS fails, NULL AS err_at FROM kv WHERE key = 'beat'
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
  };
  const down = Object.values(parts).filter((p) => p.state === 'down').length;
  return { ok: down === 0, state: parts.clock.state === 'down' ? 'down' : down ? 'partly' : 'ok', serverTime: ist(now), parts };
}
export const beat = (ctx) => ctx.db.prepare("INSERT OR REPLACE INTO kv(key, value, expires_at) VALUES ('beat', ?1, 9e15)").bind(String(ctx.now())).run();
