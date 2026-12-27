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

Every route needs `Authorization: Bearer <APP_TOKEN>`. Without it the answer is 401 with no detail. Every answer carries `serverTime`.

| Route | Purpose |
|---|---|
| `GET /v1/health` | State, last success, last error and remaining quota of every source |
| `GET /v1/config` | Firebase client settings, so none are stored in the app |
| `POST /v1/devices` `{"id","token"}` | Register or refresh a phone's push token (at most 5 phones) |
| `DELETE /v1/devices/:id` | Forget a phone |
| `POST /v1/test-push` `{"id"}` | Send one test message to that phone |
| `GET /v1/events?since=<cursor>` | `{"events":[],"cursor":"..."}`, oldest first, at most 200 |
| `GET /v1/live/:train?date=` | Live status |
| `GET /v1/board/:station` | Live arrivals and departures |
| `GET /v1/coach/:train` | Coach order |
| `POST /v1/pnr` `{"pnr"}` | PNR status. Never logged or stored |
| `GET /v1/schedule/:train` | One train's timetable, in the `trains.json` shape. Cached 7 days |
| `GET /v1/timetable?have=<version>` | The owner's private timetable: `{"version","trains":[]}`. `trains` is null when the phone has this version, both are null when there is none |
| `PUT /v1/timetable` | Replaces it. The body is an array in the `trains.json` shape, at most 1.5 MB |
| `DELETE /v1/timetable` | Takes it away; the phones drop it the next time they ask |
| `GET /v1/between?from=&to=&date=` | Trains between two stations on a date. Cached 7 days |
| `GET /v1/seats?train=&from=&to=&date=&class=&quota=` | Seat availability |
| `GET /v1/fare?train=&from=&to=&class=&quota=` | Fare |

Success: `{"ok":true,"serverTime":"...","source":{"id","name","label"},"fetchedAt":"...","data":{}}`.
Failure: `{"ok":false,"serverTime":"...","error":"quota|down|not_found|not_configured|bad_data|bad_request","message":"plain words"}` with a fitting HTTP status.

`data` shapes:
- live: `{"trainNo","trainName","startDate","state":"not_started|running|arrived|cancelled|unknown","delayMin","lastStation","lastStationTime","nextStation","lat","lon","reportedAt","stops":[{"code","schArr","schDep","expArr","expDep","delayMin","platform","platformConfirmed":false,"done":false}]}`; stop times are ISO instants.
- board: `{"station","rows":[{"trainNo","trainName","from","to","schArr","schDep","expArr","expDep","delayMin","platform","state"}]}`
- coach: `{"trainNo","coaches":["ENG","GS","D1"],"confirmed":false}`
- pnr: `{"trainNo","trainName","date","from","to","class","chart":true,"passengers":[{"booking","current","coach","berth","spot"}]}`. `booking` and `current` are the railway's own words (`CNF/S5/42/UB`, `RAC/12/GN`, `WL/3`). `berth` is a number as text and `spot` the berth word; both are null while the railway gives none (it writes 0 or -1). The app also reads the older form with both in `berth` ("42 LB")
- schedule: one train object as in `trains.json`
- between: `{"trains":[{"no","name","type","from","to","dep","arr","days","classes"}]}`; `dep` is minutes after midnight of the travel date at `from`, `arr` counts from the same midnight, `days` is for leaving `from`
- seats: `{"days":[{"date","status","count"}]}`; fare: `{"total":0,"parts":[{"name","amount"}]}`

Push messages are data-only and high priority: `{"type":"events","cursor":"...","count":"3"}` or `{"type":"test"}`. The phone then calls `/v1/events` and matches its own watchlist, which never leaves the phone.
