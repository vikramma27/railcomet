# Railcomet server

A small Cloudflare Worker that watches rail sources and wakes your phones when something changes.
It uses only parts of Cloudflare's **Free** plan. When a free limit is reached, Cloudflare stops
answering for the day; it does not charge. Do not add a payment card or upgrade the plan for this.

What it never keeps: PNRs, tickets, or your list of trains. PNR questions pass through and are forgotten.

## Put it online (Windows PowerShell)

You need Node.js 24 or newer (`node --version` shows it). Type these one at a time.

1. Go to the folder and fetch the one tool it needs:

   ```powershell
   cd server
   npm ci
   ```

2. Sign in. Your browser opens; press **Allow**:

   ```powershell
   npx wrangler login
   ```

3. Make the database:

   ```powershell
   npx wrangler d1 create railcomet
   ```

   It prints a line like `database_id = "1a2b..."`. Open `wrangler.toml`, and put that id in place of
   `00000000-0000-0000-0000-000000000000`. If it offers to change the file for you, answer no.
   The id is not a secret.

4. Make its tables (safe to repeat):

   ```powershell
   npx wrangler d1 execute railcomet --remote --file=schema.sql
   ```

5. Put the Worker online:

   ```powershell
   npx wrangler deploy
   ```

   It prints the address, like `https://railcomet.<your name>.workers.dev`. Until step 6 is done, it refuses everybody.

6. Save the secrets. Each command asks for the value; paste it and press Enter. Nothing is shown while you paste.
   Skip any you do not have: that source says "not configured" and the rest works.

   ```powershell
   npx wrangler secret put APP_TOKEN
   npx wrangler secret put RAILRADAR_KEY
   npx wrangler secret put RAILCORE_KEY
   npx wrangler secret put IRCTCDEV_KEY
   npx wrangler secret put INDIANRAILAPI_KEY
   ```

   `APP_TOKEN` is a long password you make up. Only your PC uses it; the phones get their own passes by themselves, which are
   sealed with it. This makes one and copies it:

   ```powershell
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); -join ($b | ForEach-Object { $_.ToString('x2') }) | Set-Clipboard
   ```

   The two Firebase ones are JSON, so send them from their files, then delete the files:

   ```powershell
   Get-Content -Raw "$HOME\Downloads\service-account.json" | npx wrangler secret put FCM_SERVICE_ACCOUNT
   Get-Content -Raw "$HOME\Downloads\firebase-client.json" | npx wrangler secret put FIREBASE_CLIENT
   ```

   `firebase-client.json` looks like `{"projectId":"...","senderId":"...","appId":"...","apiKey":"..."}`.
   Both must come from the same Firebase project.

   **RailKit needs no key.** Its free plan works only through a sealed Node.js package that cannot be used here.

7. Check it (type your own address):

   ```powershell
   $t = Read-Host "APP_TOKEN"
   $h = Invoke-RestMethod "https://railcomet.<your name>.workers.dev/v1/health" -Headers @{ Authorization = "Bearer $t" }
   $h.data.sources | Format-Table name, state, message -Wrap
   ```

   | State | Meaning |
   |---|---|
   | ok | Working |
   | stale | Nothing yet, or silent for longer than it should be |
   | down | Failing; it is tried again by itself |
   | quota | The free requests are used up; `quota.resetAt` says until when |
   | not_configured | No key, or not allowed yet |
   | needs_attention | The key was refused or has expired: see "Change a key" |
   | off | You switched it off |

If your Cloudflare account has other Workers, they are not affected. This one uses three of the five
timers a free account may have.

## Everyday changes

**Switch a source off.** In `wrangler.toml` change its line, for example `SOURCE_RAILRADAR = "off"`, then `npx wrangler deploy`.

**Change a key.** Make the new key on the service's site, then run its `npx wrangler secret put ...` line again.
It works at once, and the old key's errors are forgotten. Then delete the old key on the site.
After changing `APP_TOKEN`, every phone fetches a new pass by itself the next time it asks.
The server then knows them under new names, so empty the table `installs` first and move `OWNER_UNTIL` a few weeks ahead, or your own phones
count as strangers: `npx wrangler d1 execute railcomet --remote --command "DELETE FROM installs"`.

**Phones.** Nobody registers. An installed app joins at its first start (`docs/contracts.md`, "Getting in"). The first five phones that prove
they run the real app until `OWNER_UNTIL` in `wrangler.toml` count as yours and may fetch the private timetable. The server takes about 300
proved phones and 100 others that were active within 14 days, because the free database allows 100,000 changes a day. To switch one phone
off, find it in the table `installs` and set its `kind` to `off`:

```powershell
npx wrangler d1 execute railcomet --remote --command "SELECT id, kind, made_day, day_used FROM installs ORDER BY seen_at DESC LIMIT 20"
```

**Is it up?** `/v1/up` answers everybody. GitHub asks it about every ten minutes and opens an issue when something stays down. Phones judge the server too, by `looked` and `posts` in `/v1/events`. If Cloudflare's timer stands still, whoever asks next sets off the round that is due, one job at a time.

**The free month starts on another day.** Set `RAILRADAR_MONTH_START` or `RAILCORE_MONTH_START` to that day of the month and deploy.

**Make irctc.dev last longer.** It gave 10,000 credits once. Looking every 15 minutes uses about 73 a day, so roughly
four months. `CANCELLED_EVERY = "30"` or `"60"` makes that about eight or sixteen. The last 1,500 credits are kept
for your own questions.

**Railway posts.** They need no key and no X account. `SOURCE_XPOSTS = "off"` and `SOURCE_XEMBED = "off"` stop them. X's page usually refuses Cloudflare's
shared addresses, so "asked too often" beside the backup is normal. The accounts are listed in `src/sources/xposts.js`.

**Southern Railway says yes.** Set `SR_PERMISSION = "granted"` and deploy. Before that, not one request goes to their site.
The part that reads their page was written without seeing it, so look at the source in `/v1/health` the same day.

## Who is asked for what

| Question | Order |
|---|---|
| Cancelled trains | irctc.dev every 15 minutes, 04:00 to 22:00; RailRadar 8 times a day, also for diverted and re-timed trains |
| Railway posts on X | FxTwitter: @GMSRailway and @TNRailinfo (unofficial) every 5 minutes, each division and the Chennai Metro every 15. One that got no answer is asked again five minutes later. X's own page if it fails |
| Live | RailCore, RailRadar |
| Station board | RailCore, RailRadar, irctc.dev |
| Coach order | RailCore, RailRadar |
| PNR | irctc.dev |
| Seats | irctc.dev |
| Fare | irctc.dev, RailCore |
| Timetable, trains between stations | whichever has most requests left today; irctc.dev last |

For live, station board and coach order the second goes first while it has more than twice as much left today as the first.

A train is called "restored" only when it is missing from two complete lists, one after the other, and no other source
still lists it. An empty, partial, old or failed list proves nothing. Old lists count as "unconfirmed" only.

Have one account with each service, for your own use only. Do not make a second one to get more requests.

## For developers

`npm test` runs everything against a pretend internet; it needs no keys and makes no requests. `npm run cpu` estimates processor time.
`npx wrangler dev` runs it on this computer with the values in `.dev.vars` (copy `.dev.vars.example`; git ignores it).
`src/sources/` has one file per source, `src/events.js` decides what is news, `src/quota.js` keeps the allowances.
`test/fixtures/` says for every example which page it came from and how sure its shape is.
