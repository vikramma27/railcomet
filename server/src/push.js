// Wakes the phones through Firebase Cloud Messaging, HTTP v1. Data only: type, cursor, count.
// Error codes: https://firebase.google.com/docs/cloud-messaging/error-codes
import { noteFailure, noteSuccess, rowOf, SourceError, request } from './call.js';
import { fingerprint } from './hash.js';
import { DAY, HOUR, MINUTE } from './time.js';

export const FCM = { id: 'fcm', name: 'Push messages' };
/** Everybody but the owner's own phones listens to this. In `devices` they are all together one row. */
export const TOPIC = 'news', EVERYONE = '*';
const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';

function parse(text, fields) {
  try {
    const v = JSON.parse(text.trim()); // a stray byte-order mark or line end goes too
    return fields.every((f) => typeof v[f] === 'string' && v[f]) ? v : null;
  } catch { return null; }
}
export const account = (env) => parse(env.FCM_SERVICE_ACCOUNT ?? '', ['project_id', 'client_email', 'private_key']);
export const client = (env) => parse(env.FIREBASE_CLIENT ?? '', ['projectId', 'senderId', 'appId', 'apiKey']);

/** Why pushes cannot work at all, or null. */
export function pushProblem(env) {
  if (!env.FCM_SERVICE_ACCOUNT) return 'The Firebase service account is not saved yet';
  const a = account(env);
  if (!a) return 'The saved Firebase service account is not the complete JSON file';
  const c = client(env);
  if (c && c.projectId !== a.project_id) return 'The Firebase service account and client settings belong to different projects';
  return null;
}

const b64 = (bytes) => btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const b64text = (s) => b64(new TextEncoder().encode(s));

/** Signs the hour-long pass Google exchanges for an access token. */
export async function signedPass(acc, now) {
  const der = Uint8Array.from(atob(acc.private_key.replace(/-----[^-]+-----|\\n|\s+/g, '')), (ch) => ch.charCodeAt(0));
  const key = await crypto.subtle.importKey('pkcs8', der, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const iat = Math.floor(now / 1000);
  const head = b64text(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = b64text(JSON.stringify({ iss: acc.client_email, scope: SCOPE, aud: TOKEN_URL, iat, exp: iat + 3600 }));
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(`${head}.${claims}`));
  return `${head}.${claims}.${b64(new Uint8Array(sig))}`;
}

const problem = (say, extra) => new SourceError('down', say, extra);

async function accessToken(ctx, acc) {
  const slot = `fcm:${fingerprint(acc.private_key)}`, now = ctx.now();
  const have = await ctx.db.prepare('SELECT value FROM kv WHERE key = ?1 AND expires_at > ?2').bind(slot, now).first();
  if (have) return have.value;
  let pass;
  try { pass = await signedPass(acc, now); } catch { throw new SourceError('key', 'The Firebase service account key cannot be read; save the file again'); }
  let res;
  try {
    res = await request(ctx, TOKEN_URL, {
      method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: pass }).toString(),
    });
  } catch { throw problem('Google could not be reached to sign in'); }
  if (res.status >= 400 && res.status < 500 && res.status !== 429) throw new SourceError('key', 'Google refused the Firebase service account; it may have been deleted');
  let got = null;
  try { got = JSON.parse(res.text); } catch { /* handled below */ }
  if (res.status !== 200 || typeof got?.access_token !== 'string') throw problem('Google sign-in is not answering properly');
  const life = Number.isFinite(got.expires_in) ? got.expires_in * 1000 : HOUR;
  await ctx.db.prepare('INSERT OR REPLACE INTO kv(key, value, expires_at) VALUES (?1, ?2, ?3)').bind(slot, got.access_token, now + Math.max(0, life - 5 * MINUTE)).run();
  return got.access_token;
}

/** Sends one message. Returns sent, gone, again, or throws a SourceError when no phone can be reached. */
async function sendOne(ctx, acc, access, token, data, loud) {
  let res;
  try {
    res = await request(ctx, `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(acc.project_id)}/messages:send`, {
      method: 'POST', headers: { authorization: `Bearer ${access}`, 'content-type': 'application/json' },
      body: JSON.stringify({ message: { ...(token.startsWith('topic/') ? { topic: token.slice(6) } : { token }), data, android: { priority: loud ? 'HIGH' : 'NORMAL', ttl: '86400s', collapse_key: loud ? `${data.type}-now` : data.type } } }),
    });
  } catch { return { state: 'again', wait: 0 }; }
  if (res.status === 200) return { state: 'sent' };
  const seconds = Number(res.headers.get('retry-after'));
  const wait = Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : 0;
  let body = null;
  try { body = JSON.parse(res.text); } catch { /* judged by its status */ }
  const code = body?.error?.details?.find((d) => typeof d?.errorCode === 'string')?.errorCode ?? null;
  if (code === 'UNREGISTERED' || (res.status === 404 && code === null)) return { state: 'gone' };
  if (res.status === 401) return { state: 'signin' };
  if (res.status === 403) throw new SourceError('key', 'Firebase refused to send: this phone or key belongs to another project');
  if (res.status === 429 || res.status >= 500) return { state: 'again', wait: Math.max(wait, res.status === 429 ? MINUTE : 0) };
  return { state: 'rejected' };
}

