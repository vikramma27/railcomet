# Looking after Railcomet

Most of it runs by itself. This page says what to do when something changes.

## What it costs

| Part | Plan | Cost |
|---|---|---|
| Server | Cloudflare Workers Free: 100,000 requests a day | ₹0 |
| Database | Cloudflare D1 Free | ₹0 |
| Push messages | Firebase Cloud Messaging, Spark plan | ₹0 |
| Live train facts | Free allowances of RailRadar, RailCore, irctc.dev and IndianRailAPI; Loko for a PNR, without a key | ₹0 |
| Railway posts on X | FxTwitter's free public service, no account | ₹0 |
| Code, tests, installers, web page | GitHub Free | ₹0 |
| Live traffic (optional) | TomTom, free plan without a card | ₹0 |
| Weather at the station | Open-Meteo, free for private use | ₹0 |
| Map, stations, typeface | Open licences | ₹0 |
| **Total** | | **₹0** |

No payment card is on any of these accounts. When an allowance ends, the service stops answering; it does not charge.

## When something looks wrong

Open **More**, **Where the facts come from** in the app. Each source shows its state.

| The app says | What it means | What to do |
|---|---|---|
| Used up | The free allowance is finished | Nothing. It starts again by itself. irctc.dev is different: see below |
| Needs you | The service rejected your key | Make a new key on that service's site and save it (next section) |
| Not answering | The service is down or its answers changed shape | Wait a day. If it stays, the code needs a change |
| Railway posts: not answering | FxTwitter often fails for a few minutes. The server keeps trying and catches up | Nothing. If it lasts days, use the X app's notifications as in the setup guide |
| No word from the server | The phone cannot reach the server | Check the internet, then <https://www.cloudflarestatus.com> |

### The server needs a look

Four things keep watch, and each works without the others:

1. **The server itself.** Should Cloudflare's timer stand still, the next phone that asks sets off what is due.
2. **Every phone.** Without an answer for half an hour, though the internet works, it says "Alerts are held up", and later that they run again.
3. **GitHub**, as described below. Its own timer started nothing on the first day, so each look sets off the next one ten minutes later. The timer and every push to `main` start the row again, should it ever break.
4. **The watch on the watch.** If GitHub has not asked for three hours, "Watch on GitHub" under **More**, **Where the facts come from** turns red on your own phones.

To hear the alarm for yourself: on GitHub open **Actions**, **Uptime**, **Run workflow**, tick "Pretend", and run it. An issue and a mail arrive. Run it once more without the tick, and the issue closes.

GitHub asks the server every ten minutes whether it is working (`.github/workflows/uptime.yml`). It asks three times before it calls anything down. Then it opens an issue with the title "The server needs a look", and GitHub sends you a mail. The issue closes by itself when everything works again. The website shows the same state above its three steps.

| The issue names | What it means | What to do |
|---|---|---|
| clock | The server's own timer has not run for a quarter of an hour | Look at <https://www.cloudflarestatus.com>. If all is well there, deploy again: `npx wrangler deploy` in `server` |
| posts | No answer about @GMSRailway for two hours | Usually passes by itself. If it lasts a day, FxTwitter has changed or closed |
| cancelled | The list of cancelled trains is three hours old | Look at irctc.dev under "Things that run out" |
| push | Google does not take messages any more | Check the Firebase key, then save it again as below |
| no part at all | The server does not answer | Free plans stop at 100,000 requests a day and start again at 05:30 IST |

If the server ever has to move to another address, change `site/server.json`. Every installed app reads it when the old address stops answering, and connects to the new one by itself.

When this repository is made private, move the watch and the website to the small public one first. In a private repository GitHub offers no free waiting time, so the looks there stop by themselves instead of chasing each other.

To stop the watch on purpose: **Actions**, **Uptime**, the three dots, **Disable workflow**. To start it again: enable it there and press **Run workflow** once.

### Saving a new key

On the PC:

```powershell
powershell -ExecutionPolicy Bypass -File "setup\set-keys.ps1"
```

Paste keys only into that window. It keeps them encrypted, and only your Windows account can open them. Then send them to your server:

```powershell
powershell -ExecutionPolicy Bypass -File "setup\push-keys.ps1"
```

### Live traffic

The app works out when to leave by itself. With a TomTom key on the server it uses measured traffic instead, for whoever allows it:

```powershell
powershell -ExecutionPolicy Bypass -File "setup\add-traffic.ps1"
```

The key of Nearly There works here too. TomTom's free plan counts 20,000 ways a month for one key, and Railcomet's server stops at 10,000. To switch it off, set `SOURCE_TOMTOM = "off"` in `server/wrangler.toml` and deploy.

