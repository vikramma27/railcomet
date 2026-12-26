# Decision log

Each entry says what was decided, by whom, and why. "Owner" is the person the app is for.

## Scope

- **The PRD alone is the specification.** (Owner, 27 Dec 2026.) `Railway_Radar_Project_Starter.md` was not used.
- **Name: Railcomet.** (Owner.) No trademark register was checked, because the app is private and not sold.
- **Design: one continuous camera shot** from the state to a seat, on a familiar layout with a search bar, tabs and cards. (Owner approved the working design.)
- **No test rides.** (Owner.) The app is tested on GitHub's Android phone; problems from real journeys are fixed when reported. Alert delay against official sources, and behaviour on the three real phones, are therefore not proven by a test.

## Sources

- **Use all five free railway services in layers.** (Owner, against the PRD's caution about services that repackage NTES, because the app is for one person and not sold.) Each has one account, used within its allowance. Everything from them is marked third-party.
- **RailKit is not used in practice.** Its free plan works only through a sealed package whose terms forbid taking it apart, and that package cannot run on the free server. The slot is kept and says "not set up".
- **IndianRailAPI is only checked for a working key.** It does not publish what its answers look like, and guessing could put a wrong time on the phone.
- **Southern Railway's website is not read automatically** until its Public Relations Office allows it. A request was sent on 27 Dec 2026 to cpro@sr.railnet.gov.in; one to CRIS went to pravah@cris.org.in. No reply so far. To switch it on after a yes, set `SR_PERMISSION` to `granted` on the server.
- **Posts by @GMSRailway** are read only from the notification the X app itself shows on the phone, by the optional add-on. X's website and paid interface are not used.
- **News** is read by the phone from Google News' public feed and is always marked unconfirmed. It never overrides a notice.
- **No official train times are in the app or this repository.** *Trains at a Glance 2026* forbids reproducing its times without written permission. Times are asked for from the services above when needed and kept on the phone. The owner can add a file of their own on the phone.
- **No metro times.** The operator's terms forbid copying them and it publishes no open feed. The app lists the lines and stations and links to the operator.
- **irctc.dev answers are kept for one day only**, because its terms allow only temporary keeping.

## Privacy and safety

- **IRCTC and DigiLocker sign-in happens only on their own pages.** The app never asks for, sees or stores those passwords. Bookings come in by share, PDF, SMS (add-on) or by hand.
- **SMS reading is in a separate add-on**, because Android's protection in India often blocks a downloaded app that asks for SMS or notification access. The add-on has no internet permission.
- **The watch list stays on the phone.** The server sends out every event it knows and the phone picks its own.
- **A PNR leaves the phone only when the owner asks to check it.** The server passes it on and forgets it.
- **Push messages carry no facts**, only "come and look".
- **The server refuses anyone without the owner's token** and holds at most five phones.

## Building

- **Everything is built and tested on GitHub.** The owner's PC never runs an Android emulator.
- **Android 8 to 16.** The interface is drawn with Compose; the scenes with OpenGL ES 3. A phone that cannot draw them gets a plain background and every feature.
- **The repository is public** so the web page and the installers can be opened by anyone with the link. (Owner, 27 Dec 2026.) The PRD wants it private once the app is complete. That needs a small public repository for the page and the installers, because GitHub Free takes both offline when a repository turns private. The owner decides when.
