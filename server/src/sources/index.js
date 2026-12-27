import { indianrailapi } from './indianrailapi.js';
import { irctcdev } from './irctcdev.js';
import { railcore } from './railcore.js';
import { railkit } from './railkit.js';
import { railradar } from './railradar.js';
import { srpress } from './srpress.js';
import { xembed, xposts } from './xposts.js';

export const SOURCES = [srpress, xposts, xembed, railcore, railradar, irctcdev, indianrailapi, railkit];

/** Who is asked, in order. Reasons are in README.md. */
export const ORDER = {
  live: [railcore, railradar],
  board: [railcore, railradar, irctcdev],
  coach: [railcore, railradar],
  // RailCore and RailRadar give PNR and seats to paying customers only.
  pnr: [irctcdev],
  seats: [irctcdev],
  fare: [irctcdev, railcore],
  // For these two, whoever has most left today is asked first; one-off credits come last.
  schedule: [railcore, railradar, irctcdev],
  between: [railcore, railradar, irctcdev],
};
export { indianrailapi, irctcdev, railcore, railkit, railradar, srpress, xembed, xposts };
