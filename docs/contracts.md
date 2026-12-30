# Contracts

The app, the server and the data scripts agree on these formats. Change them here first.

All times of day are Indian Standard Time. Instants are ISO 8601 with an offset (`2026-12-27T17:42:00+05:30`). Dates are `YYYY-MM-DD`. Unknown values are `null`; nothing is guessed.

## 1. Offline data (`app/src/main/assets/rail/`)

`trains.json` is never committed or put in the installer: the official timetable forbids reproducing its timings. The owner's private copy is on their server (`/v1/timetable`). The app also works without it, using `/v1/schedule` and `/v1/between` and keeping the answers on the phone.

`stations.json`: array of
```json
{"code":"MS","name":"Chennai Egmore","ta":"சென்னை எழும்பூர்","lat":13.0783,"lon":80.2609,"state":"TN","src":"osm"}
```
`ta` is null when the source has no Tamil name. Coordinates come only from a source, never from guesswork.

`trains.json`: array of
```json
{"no":"12635","name":"Vaigai Express","type":"SF","days":"1111111","classes":["2S","CC"],
 "validFrom":"2026-01-01","validTo":null,"src":"tag2026:7",
 "stops":[{"c":"MS","a":null,"d":825,"km":0},{"c":"TBM","a":848,"d":850,"km":25}]}
```
- `days`: seven characters, Monday first, for the day the train leaves its first station. `null` if the source does not say.
- `a` and `d`: minutes after midnight of the starting day, so 01:20 on the second day is 1520. A stop with only one printed time keeps the other as `null`.
- `km`: distance from the first stop, or `null`.
- `type`: `SF`, `EXP`, `VB`, `TEJ`, `RAJ`, `DUR`, `GR`, `JS`, `HUM`, `PAS`, `SUB`, `MEMU` or `OTH`.
- `src` names the source and the table or page.

`lines.json`: the rail network for the map and for offline tracking.
```json
{"nodes":{"MS":[13.0783,80.2609]},
 "edges":[{"a":"MS","b":"TBM","km":24.6,"via":["MS","MKK","TBM"],"pts":[[13.0783,80.2609],[13.05,80.24]]}]}
```
`edges` join neighbouring stations or junctions, `pts` follow the real track and are simplified to about 60 m.

`suburban.json` and `metro.json`:
```json
{"lines":[{"id":"south","name":"Chennai Beach to Chengalpattu","stations":["MSB","MSF"],"src":"..."}],
 "services":[{"no":"40001","line":"south","days":"weekday","validFrom":"2026-11-01","validTo":null,"stops":[{"c":"MSB","t":235}]}],
 "frequency":[{"line":"blue","days":"weekday","from":300,"to":1380,"everyMin":6}],
 "note":"what is missing and why"}
```
`metro.json` also has `stations`, in the shape of `stations.json`. Codes that start with `CM-` or `OSM` are made up for this app and are never sent to a railway service.

`facilities.json`: `{"<code>":{"platforms":3,"over":true,"under":true,"lift":true,"escalator":true,"toilets":true,"water":true,"parking":true,"metro":"CM-..","bus":["name"]}}`. Only what the map shows; a missing entry means "not known", never "not there".

`bus.json`: `{"date":"2026-04","stops":["name|lat|lon"],"routes":[[name, "stop numbers", ...]]}`, built by `data/build_city.py`, which explains the figures of a route.

`meta.json`: for every file its sources, licence, credit line, the date fetched, the date it applies from, record counts and known gaps. The app shows this under "Where the facts come from".

## 2. Events (server to app, and parser output)

