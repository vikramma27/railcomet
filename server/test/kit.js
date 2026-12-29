// The pretend world the tests run in: a real SQLite database behind D1's interface, a pretend
// internet that records every request, a clock and a dice.
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { server } from '../src/index.js';

const here = (p) => new URL(p, import.meta.url);
export const fixture = (name) => structuredClone(JSON.parse(readFileSync(here(`./fixtures/${name}.json`), 'utf8')).body);
export const about = (name) => JSON.parse(readFileSync(here(`./fixtures/${name}.json`), 'utf8')).about;
export const page = () => readFileSync(here('./fixtures/sr-press.html'), 'utf8');

export class FakeD1 {
  constructor() {
    this.sql = new DatabaseSync(':memory:');
    this.sql.exec(readFileSync(here('../schema.sql'), 'utf8'));
    this.written = [];   // every value ever bound to a statement
    this.queries = 0;
  }
  prepare(text) {
    const db = this, make = (args) => ({
      bind: (...a) => {
        for (const v of a) if (v === undefined) throw new Error('D1_TYPE_ERROR: undefined');
        return make(a);
      },
      run_() { db.queries++; db.written.push(...args.map(String)); return db.sql.prepare(text).all(...args); },
      async all() { return { success: true, results: this.run_(), meta: {} }; },
      async run() { return this.all(); },
      async first(col) { const r = this.run_()[0] ?? null; return col && r ? r[col] : r; },
    });
    return make([]);
  }
  async batch(list) {
    this.sql.exec('BEGIN');
    try {
      const out = list.map((s) => ({ success: true, results: s.run_(), meta: {} }));
      this.sql.exec('COMMIT');
      return out;
    } catch (e) { this.sql.exec('ROLLBACK'); throw e; }
  }
  all(q, ...a) { return this.sql.prepare(q).all(...a); }
  one(q, ...a) { return this.sql.prepare(q).get(...a); }
}

export const TOKEN = 'test-app-token-that-is-long-enough';
export const T0 = Date.parse('2026-12-27T10:00:00+05:30');

export const json = (body, status = 200, headers = {}) => () => new Response(JSON.stringify(body), { status, headers });
export const html = (status = 200) => () => new Response('<!DOCTYPE html><html><body>Just a moment</body></html>', { status, headers: { 'content-type': 'text/html' } });
export const slow = () => () => { throw new DOMException('timed out', 'TimeoutError'); };
export const dead = () => () => { throw new TypeError('fetch failed for https://secret.example/1234567890'); };

/** replies: [[text in the address, maker]]; the first match answers. A maker may be a list, used in turn. */
export function world({ env = {}, replies = [], at = T0, within } = {}) {
  const w = { db: new FakeD1(), calls: [], replies: [...replies], time: at, random: 0.5 };
  w.env = { DB: w.db, APP_TOKEN: TOKEN, SR_PERMISSION: 'no', SOURCE_XPOSTS: 'off', SOURCE_XEMBED: 'off', ...env };
  w.fetch = async (url, options = {}) => {
    const call = { url: String(url), method: options.method ?? 'GET', headers: options.headers ?? {}, body: options.body ?? null, options };
    w.calls.push(call);
    const hit = w.replies.find(([part]) => call.url.includes(part));
    if (!hit) throw new Error('no reply prepared');
    const maker = Array.isArray(hit[1]) ? (hit[1].length > 1 ? hit[1].shift() : hit[1][0]) : hit[1];
    return maker(call);
  };
  const app = server({ now: () => w.time, random: () => w.random, fetch: w.fetch, within });
  // `after` collects what the server still does once its answer has left, as Cloudflare would let it.
  w.ask = async (path, { method = 'GET', body, token = TOKEN, headers = {}, after = null } = {}) => {
    const res = await app.fetch(new Request('https://railcomet.test' + path, {
      method, headers: { ...(token === null ? {} : { authorization: `Bearer ${token}` }), ...headers },
      body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
    }), w.env, after ? { waitUntil: (p) => after.push(p) } : undefined);
    const plain = res.headers.get('content-type')?.startsWith('application/json') !== false;
    return { status: res.status, headers: res.headers, json: plain ? await res.json() : null, bytes: plain ? null : new Uint8Array(await res.arrayBuffer()) };
  };
  w.cron = (cron) => app.scheduled({ cron, scheduledTime: w.time }, w.env);
  w.to = (part) => w.calls.filter((c) => c.url.includes(part));
  w.source = (id) => w.db.one('SELECT * FROM sources WHERE id = ?', id);
  w.health = async (id) => (await w.ask('/v1/health')).json.data.sources.find((s) => s.id === id);
  w.events = async (since = 0) => (await w.ask(`/v1/events?since=${since}`)).json.data.events;
  return w;
}
export const KEYS = { RAILRADAR_KEY: 'rr-key-1', RAILCORE_KEY: 'rc-key-1', IRCTCDEV_KEY: 'ir-key-1', INDIANRAILAPI_KEY: 'ira-key-1', TOMTOM_KEY: 'tt-key-1' };

/** One row of irctc.dev's cancelled list. */
export const row = (trainNumber, { part = null, date = '27-12-2026', name = 'TEST EXP' } = {}) => ({
  trainNumber, trainName: name, source: 'A', destination: 'B', trainType: 'EXPRESS', isPartial: Boolean(part),
  cancellationType: part ? 'PARTIALLY_CANCELLED' : 'CANCELLED', cancelledFromStation: part?.[0] ?? null, cancelledToStation: part?.[1] ?? null,
  startDate: date, railwayTimestamp: '2026-12-27T04:00:00.000000',
});
let syncs = 0;
/** A whole cancelled list. Its time of syncing always differs, as it would in life. */
export const list = (trains, { archived = false, date = '2026-12-27', total = trains.length } = {}) => ({
  success: true, date: date.split('-').reverse().join('-'), dateISO: date, total, fullyCancelledCount: 0, partiallyCancelledCount: 0, trains,
  syncedAt: new Date(Date.UTC(2026, 11, 27, 4, 0, syncs++)).toISOString(), isArchivedFallback: archived,
});

/** A throwaway Firebase service account, made afresh for each run of the tests. */
export async function serviceAccount(project = 'demo-project') {
  const pair = await crypto.subtle.generateKey({ name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' }, true, ['sign', 'verify']);
  const der = Buffer.from(await crypto.subtle.exportKey('pkcs8', pair.privateKey)).toString('base64');
  const private_key = `-----BEGIN PRIVATE KEY-----\n${der.match(/.{1,64}/g).join('\n')}\n-----END PRIVATE KEY-----\n`;
  return { publicKey: pair.publicKey, json: JSON.stringify({ type: 'service_account', project_id: project, client_email: 'push@demo-project.iam.gserviceaccount.com', private_key }) };
}
export const google = (life = 3600) => ['oauth2.googleapis.com', json({ access_token: 'ya29.access', expires_in: life, token_type: 'Bearer' })];
export const phone = (w, n = 1) => w.ask('/v1/devices', { method: 'POST', body: { id: `phone-000${n}`, token: `push-token-of-phone-${n}-xyz` } });
