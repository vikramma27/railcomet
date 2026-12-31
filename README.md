# Railcomet

A personal Android app that warns its owner about train cancellations, delays, changes and new special trains in Chennai and Tamil Nadu.

**Unofficial.** Railcomet is not affiliated with Indian Railways, CRIS, IRCTC or Southern Railway.

- Every fact shows its source and how old it is. Silence from a source never means "on time".
- No accounts, analytics or advertising. Tickets, ID copies and the watchlist stay encrypted on the phone.
- It thinks ahead of every ticket: the right station, when to leave, what to take, and what to do when the train is late, cancelled or missed.
- Install it and open it. The app finds its server by itself; nobody sets anything up.
- It updates itself from the releases here, from 1.0.10 on. Every file is checked, tickets and settings stay, and it never installs during a journey.
- It shows how many free checks are left for each kind of question, and when they refill.
- API keys live only as secrets on the owner's own server, never in this repository or the APK.
- Everything runs on free plans with no billable account.

| Folder | What it holds |
|---|---|
| `core` | Notice parser, alert engine, journey tracker and alarm rules, in plain Kotlin |
| `app` | The Android app, in Jetpack Compose with OpenGL ES scenes. If allowed, it also reads booking SMS and railway posts on the phone |
| `server` | Cloudflare Worker that watches the sources and sends push messages |
| `data` | Scripts that build the offline station, track and city line files, and a private timetable file that stays off GitHub |
| `design` | The approved working design |
| `site` | Landing page |
| `docs` | Contracts, setup guide, maintenance guide and decision log |

**[Website](https://vikramma27.github.io/railcomet/)** · **[Download](https://github.com/vikramma27/railcomet/releases/latest)** · [Setup guide](docs/setup.md) · [Maintenance guide](docs/maintenance.md) · [Every feature and its test](docs/features.md) · [Edge cases and tests](docs/edge-cases.md) · [Decision log](docs/decision-log.md) · [Data credits](docs/credits.md)
