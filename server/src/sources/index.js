import { indianrailapi } from './indianrailapi.js';
import { irctcdev } from './irctcdev.js';
import { railcore } from './railcore.js';
import { railkit } from './railkit.js';
import { railradar } from './railradar.js';
import { openmeteo } from './openmeteo.js';
import { srpress } from './srpress.js';
import { tomtom } from './tomtom.js';
import { xembed, xposts } from './xposts.js';

export const SOURCES = [srpress, xposts, xembed, railcore, railradar, irctcdev, indianrailapi, railkit, tomtom, openmeteo];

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
  sky: [openmeteo],
  schedule: [railcore, railradar, irctcdev],
  between: [railcore, railradar, irctcdev],
};
export { indianrailapi, irctcdev, openmeteo, railcore, railkit, railradar, srpress, tomtom, xembed, xposts };
