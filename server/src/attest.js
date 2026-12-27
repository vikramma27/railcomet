// Proof that a phone runs the genuine app. Android's secure hardware signs a certificate about a key it has just made,
// and in it says which app asked, who signed that app, whether the phone is unaltered, and repeats our question.
// Layout: https://source.android.com/docs/security/features/keystore/attestation
// Roots:  https://android.googleapis.com/attestation/root (Google's list; the third one there uses a signature kind
//         Cloudflare cannot check yet, so such a phone comes in as a guest).
import { createHash } from 'node:crypto';

export const APP = 'io.github.vikramma27.railcomet';
/** SHA-256 of the certificate every release of the app is signed with. It is public: anyone can read it off the installer. */
export const SIGNER = '7be865492311274920167962e22bcc3d6af7a689f696b762672d0557362948de';
export const REVOKED = 'https://android.googleapis.com/attestation/status';
/** SHA-256 of the public keys of Google's two roots: RSA since 2016, elliptic curve since February 2026. */
export const ROOTS = new Set(['feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae', '3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec']);

const FACTS = '2b06010401d679020111'; // 1.3.6.1.4.1.11129.2.1.17
const BITS = { '2a8648ce3d030107': ['P-256', 32], '2b81040022': ['P-384', 48] };
const SIGNED = {
  '2a8648ce3d040302': ['EC', 'SHA-256'], '2a8648ce3d040303': ['EC', 'SHA-384'], '2a8648ce3d040304': ['EC', 'SHA-512'],
  '2a864886f70d01010b': ['RSA', 'SHA-256'], '2a864886f70d01010c': ['RSA', 'SHA-384'], '2a864886f70d01010d': ['RSA', 'SHA-512'],
};

class Bad extends Error {}
const must = (ok, why) => { if (!ok) throw new Bad(why); };
const hex = (b) => Buffer.from(b).toString('hex');

/** One DER element: its tag, where it starts, and its content. Lengths are checked against the data. */
function at(buf, pos, end) {
  must(pos < end, 'der');
  const from = pos, first = buf[pos++];
  let tag = first & 31;
  if (tag === 31) {
    tag = 0;
    let b, n = 0;
    do { must(pos < end && n++ < 4, 'der'); b = buf[pos++]; tag = tag * 128 + (b & 127); } while (b & 128);
  }
  must(pos < end, 'der');
  let len = buf[pos++];
  if (len & 128) {
    let n = len & 127;
    must(n > 0 && n < 4 && pos + n <= end, 'der');
    for (len = 0; n > 0; n--) len = len * 256 + buf[pos++];
  }
  must(pos + len <= end, 'der');
  return { cls: first >> 6, tag, from, to: pos + len, body: buf.subarray(pos, pos + len), raw: buf.subarray(from, pos + len) };
}
const inside = (el) => { const out = []; for (let p = 0; p < el.body.length;) { const e = at(el.body, p, el.body.length); out.push(e); p = e.to; } return out; };
const whole = (buf) => { const e = at(buf, 0, buf.length); must(e.to === buf.length, 'der'); return e; };

function certificate(der) {
  const [tbs, alg, sig] = inside(whole(der));
  must(tbs && alg && sig?.tag === 3 && sig.body[0] === 0, 'certificate');
  const parts = inside(tbs), first = parts[0].cls === 2 ? 1 : 0, key = parts[first + 5];
  must(key, 'certificate');
  const list = parts.find((p) => p.cls === 2 && p.tag === 3);
  const extensions = list ? inside(inside(list)[0]).map((e) => { const v = inside(e); return { id: hex(v[0].body), body: v.at(-1).body }; }) : [];
  return { tbs: tbs.raw, alg: hex(inside(alg)[0].body), sig: sig.body.subarray(1), key: key.raw, serial: hex(parts[first].body).replace(/^0+(?=.)/, ''), extensions };
}

/** r and s as two fixed-size numbers, which is how WebCrypto wants them. */
function flat(sig, size) {
  const out = new Uint8Array(size * 2);
  inside(whole(sig)).forEach((n, i) => {
    let v = n.body;
    while (v.length > size && v[0] === 0) v = v.subarray(1);
    must(i < 2 && v.length <= size, 'signature');
    out.set(v, size * (i + 1) - v.length);
  });
  return out;
}
async function signedBy(cert, issuer) {
  const [kind, hash] = SIGNED[cert.alg] ?? [];
  must(kind, 'signature kind');
  if (kind === 'RSA') {
    const key = await crypto.subtle.importKey('spki', issuer.key, { name: 'RSASSA-PKCS1-v1_5', hash }, false, ['verify']);
    return crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, cert.sig, cert.tbs);
  }
  const [curve, size] = BITS[hex(inside(inside(whole(issuer.key))[0])[1]?.body ?? [])] ?? [];
  must(curve, 'curve');
  const key = await crypto.subtle.importKey('spki', issuer.key, { name: 'ECDSA', namedCurve: curve }, false, ['verify']);
  return crypto.subtle.verify({ name: 'ECDSA', hash }, key, flat(cert.sig, size), cert.tbs);
}

/** What the hardware says about the key, the app and the phone. */
export function facts(body) {
  const f = inside(whole(body)), entry = (list, tag) => inside(list).find((e) => e.cls === 2 && e.tag === tag);
  must(f.length >= 8, 'facts');
  const app = entry(f[6], 709), root = entry(f[7], 704);
  const [names, signers] = app ? inside(whole(whole(app.body).body)) : []; // [709], an octet string, and in it the list
  const boot = root ? inside(whole(root.body)) : [];
  return {
    level: f[1].body[0], keyLevel: f[3].body[0], challenge: Buffer.from(f[4].body),
    apps: names ? inside(names).map((n) => Buffer.from(inside(n)[0].body).toString('utf8')) : [],
    signers: signers ? inside(signers).map((s) => hex(s.body)) : [],
    locked: boot[1]?.body[0] === 255, verified: boot[2]?.body[0] === 0,
  };
}

/** `chain`: DER certificates, the phone's own first. Returns null when everything is right, else one word for what is not. */
export async function attested(chain, challenge, { app = APP, signer = SIGNER, roots = ROOTS } = {}) {
  try {
    must(chain.length >= 2 && chain.length <= 8, 'length');
    const certs = chain.map(certificate);
    must(roots.has(createHash('sha256').update(certs.at(-1).key).digest('hex')), 'root');
    // Only the first certificate may speak about a key. Otherwise a genuine key could be used to sign invented facts.
    must(certs.every((c, i) => c.extensions.some((e) => e.id === FACTS) === (i === 0)), 'facts place');
    const f = facts(certs[0].extensions.find((e) => e.id === FACTS).body);
    must(f.challenge.equals(Buffer.from(challenge)), 'challenge');
    must(f.level >= 1 && f.keyLevel >= 1, 'hardware');
    must(f.locked && f.verified, 'altered phone');
    must(f.apps.length === 1 && f.apps[0] === app && f.signers.length === 1 && f.signers[0] === signer, 'app');
    const good = await Promise.all(certs.slice(0, -1).map((c, i) => signedBy(c, certs[i + 1])));
    must(good.every(Boolean), 'signature');
    return { why: null, serials: certs.map((c) => c.serial) };
  } catch (e) {
    return { why: e instanceof Bad ? e.message : 'unreadable', serials: [] };
  }
}