async function deliver(ctx, phones, dataFor, loud) {
  const now = ctx.now(), done = { sent: 0, waiting: 0, gone: 0 };
  if (!phones.length) return done;
  const row = await rowOf(ctx.db, FCM.id), acc = account(ctx.env);
  try {
    let access = await accessToken(ctx, acc), trouble = null;
    for (const p of phones) {
      let r = await sendOne(ctx, acc, access, p.token, dataFor(p), loud);
      if (r.state === 'signin') { // the kept token was withdrawn: sign in afresh, once
        await ctx.db.prepare('DELETE FROM kv WHERE key = ?1').bind(`fcm:${fingerprint(acc.private_key)}`).run();
        access = await accessToken(ctx, acc);
        r = await sendOne(ctx, acc, access, p.token, dataFor(p), loud);
        if (r.state === 'signin') throw new SourceError('key', 'Firebase does not accept this service account');
      }
      if (r.state === 'sent') {
        done.sent++;
        await ctx.db.prepare('UPDATE devices SET pending = MAX(0, pending - ?2), fails = 0, retry_at = 0, last_ok = ?3 WHERE id = ?1').bind(p.id, p.pending, now).run();
      } else if (r.state === 'gone') {
        done.gone++;
        await ctx.db.prepare('DELETE FROM devices WHERE id = ?1 AND token = ?2').bind(p.id, p.token).run();
      } else {
        done.waiting++;
        trouble = r.state === 'rejected' ? 'Firebase did not accept the message for one phone' : 'Firebase is busy; the message will be sent again';
        // 1, 2, 4 ... 60 minutes with jitter, never sooner than Firebase asks.
        const pause = Math.max(r.wait ?? 0, Math.min(60, 2 ** Math.min(p.fails, 6)) * MINUTE * (0.75 + ctx.random() / 2));
        await ctx.db.prepare('UPDATE devices SET fails = fails + 1, retry_at = ?2 WHERE id = ?1').bind(p.id, Math.round(now + pause)).run();
      }
    }
    if (trouble) await noteFailure(ctx, FCM, row, problem(trouble)); else await noteSuccess(ctx, FCM);
  } catch (e) {
    if (!(e instanceof SourceError)) throw e;
    done.waiting += phones.length - done.sent - done.gone;
    await noteFailure(ctx, FCM, row, e);
    await ctx.db.prepare('UPDATE devices SET fails = fails + 1, retry_at = ?1 WHERE pending > 0').bind(now + 5 * MINUTE).run();
  }
  return done;
}

/**
 * Notes that every phone has `count` more events to hear about. Survives a run being cut short.
 * Only `loud` news wakes a phone out of its deepest sleep. Google holds back an app that wakes phones again and again
 * without showing anything, and then the one message that matters would come late too.
 */
export const owe = ({ db, now }, count, loud) => db.batch([
  db.prepare('UPDATE devices SET pending = pending + ?1').bind(count),
  ...(loud ? [db.prepare("INSERT OR REPLACE INTO kv(key, value, expires_at) VALUES ('loud', '1', ?1)").bind(now() + DAY)] : []),
]);

/** Sends what is owed: one message per phone, however many events there are. */
export async function pay(ctx, cursor) {
  if (pushProblem(ctx.env)) return null;
  const row = await rowOf(ctx.db, FCM.id), fp = fingerprint(ctx.env.FCM_SERVICE_ACCOUNT);
  // A refused service account is left alone for six hours, unless a new one was saved.
  if (row.err_kind === 'key' && row.open_until > ctx.now() && row.key_fp === fp) return null;
  if (row.key_fp !== fp) await ctx.db.prepare('UPDATE sources SET key_fp = ?2 WHERE id = ?1').bind(FCM.id, fp).run();
  const { results } = await ctx.db.prepare('SELECT * FROM devices WHERE pending > 0 AND retry_at <= ?1').bind(ctx.now()).all();
  if (!results.length) return null;
  const to = await cursor(), loud = !!await ctx.db.prepare("SELECT 1 FROM kv WHERE key = 'loud' AND expires_at > ?1").bind(ctx.now()).first();
  const done = await deliver(ctx, results, (p) => ({ type: 'events', cursor: to, count: String(p.pending) }), loud);
  if (loud && !done.waiting) await ctx.db.prepare("DELETE FROM kv WHERE key = 'loud'").run();
  return done;
}

/** `token` is given by a phone that is not in the list: it asks for a message to itself. */
export async function sendTest(ctx, id, token = null) {
  const phone = token ? { id, token, fails: 0 } : await ctx.db.prepare('SELECT * FROM devices WHERE id = ?1').bind(id).first();
  return phone && deliver(ctx, [{ ...phone, pending: 0 }], () => ({ type: 'test' }), true);
}