```json
{"id":"sha256 of source, train, kind and dates","kind":"cancelled","trainNo":"12657","trainName":"Bengaluru Mail",
 "dates":["2027-01-31"],"from":null,"to":null,"skips":[],"delayMin":null,"newTime":null,
 "text":"short plain sentence","original":"the source's own words",
 "source":{"id":"sr-press","name":"Southern Railway","label":"official","url":"https://..."},
 "publishedAt":null,"fetchedAt":"2026-12-27T17:40:00+05:30","replaces":null,"parsed":true}
```
- `kind`: `cancelled`, `partly_cancelled`, `delayed`, `rescheduled`, `diverted`, `special`, `regulated`, `platform`, `block`, `restored` or `notice`.
- `label`: `official`, `third_party` or `unconfirmed`.
- `dates` are dates the train leaves its **first** station.
- `from` and `to` bound the part that does not run, for a part-cancelled train. `skips` lists stations it no longer serves.
- `parsed: false` means the text could not be read with confidence. The app then shows `original` and raises no inferred alert.
- `replaces` holds the id of the event this one corrects.
- A post on X comes as `notice` with `parsed: false`, its own words in `original`, and the post's address in `source.url`. The phone reads it itself. `source.label` is `unconfirmed` for an account that is not the railway's own. `original` ends in " …" when only the first part could be had.
- `newTime` is a clock time (`"23:10"`), or a full date and time when the train leaves on another day than its own date.

## 3. Server API

Every route except the three under "Getting in" needs `Authorization: Bearer <pass>`. Without it the answer is 401 with no detail. Every answer carries `serverTime`.

### Getting in

Nobody types anything. An app fetches its own pass the first time it starts.

| Route | Purpose |
|---|---|
| `GET /v1/up` | Whether the server works: `{"ok","state":"ok\|partly\|down","parts":{}}`. No pass needed, nothing private in it. `parts.watch` says `late` when GitHub's watch has not asked for three hours; it asks with `?by=github`. When a round is overdue, asking sets it off |
| `GET /v1/hello` | `{"challenge"}`, a question that is good for ten minutes |
| `POST /v1/join` `{"challenge","phone","chain":[]}` | `{"pass","kind","why"}`. `phone` is a hash that only this app on this phone can form, `chain` the certificates in which the phone's key hardware signs the question together with that hash |

| Kind | Who | Requests a day | Questions to railway services a day |
|---|---|---|---|
| `owner` | the first five proved phones until `OWNER_UNTIL`; they also get the private timetable | 8000 | 400 |
| `phone` | proved to run the genuine app on real hardware | 2000 | 80 |
| `guest` | the same app without that proof | 1200 | 40 |

The free plan carries about 300 proved phones and 100 guests that were active in the last 14 days. A further phone is told that the server is full and works from what it has. The server keeps for each install a made-up name, its kind, the day it came, when it was last seen and how much it asked. It keeps no name, number, place, ticket or watch list, and forgets a phone after four months of silence.

The app finds the server's address in the app itself and, should it ever move, in `server.json` on the web page.

### Asking

| Route | Purpose |
|---|---|
| `GET /v1/health` | State, last success, last error and remaining quota of every source. `checks` adds the free questions up by kind: `used`, `limit`, how many of them came only `once`, `resetAt`, `daily`, whether one can be asked now (`ready`), else `opensAt`. A service can count in several kinds |
| `GET /v1/config` | Firebase client settings, so none are stored in the app |
| `POST /v1/devices` `{"id","token"}` | Register or refresh a push token. The owner's phones (at most 5) are written to one by one. All others get `{"topic"}` and are woken together |
| `DELETE /v1/devices/:id` | Forget a phone |
| `POST /v1/test-push` `{"id"}` | Send one test message to that phone |
| `GET /v1/events?since=<cursor>` | `{"events":[],"cursor":"...","looked":"...","posts":"..."}`, oldest first, at most 200. `looked` is when the server last looked for news, `posts` when it last read Southern Railway's posts. The phone judges the server by them |
| `GET /v1/pic/:event/:n` | One picture of a post, by the event it belongs to. An event with pictures carries their names in `pics`, at most four. The server fetches it from X's picture host and passes it on; it keeps nothing. The phone reads the words in it by itself |
| `GET /v1/live/:train?date=&auto=1` | Live status. `auto=1` marks a look that the app makes on its own. Such looks are spread over the day, never use credits that do not come back, and may get an answer up to 30 minutes old. When the share for this hour is used, the answer is `paced`: nothing is wrong, the next look comes later |
| `GET /v1/board/:station?auto=1` | Live arrivals and departures |
| `near=1` with `live`, `board` and `coach` | The asker's own journey starts within hours or is on. Such a question is not paced and may borrow from the free requests of later days, down to one for each. It says nothing about who travels or where to |
| `GET /v1/coach/:train` | Coach order |
| `POST /v1/pnr` `{"pnr"}` | PNR status. Never logged or stored |
| `GET /v1/schedule/:train` | One train's timetable, in the `trains.json` shape. Cached 7 days |
| `GET /v1/timetable?have=<version>` | The owner's private timetable: `{"version","trains":[]}`. `trains` is null when the phone has this version, both are null when there is none |
| `PUT /v1/timetable` | Only from the owner's PC. Replaces it. The body is an array in the `trains.json` shape, at most 1.5 MB |
| `DELETE /v1/timetable` | Only from the owner's PC. Takes it away; the phones drop it the next time they ask |
| `GET /v1/between?from=&to=&date=` | Trains between two stations on a date. Cached 7 days |
| `GET /v1/local?have=<version>` | The local trains of Chennai: `{"version","pairs":[{"from","to","sunday","at","source","trains":[{"no","name","dep","arr","days"}]}]}`. `pairs` is null when the phone has this version |
| `GET /v1/seats?train=&from=&to=&date=&class=&quota=` | Seat availability |
| `GET /v1/fare?train=&from=&to=&class=&quota=` | Fare |
| `POST /v1/way` `{"from":[lat,lon],"to":[lat,lon],"till":null}` | How long the way takes by road, measured by TomTom. `till` asks for the way that arrives by then. Never logged, stored or cached. `not_configured` without a key |
| `GET /v1/sky?lat=&lon=` | The weather at a station, hour by hour. Cached 1 hour |

