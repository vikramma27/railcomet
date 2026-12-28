// The one shape every answer has. See docs/contracts.md section 3.
import { ist } from './time.js';

const STATUS = {
  quota: 429, down: 503, not_found: 404, not_configured: 501, bad_data: 502, bad_request: 400,
};
const HEADERS = {
  'content-type': 'application/json; charset=utf-8',
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
};

/** A failure the phone may see. `message` is always our own wording. */
export class Fail extends Error {
  constructor(error, message, status) {
    super(error);
    this.error = error;
    this.say = message;
    this.status = status ?? STATUS[error];
  }
}

export const send = (status, body) =>
  new Response(typeof body === 'string' ? body : JSON.stringify(body), { status, headers: HEADERS });

/** What a phone is told about who said something. */
export const sourceOf = (s) => s && { id: s.id, name: s.name, label: s.label };

export const success = (now, data, from = null, fetchedAt = now) =>
  send(200, {
    ok: true, serverTime: ist(now),
    source: sourceOf(from),
    fetchedAt: ist(fetchedAt), data,
  });

export const failure = (now, f) =>
  send(f.status, { ok: false, serverTime: ist(now), error: f.error, message: f.say });

/** 401 says nothing at all beyond the time. */
export const refused = (now) => send(401, { ok: false, serverTime: ist(now) });
