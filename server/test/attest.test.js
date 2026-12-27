// Real certificate chains, published by Google for testing verifiers: github.com/android/keyattestation (Apache 2.0).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { attested } from '../src/attest.js';

const pem = (name) => readFileSync(new URL(`./fixtures/attest/${name}.pem`, import.meta.url), 'utf8').match(/-----BEGIN CERTIFICATE-----[^-]+/g).map((c) => Buffer.from(c.replace(/-----[A-Z ]+-----|\s/g, ''), 'base64'));
const S = Buffer.from('EDk47kU35Z6O55L2VFBPuDRvxrNG0LvEQV/DOfz8jsE=', 'base64').toString('hex');
const SAMPLES = [
  ['caiman-TEE_EC_RKP', 'ZDY4OGQ3NjMtNjExOC00Y2E2LTk0YjItZTZjZDllZDdlNGU0', { app: 'com.google.android.attestation', signer: S }],
  ['tegu-TEE_EC_2026_ROOT', 'NjQxN2Y5MmMtZGFlZi00Y2MxLTg4MjgtNWJiMzkzMzhmZmQ1', { app: 'com.google.android.attestation', signer: S }],
  ['frankel-TEE_EC_2026', 'MTQ2YWFmMTYtNzgxNC00ZTQ0LWFjZGItZTVkNjUyYTdiNjAy', { app: 'com.google.android.attestation', signer: S }],
  ['sony-xperia10-iii-TEE_EC', 'Pq/k1d0AkN5aQrQytCSBr1zimWNlayWExZpJLeFtAMk=', { app: 'com.android.vending', signer: Buffer.from('8P1sW0EPJcslw7UzRsiXL64w+O50Ed+RBICtay1g24M=', 'base64').toString('hex') }],
];

for (const [name, challenge, want] of SAMPLES) {
  const chain = pem(name), ask = Buffer.from(challenge, 'base64');
  test(`${name}: a real phone's proof is accepted, and nothing near it`, async () => {
    const r = await attested(chain, ask, want);
    assert.equal(r.why, null);
    assert.equal(r.serials.length, chain.length);
    assert.equal((await attested(chain, Buffer.from('another question'), want)).why, 'challenge');
    assert.equal((await attested(chain, ask, { ...want, app: 'io.github.vikramma27.railcomet' })).why, 'app');
    assert.equal((await attested(chain, ask, { ...want, signer: '00'.repeat(32) })).why, 'app');
    assert.equal((await attested(chain, ask)).why, 'app', 'the real settings only take our own app');
    assert.equal((await attested(chain.slice(0, -1), ask, want)).why, 'root');
    assert.equal((await attested(chain, ask, { ...want, roots: new Set() })).why, 'root');
    // One changed bit in what the hardware said, or in its signature.
    for (const at of [Math.floor(chain[0].length / 2), chain[0].length - 5]) {
      const bent = Buffer.from(chain[0]); bent[at] ^= 1;
      assert.notEqual((await attested([bent, ...chain.slice(1)], ask, want)).why, null);
    }
    // A certificate in the middle from another phone.
    const other = pem(name === SAMPLES[0][0] ? SAMPLES[1][0] : SAMPLES[0][0]);
    assert.notEqual((await attested([chain[0], ...other.slice(1)], ask, want)).why, null);
    // The phone's own certificate twice: a key that was proved may not vouch for others.
    assert.equal((await attested([chain[0], ...chain], ask, want)).why, 'facts place');
  });
}

test('an unlocked phone is not proof', async () => {
  assert.equal((await attested(pem('blueline-TEE_EC_NONE'), Buffer.from('challenge'), { app: 'com.google.wireless.android.security.attestationverifier.collector', signer: S })).why, 'altered phone');
});

test('rubbish is refused quietly', async () => {
  for (const chain of [[], [Buffer.alloc(0)], [Buffer.from('x'), Buffer.from('y')], [Buffer.from([0x30, 0x84, 255, 255, 255, 255]), Buffer.from([0x30, 0x80])], Array(9).fill(Buffer.from([0x30, 0]))]) {
    const r = await attested(chain, Buffer.from('x'));
    assert.equal(typeof r.why, 'string'); assert.deepEqual(r.serials, []);
  }
});