Success: `{"ok":true,"serverTime":"...","source":{"id","name","label"},"fetchedAt":"...","data":{}}`.
Failure: `{"ok":false,"serverTime":"...","error":"quota|paced|down|not_found|not_configured|bad_data|bad_request","message":"plain words"}` with a fitting HTTP status.

`data` shapes:
- live: `{"trainNo","trainName","startDate","state":"not_started|running|arrived|cancelled|unknown","delayMin","lastStation","lastStationTime","nextStation","lat","lon","reportedAt","stops":[{"code","schArr","schDep","expArr","expDep","delayMin","platform","platformConfirmed":false,"done":false}]}`; stop times are ISO instants.
- board: `{"station","rows":[{"trainNo","trainName","from","to","schArr","schDep","expArr","expDep","delayMin","platform","platformConfirmed":true,"platformUsual":false,"state"}]}`. `platform` is "2", "10A" or "3/4", and null when nobody knows it: 0, a dash or anything else is never passed on. Confirmed: the station's own live board names it. Usual: only the timetable does. Neither: somebody expects it
- coach: `{"trainNo","coaches":["ENG","GS","D1"],"confirmed":false,"turns":["QLN"],"second":{"name","coaches":[],"order":"same|reversed|different"}}`. `coaches` is the order from the engine where the train starts. `turns`: stations where a service says the engine changes ends; the phone checks that against the track. `second` is missing when no other service could be asked, and its `order` is null when there is too little to compare
- pnr: `{"trainNo","trainName","date","from","to","class","chart":true,"passengers":[{"booking","current","coach","berth","spot"}]}`. `booking` and `current` are the railway's own words (`CNF/S5/42/UB`, `RAC/12/GN`, `WL/3`). `berth` is a number as text and `spot` the berth word; both are null while the railway gives none (it writes 0 or -1). The app also reads the older form with both in `berth` ("42 LB")
- schedule: one train object as in `trains.json`. A stop can have `p`, its usual platform
- between: `{"trains":[{"no","name","type","from","to","dep","arr","days","classes"}]}`; `dep` is minutes after midnight of the travel date at `from`, `arr` counts from the same midnight, `days` is for leaving `from`
- way: `{"seconds":2700,"usual":1980,"metres":11200}`; sky: `{"from","rain":[],"mm":[],"temp":[]}`, one entry an hour
- seats: `{"days":[{"date","status","count"}]}`; fare: `{"total":0,"parts":[{"name","amount"}]}`

Push messages are data-only: `{"type":"events","cursor":"...","count":"3"}` or `{"type":"test"}`. The phone then calls `/v1/events` and matches its own watchlist, which never leaves the phone. Special trains, Southern Railway's own words and trouble with southern trains go with high priority and wake a sleeping phone; the rest does not, because Google holds back apps that wake phones for nothing.
