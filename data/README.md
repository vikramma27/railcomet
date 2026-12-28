# Railway data

These scripts build the offline data in `app/src/main/assets/rail/`.

## Never commit train times

Never commit `app/src/main/assets/rail/trains.json`, or any train time from the official timetable, in any file: not in tests, examples or screenshots either. The timetable forbids reproducing its timings. Everything read from it stays in `data/cache/`, which git ignores.

## The files

| File | What it holds | Source | Terms read |
|---|---|---|---|
| `stations.json` | Stations: code, English and Tamil name, place | OpenStreetMap; some names and seven places from Wikidata | [ODbL](https://www.openstreetmap.org/copyright): free to use, credit "© OpenStreetMap contributors". [Wikidata](https://www.wikidata.org/wiki/Wikidata:Licensing): CC0, no conditions |
| `lines.json` | The track between neighbouring stations | OpenStreetMap | As above |
| `suburban.json` | Four suburban lines with their stations, no times | OpenStreetMap | As above |
| `metro.json` | Metro lines with their stations, no times | OpenStreetMap | As above |
| `facilities.json` | What 65 local stations have, and where to change to the metro or a bus | OpenStreetMap | As above |
| `bus.json` | MTC bus routes and stops, no timetable | [ChennaiGTFS](https://github.com/ungalsoththu/ChennaiGTFS), April 2026 | ODbL: free to use with credit |
| `meta.json` | Sources, dates, counts and gaps, shown in the app | Written by `build_meta.py` | |
| `data/cache/out/trains.json` | 540 mail and express trains, **private: never in the repository or the installer; the owner's server hands it to their own phones** | [Trains at a Glance 2026](https://rb.indianrailways.gov.in/uploads/directorate/coaching/TAG_2026/How2Read.pdf) | All rights reserved: "No part of the Timetable including the Train Timings should be reproduced" without written permission |

Why there are no suburban or metro times in these files (the server collects the suburban ones and hands them to the phones):

- Suburban: Southern Railway publishes them on its own site. This project does not read that site automatically; permission was asked and is pending. The one open copy found [dates from 2019](https://hub.tumidata.org/dataset/sub_urban_rail_chennai_as_on_20062019_chennai), and the times changed on 1 June and 1 November 2026.
- Metro: the [terms of Chennai Metro](https://chennaimetrorail.org/terms-conditions/) do not allow its contents to be copied, stored or passed on without written permission. Nothing was taken from that site.

## Things to know

- Codes that start with `OSM` (three stations) and `CM-` (metro) are made for this app. They are not railway codes, so never send them to a railway service.
- `metro.json` has its own `stations` list, in the same shape as `stations.json`.
- OpenStreetMap still tags some stations as under construction after they open. `NOT_OPEN` in `build_stations.py` lists the ones left out by hand, now only Kilambakkam (`KKBT`). Remove it once trains stop there.

## Refresh the map data

Do this when a station or line opens. It needs only Python.

1. Delete `data/cache/osm` and `data/cache/wikidata`.
2. Run these from the repository folder, in this order:

```
python -I data/fetch.py osm
python -I data/build_lines.py
python -I data/build_stations.py
python -I data/build_transit.py
python -I data/build_meta.py
python -I data/test_data.py
```

3. If the lines changed, also run `python data/bake_map.py`, which redraws the 3D map. It needs numpy and Pillow.

## Refresh the private timetable

A new edition usually comes out once a year. Read its "How to read" page first: if the terms still forbid copying, the result stays private.

1. Install the two free helpers: `python -m pip install PyMuPDF numpy`.
2. Change the year: `TAG` in `common.py`, `TAG_BASE` in `fetch.py`, `VALID_FROM` and the `tag2026` label in `build_trains.py`.
3. Empty the hand-made lists at the top of `build_trains.py` (`OLD_COPY`, `MISPRINTS`, `MOVED_END`, `SHARED`, `VALID_FROM_TRAIN`). They correct errors of the 2026 edition only.
4. Run:

```
python -I data/fetch.py tag
python -I data/tag_columns.py
python -I data/tag_index.py
python -I data/build_trains.py
python -I data/build_lines.py
python -I data/build_stations.py
python -I data/build_transit.py
python -I data/build_meta.py
```

5. Read what `build_trains.py` prints, and the longer list in `data/cache/out/trains_notes.json`. For each odd entry, look at the page itself. Put corrections in the lists from step 3, and any time or running day in `data/cache/tag2026/hand.json`, never in a script.
6. Open the PDF pages of at least ten trains and type their times into `data/cache/tag2026/expected_times.json`. Type what you see on the page, not what the scripts found.
7. Update the lists in `build_meta.py` and run `python -I data/build_meta.py` again.
8. Run `python -I data/test_data.py`. Then send the file to your server with `setup\timetable.ps1`.

## The tests

`python -I data/test_data.py` needs only Python. Without the private timetable it checks the other files and prints that the train checks were skipped. With it, it also checks the order of times and speeds, finds a way along the track for every Tamil Nadu train, and compares the hand-typed trains exactly.