### Things that run out

- **irctc.dev** gave 10,000 credits once, not every month. At one check every 15 minutes in the daytime the automatic checks use them for about three months. After that, country-wide cancellation lists come only from RailRadar, about 8 times a day. The last 1,500 credits are kept for seat questions, and for a PNR when Loko does not answer, because no other free service has seats. When those are gone too, seats are no longer shown; a PNR is still asked of Loko.
- **Loko** has no monthly limit. It answers phones, not servers, and only while somebody is looking. It wants its name on every page with its data. If it ever blocks the app, irctc.dev is asked instead.
- **IndianRailAPI** showed "Valid until 12/27/2026". The server checks the key once a day and tells you if it stops.
- **RailRadar and RailCore** give 500 checks a month each.

## Publishing a new version

1. Change the code and push it. GitHub runs **Build and test**, which includes the tests on a phone.
2. When it is green, open the **Actions** tab, choose **Release**, then **Run workflow**, and say in a sentence what changed. The app shows these words as "What is new"; the second field is for Tamil.
3. It signs the installer, opens it once on GitHub's test phone and puts it on the Releases page. The website's button finds the newest one by itself, and so does every phone with 1.0.10 or newer: `update.json`, beside the installer, tells the app about it. A push to `main` alone publishes nothing.
4. A version cannot be taken back from phones that have it. If one is bad, publish a repaired one with the next number.

Android accepts an update only if it has the same signature. The signing key is in GitHub's encrypted secrets, and your own copy is in `setup\signing-backup`. **Copy that folder to a USB stick.** If both are lost, nobody can update the app; you would have to uninstall it and start again from your backup file.

## Android's rule on unknown developers

Google will ask that every Android app comes from a verified developer. It started in four countries on 30 September 2026 and is planned worldwide in 2027; no date for India was named by 27 December 2026. [Google's page](https://developer.android.com/developer-verification) offers a free account for hobbyists, for up to 50 devices, without an ID. When a phone starts to refuse updates for this reason, make that account and register the app's name, `io.github.vikramma27.railcomet`.

## If this repository becomes private

Phones fetch new versions from `github.com/vikramma27/railcomet/releases`, without a name or a pass. In a private repository that address is closed to them, and they would never hear of a new version again. So give the *code* another name (such as `railcomet-code`) before making it private, and keep a small public repository called `railcomet` with the page and the releases.

## Timetables

- The app keeps the timetable of every train you look up, and by itself learns the trains on the routes you watch. It asks again after a month.
- On public holidays local times may be wrong, and the app says so.
- For the trial week, run `powershell -ExecutionPolicy Bypass -File "setup\trial.ps1"` on the PC once a day. It makes a page of the collected notices to compare with the railways' own page.
- The printed timetable is on your server, and the phones fetch it by themselves. After a new edition, build the file as [data/README.md](../data/README.md) says and run `powershell -ExecutionPolicy Bypass -File "setup\timetable.ps1"`. With `-Remove` it is taken off, and each phone drops it within a day.

- The local timetable refreshes itself on the server, and each phone asks for it once a day.

## Google sign-in for the copy in Drive

Free, no card. **Done on 29 December 2026** in the owner's Google Cloud project `Railcomet`, the one the notifications use too. To set it up again:

1. Open **console.cloud.google.com** and make a project named `Railcomet`. If Google offers a paid trial, skip it.
2. Search for **Google Drive API** and switch it on.
3. In **Google Auth Platform** fill in the app name and your email, and choose **External**.
4. Under **Data access** add only `https://www.googleapis.com/auth/drive.appdata`.
5. Under **Clients** make one of type **Android**: package `io.github.vikramma27.railcomet`, SHA-1 `CD:8F:B3:B2:3E:3B:59:A6:F9:9D:CB:F1:5F:DC:89:07:BC:05:3F:E3`.
6. Under **Branding** enter the website and its [privacy page](https://vikramma27.github.io/railcomet/privacy.html), and the website's domain as an authorized domain. Without them Google refuses the next step.
7. Under **Audience** choose **Publish app**. While it says "Testing", only people on a list can sign in.

Nothing has to be changed in the app, and there is no secret key. If it is ever switched off, the app says so and offers the backup file. When the app starts to send anything new anywhere, the privacy page has to say so.

## If you want to stop

1. In the app: **More**, **Your server**, **Disconnect this phone**. Then uninstall it.
2. In Cloudflare: delete the Worker and the database named `railcomet`. Leave every other Worker there alone; it has nothing to do with this.
3. In Firebase: delete the project named Railcomet.
4. Delete your keys on each service's site.
