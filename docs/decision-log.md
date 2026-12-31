# Decision log

Each entry says what was decided, by whom, and why. "Owner" is the person the app is for.

## Scope

- **The PRD alone is the specification.** (Owner, 27 Dec 2026.) `Railway_Radar_Project_Starter.md` was not used.
- **Name: Railcomet.** (Owner.) No trademark register was checked, because the app is private and not sold.
- **Design: one continuous camera shot** from the state to a seat, on a familiar layout with a search bar, tabs and cards. (Owner approved the working design.)
- **Two independent design reviews before 1.0.4.** (Owner, 27 Dec 2026, mandatory.) Reviewers who had not built the app looked at pictures from the test phones and at the code. Their findings were fixed before the release. The panel now follows the finger, the camera never cuts between pages, and what matters most stands first.
- **Every movement can be switched off.** "Less motion" in the settings, or Android's own switch for animations, shows each picture finished.
- **No test rides.** (Owner.) The app is tested on GitHub's Android phone; problems from real journeys are fixed when reported. Alert delay against official sources, and behaviour on the owner's own phones, are therefore not proven by a test.

## Sources

- **Use all five free railway services in layers.** (Owner, against the PRD's caution about services that repackage NTES, because the app is for one person and not sold.) Each has one account, used within its allowance. Everything from them is marked third-party.
- **RailKit is not used in practice.** Its free plan works only through a sealed package whose terms forbid taking it apart, and that package cannot run on the free server. The slot is kept and says "not set up".
- **IndianRailAPI is only checked for a working key.** It does not publish what its answers look like, and guessing could put a wrong time on the phone.
- **Southern Railway's website is not read automatically** until its Public Relations Office allows it. Requests went to them and to CRIS on 27 Dec 2026. No reply so far. To switch it on after a yes, set `SR_PERMISSION` to `granted` on the server.
- **Posts by Southern Railway and its six divisions on X are read by the server, without any X account.** (Owner, 27 Dec 2026, who named the free projects FxEmbed, allnodes/FxTwitter, peeper and xview for this.) The server asks FxEmbed's public service, FxTwitter, whose makers allow such use. If that fails twice, it tries the page X serves for showing an account on other websites. X's own terms do not allow automatic reading without its permission. This is therefore the owner's decision for one person's use, and two switches turn it off: `SOURCE_XPOSTS = "off"` and `SOURCE_XEMBED = "off"`.
- **No login to X, and no copy of FxEmbed of our own.** Running one needs the sign-in cookies of a real X account, which could get that account locked and would put a password-like secret on a server. peeper asks the same FxTwitter service, allnodes/FxTwitter is an old copy of FxEmbed, and xview cannot list an account's posts.
- **Accounts count by X's own number for them.** A renamed account is still followed, and a copycat with the same name is not. Answers to passengers are left out, and greetings and quizzes wake nobody. @GMSRailway is always read first, in every round. (Owner, 27 Dec 2026: mandatory.)
- **Chennai Metro and one unofficial account were added.** (Owner, 27 Dec 2026, asked for more accounts, also unofficial ones.) 43 accounts were looked at; the reasons are in `x-accounts.md`. Whatever comes from the unofficial one is called "Not confirmed" and never changes what the app says about a train.
- **A post that names your train always reaches you**, in its own words, also when the app cannot read it for certain. The app then makes no claim of its own.
- **The server passes posts on in their own words and the phone reads them.** The rules for reading notices are then in one place, with one set of tests. Posts the phone cannot read with confidence appear under News as they were written, never as an alert.
- **The notification of the X app** stays as a second way in, only if the owner allows it, for when the server's way fails.
- **News** is read by the phone from Google News' public feed and is always marked unconfirmed. It never overrides a notice.
- **No official train times are in the app file, the releases or this repository.** *Trains at a Glance 2026* forbids reproducing its times without written permission.
- **The owner uses those times privately while permission is pending.** (Owner, 27 Dec 2026.) The Railway Board was asked by email the same day. A copy sits on the owner's own server behind its password, and only the owner's phones fetch it. If the answer is no, one command removes it and every phone drops it within a day.
- **A fuller list always goes before the printed one.** The book leaves out small stops, so the app asks a service for the full list when a train is opened and keeps that.
- **No metro times.** The operator's terms forbid copying them and it publishes no open feed. The app lists the lines and stations and links to the operator.
- **Platforms carry how sure they are.** (Owner, 27 Dec 2026, asked for accurate platforms and coach positions.) "Announced" is only what the station's own board names; "expected" and "usual" are called that. The owner is told of a change only when another platform is announced.
- **The coach order is asked from two services.** Nobody publishes an official one. On 27 Dec 2026 they disagreed on which end is in front for one of the trains looked at. So the page says whether they agree, and always that the board on the platform decides.
- **A PNR is asked of Loko first, by the phone itself.** (Owner, 28 Dec 2026, named Loko, RailCore, API.SH, PNRNow and a self-hosted NTES reader.) [Loko](https://loko.devh.in/docs) is free for apps, without a key or a monthly limit. Its rules: a person must be asking, servers stay out, and its name stands beside its data. So the check after the chart, which nobody waits for, still goes to irctc.dev. Its privacy page says a number is kept five minutes at most; its API page says a lookup adds the PNR to background tracking. The app names Loko beside every button that sends it a number.
- **The others do not help with PNR or seats.** RailRadar and RailCore refuse both on the free plan, asked on 28 Dec 2026. PNRNow publishes no free plan. No PNR or seat question was found at API.SH. The NTES reader gets past a captcha, which this project does not do.
- **irctc.dev answers are kept for one day only**, because its terms allow only temporary keeping.

## Privacy and safety

- **IRCTC and DigiLocker sign-in happens only on their own pages.** The app never asks for, sees or stores those passwords.
- **Railcomet does not sign in to IRCTC by itself.** (27 Dec 2026, after reading IRCTC's terms.) They forbid automation and scripting software, framing the site and linking to it without written permission, and IRCTC may close an account for it and release its tickets without a refund. So the app opens no page of IRCTC, runs nothing on one and has no link to it. The owner signs in in their own browser or in IRCTC's app and passes on what they see: by "Add to Railcomet" in the menu over selected words, by copying, or as a PDF. IRCTC's terms allow keeping a record of one's own bookings. Changing this needs IRCTC's written permission.
- **What cannot be told apart in a copied list stays empty.** Nobody outside an account can see how IRCTC lays out its booking history, so the reader is built for unknown layouts. When it is not clear which train or date belongs to which PNR, it leaves the field empty and asks.
- **A ticket without a PNR joins a booking only when train, day and seat agree**, and never with a booking that somebody else passed on. Before, a friend's booking could have taken its place.
- **A deleted ticket leaves only a faint mark behind.** Six characters of a one-way mark, shared by some six hundred PNRs, are enough not to add it again and too few to work out which one it was.
- **One app, not two.** (Owner, 27 Dec 2026.) Versions up to 1.0.2 kept SMS and notification reading in a separate add-on, because Play Protect blocks some downloaded apps that ask for them. The app is for one person and not for the Play Store, so everything is in one app now. If a phone refuses the download, it can be installed with a USB cable.
- **Reading SMS and notifications is off until the owner allows it.** Anything that is not a railway booking or a post by Southern Railway is dropped at once.
- **Booking messages already on the phone are read too.** (Owner, 27 Dec 2026, asked for bookings to come in reliably, whichever app they were made in.) The railway writes after every booking, so its messages know them all. Android is asked only for messages sent under the railway's own names, of the last 130 days. The phone keeps a short mark of each message read and of each deleted ticket, so that neither comes back by itself.
- **The watch list stays on the phone.** The server sends out every event it knows and the phone picks its own.
- **A PNR leaves the phone only when the owner asks to check it.** The server passes it on and forgets it.
- **Push messages carry no facts**, only "come and look".
- **Install and open, nothing else.** (Owner, 27 Dec 2026.) Codes, pairing and a server address to type in are gone. The app knows its server, and the server recognises the genuine app by the phone's own key hardware and by its signing key. Nobody registers. Phones that cannot prove this get in with smaller limits, so that a stranger's program cannot use up the free allowance.
- **The server refuses anyone who is neither the owner nor an installed app.**
- **The free server takes about 300 proved phones and 100 others.** All installs share its free allowance, and nothing may ever cost money. A phone beyond that is told so and works from what it has.
- **The alarm rings after a restart even before the phone's PIN is typed.** For that a time and a number are kept outside the encrypted storage. They say nothing about the journey. A page of its own then fills the screen, because Android cannot open the app yet; its button stops the alarm without the PIN.
- **The app never switches off an alarm by itself**, not even when the ticket or the train is cancelled. It says so and leaves the choice to you.
- **On which day a train started is never guessed.** While it is not certain, the app looks out for both days, and the alarm page shows the date you really board.
- **Phone masts come with the app.** (Owner, 27 Dec 2026.) They are from the Mozilla Location Service's last export, which is public domain, so nobody needs an account elsewhere.
- **The start page asks for every permission in one go**, says what each is for, and accepts a no.
- **Only the railway's own SMS sender names can change a ticket.** A message that somebody passed on can add one, marked as passed on. See `coaches.md`.
- **A seat is drawn only when it is certain.** (Owner, 27 Dec 2026, asked that nothing about seats may go wrong.) Otherwise the app shows the railway's own words and says why nothing is drawn. See `coaches.md`.

- **The square code on the ticket is read first, the printed words second.** (Owner, 28 Dec 2026: both, the more reliable one first.) The code carries the ticket's own data and is either read rightly or not at all. Reading print can mistake a letter, so a detail that does not fit is left empty and never guessed.
- **ZXing-C++ reads the square code, not LiteQR.** (Owner, 30 Dec 2026, asked whether LiteQR is better.) LiteQR's licence forbids copying its code, and it is built on an older version of the ZXing we had. On 396 made-up tickets, damaged like real photos and forwards, LiteQR's way read 160, ours 217 and ZXing-C++ with two more looks 339. None read a wrong text.
- **Free requests are kept for the hours before a journey.** (Owner, 30 Dec 2026.) RailRadar's month begins on the day of signing up, not on the first; the server had it wrong and would have spent the rest too early.
- **Free checks are shown in at most eight plain kinds, all services added up.** (Owner, 30 Dec 2026.) The same service often answers several kinds, so the page says that one check can lower more than one number. The last 1,500 irctc.dev credits are left out of the server's own kind, because they are kept for people.
- **Tesseract instead of Google's ML Kit** for the print: ML Kit sends usage figures to Google, and the PRD allows no analytics. Both readers work on the phone, without internet.
- **The copy in Google Drive** lies in a hidden folder that only Railcomet can open, encrypted before it leaves the phone. Its random key lies beside it, so a Google sign-in is enough on a new phone. That also means that whoever can open the owner's Google account could open the copy. A password of the owner's own closes that door, and then no key is stored. (Owner, 28 Dec 2026: nobody should start from scratch.) Every phone keeps its own copy, so several phones with one account do not write over each other, and bringing back takes all of them.
- **Screenshots of tickets are allowed** unless switched off in Settings. The lock stays either way. (Owner, 28 Dec 2026.)

## Alerts that must not be missed

- **A new special train looks and sounds like nothing else.** (Owner, 27 Dec 2026.) It is sold out within minutes, so it has its own sound, a drawn picture and, for the owner's own routes, the whole locked screen. The sound was made for this app (`design/special-sound.py`), so it needs no licence.
- **The whole screen only for the railway's own word.** An unofficial account can be wrong, and a false full-screen alarm would teach people to ignore the next one.
- **Never at night, never endlessly.** It waits until the quiet hours end, and comes at most three times.
- **Only urgent news wakes a sleeping phone.** Google holds back apps that wake phones without showing anything. Lists of cancelled trains elsewhere in India arrive when the phone wakes up by itself.
- **The server is watched from more than one side.** (Owner, 27 Dec 2026.) GitHub's timer did not start once on the first day. So every phone judges the server too, the server catches up when its own timer stands still, and it notices when GitHub stays away. GitHub's checks do not wait for its timer any more: each one sets off the next after ten minutes, which GitHub lets public repositories do for nothing. No outside watching service is used, because each needs another account. The first version of the catching up passed every test and failed on the real server, which gives work after an answer only 30 seconds. It was found by switching the real timer off, mended, and tried again there.

## Before a journey

The owner asked on 27 December 2026 that the app think ahead: remind, name the right station and say when to leave.

- **The right station is always said together with the wrong one**, because Egmore and Central are what people mix up.
- **The time to leave** is the way, plus something in reserve (a tenth when TomTom measured it, a fifth when it is an estimate, at least 10 minutes), plus the time you want at the station (30 minutes unless you change it), plus 10 minutes when rain is likely.
- **Ways are estimates unless TomTom measured them.** The app's own estimate uses published average speeds for Chennai: 17.7 km/h in the morning rush and 14.6 km/h in the evening ([TomTom Traffic Index](https://www.tomtom.com/traffic-index/city/chennai/), [DT Next](https://www.dtnext.in/news/chennai/taxing-ride-bengaluru-2nd-most-congested-globally-chennai-ranked-32)). Local trains and the metro are worked out from the length of the line, not from a timetable, and are called estimates too.
- **A position leaves the phone only for live traffic, and only after a yes.** It is rounded to about 100 metres and goes through the server to TomTom with nothing else beside it. Nobody keeps it.
- **Live traffic is TomTom's free plan**, the same service the owner's other app uses: no payment card, 20,000 ways a month for both together. Its answers are never stored and its name is shown beside them.
- **Weather is from Open-Meteo**, free for private use, licence CC BY 4.0. The server asks for the station's place, never for yours.
- **Local times are collected by the server and handed out ready made.** (Owner, 28 Dec 2026: nobody should have to set anything up.) RailRadar lists trains between two stations, so the server asks for the ends and the bigger stations of each line, a few lists a day, and the phone works out the stops between. Those times are marked "time worked out". A train that is too quick to stop everywhere is marked "may not stop", because no list says where it stops.
- **RailRadar's terms** allow use in one's own app and forbid resale, bulk redistribution and competing services ([terms](https://railradar.in/terms)). The lists go only to phones with a pass of this server, never into the repository or the installer.
- **Bus routes are from ChennaiGTFS** (April 2026, ODbL). The open suburban timetable of 2025 is out of date and is not shown. The all-India timetable feed has no licence and is older than what the app has, so it is not used.
- **`ntes-client` is not used.** It gets around the encryption and the captcha of the railway's enquiry site. The PRD forbids that, and so do the site's terms.
- **RailOne is only opened**, never shown inside the app or filled in. It took over from UTS on 1 March 2026.
- **Rules without an official page** (three hours for an unreserved ticket, two for a platform ticket, children's fares) are marked as press reports, in the app too.
- **IRCTC sign-in is not stored to fetch bookings.** The PRD forbids it, and IRCTC asks for a captcha each time. Tickets come from the booking SMS, a shared mail or message, a PDF or by hand, and all of them start the same reminders.
- **Chart times** follow the Railway Board's rule for journeys from 30 December 2025: by 20:00 the evening before for trains that start between 05:01 and 14:00, at least ten hours before for all others ([The Hitavada](https://www.thehitavada.com/Encyc/2025/12/27/now-railway-reservation-charts-to-be-ready-one-day-in-advance.html), [Oneindia](https://www.oneindia.com/india/railways-brings-relief-to-passengers-reservation-charts-to-be-released-10-hours-early-7945009.html)).
- **Changing the boarding station** is named only as far as the rule goes: once, until 30 minutes before departure, for confirmed and RAC tickets ([DT Next](https://www.dtnext.in/news/national/railways-allow-boarding-point-change-till-30-mins-before-departure)).

## Building

- **Everything is built and tested on GitHub.** The owner's PC never runs an Android emulator.
- **The app updates itself from its releases on GitHub.** (Owner, 31 Dec 2026.) It reads `update.json` beside the newest installer, not GitHub's programming interface, which allows only 60 questions an hour for everybody behind the same address. Checksum, name, version and signature must fit before Android is asked. Only published releases count, never a push to `main` alone.
- **Android 8 to 16.** The interface is drawn with Compose; the scenes with OpenGL ES 3. A phone that cannot draw them gets a plain background and every feature.
- **The repository is public** so the web page and the installers can be opened by anyone with the link. (Owner, 27 Dec 2026.) The PRD wants it private once the app is complete. That needs a small public repository for the page and the installers, because GitHub Free takes both offline when a repository turns private. The owner decides when.
