import { createHash } from 'node:crypto';

export const sha256 = (s) => createHash('sha256').update(s).digest('hex');
/** Eight characters: enough to notice that a key changed, far too few to work back to it. */
export const fingerprint = (secret) => sha256('railcomet:' + secret).slice(0, 8);
