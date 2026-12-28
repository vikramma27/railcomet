"""Build facilities.json (what OpenStreetMap shows at each local station) and bus.json (Chennai's bus routes).

  python -I data/fetch.py facilities
  python -I data/fetch.py bus
  python -I data/build_city.py

The bus file keeps no single departure. The open copy was made in April 2026 and buses change often, so only what
stays roughly true is kept: the stops of a route, how long it takes, its first and last bus and how many there are.
"""
import csv
import io
import re
import statistics
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import ASSETS, CACHE, OSM, km, load, save  # noqa: E402

LEAST = 4               # buses a day; a rarer route would be a promise nobody can keep
AREA = (12.3, 79.4, 13.7, 80.5)


def where(e):
    c = e.get("center") or e
    return c["lat"], c["lon"]


def facilities():
    codes = {c for line in load(ASSETS / "suburban.json")["lines"] for c in line["stations"]} | {"RPM", "WST", "MAS"}
    stations = {s["code"]: (s["lat"], s["lon"]) for s in load(ASSETS / "stations.json") if s["code"] in codes}
    metro = load(ASSETS / "metro.json")["stations"]
    out = {c: defaultdict(set) for c in stations}
    for e in load(OSM / "facilities.json")["elements"]:
        t, p = e.get("tags", {}), where(e)
        code, far = min(((c, km(p, q)) for c, q in stations.items()), key=lambda x: x[1])
        if far > 0.4:
            continue
        o = out[code]
        me = f"{e['type']}{e['id']}"
        if t.get("railway") == "platform" and t.get("ref"):
            o["platforms"].update(int(n) for n in re.findall(r"\d+", t["ref"]) if int(n) < 20)
        elif t.get("conveying") not in (None, "no"):
            o["escalator"].add(me)
        elif t.get("highway") == "elevator":
            o["lift"].add(me)
        elif t.get("bridge") not in (None, "no"):
            o["over"].add(me)
        elif t.get("tunnel") not in (None, "no"):
            o["under"].add(me)
        elif t.get("amenity") == "toilets":
            o["toilets"].add(me)
        elif t.get("amenity") == "drinking_water":
            o["water"].add(me)
        elif "parking" in t.get("amenity", ""):
            o["parking"].add(me)
        elif t.get("amenity") == "bus_station":
            o["bus"].add(t.get("name:en") or t.get("name") or "")
    done = {}
    for c, o in sorted(out.items()):
        near = sorted((km(stations[c], (m["lat"], m["lon"])), m["code"]) for m in metro)
        x = {k: True for k in ("over", "under", "lift", "escalator", "toilets", "water", "parking") if o[k]}
        # A lone number says nothing about how many there are. Only a full row from 1 up is a count.
        if len(o["platforms"]) > 1 and o["platforms"] == set(range(1, len(o["platforms"]) + 1)):
            x["platforms"] = len(o["platforms"])
        if near[0][0] <= 0.6:
            x["metro"] = near[0][1]
        if any(o["bus"]):
            x["bus"] = sorted(n for n in o["bus"] if n)
        if x:
            done[c] = x
    save(ASSETS / "facilities.json", done)
    print(f"  facilities at {len(done)} of {len(stations)} stations")


def minutes(t):
    h, m, _ = t.split(":")
    return int(h) * 60 + int(m)


def tidy(name):
    n = re.sub(r"\s+", " ", name).strip(" .,")
    return n.title() if n.isupper() and len(n) > 4 else n


def bus():
    z = zipfile.ZipFile(CACHE / "bus" / "mtc.zip")

    def rows(name):
        return csv.DictReader(io.TextIOWrapper(z.open(name), encoding="utf-8-sig"))
    names = {r["route_id"]: re.sub(r"\s+", "", r["route_short_name"]).upper() for r in rows("routes.txt")}
    trips = {t["trip_id"]: names[t["route_id"]] for t in rows("trips.txt")}
    seen = defaultdict(list)
    for s in rows("stop_times.txt"):
        if s["trip_id"] in trips:
            seen[s["trip_id"]].append((int(s["stop_sequence"]), s["stop_id"], minutes(s["departure_time"])))
    places = {}
    for s in rows("stops.txt"):
        lat, lon = float(s["stop_lat"] or 0), float(s["stop_lon"] or 0)
        if AREA[0] < lat < AREA[2] and AREA[1] < lon < AREA[3]:
            places[s["stop_id"]] = (tidy(s["stop_name"]), round(lat, 4), round(lon, 4))
    runs = defaultdict(list)
    for trip, l in seen.items():
        l.sort()
        path = [(s, m) for _, s, m in l if s in places]
        if len(path) > 1 and path[-1][1] > path[0][1]:
            runs[(trips[trip], tuple(s for s, _ in path))].append((path[0][1], path[-1][1] - path[0][1]))
    index, stops, routes = {}, [], []
    for (name, path), l in sorted(runs.items()):
        if len(l) < LEAST or not re.fullmatch(r"[0-9A-Z./-]{1,12}", name):
            continue
        km_ = sum(km(places[a][1:], places[b][1:]) for a, b in zip(path, path[1:]))
        took = round(statistics.median(m for _, m in l))
        if not 4 <= km_ / took * 60 <= 60:
            continue            # a broken trip: no bus is slower than a walk or that fast
        ids = []
        for s in path:
            if places[s] not in index:
                index[places[s]] = len(stops)
                stops.append(places[s])
            if not ids or ids[-1] != index[places[s]]:
                ids.append(index[places[s]])
        starts = sorted(a for a, _ in l)
        routes.append([name, " ".join(map(str, ids)), starts[0], starts[-1], len(l), took])
    save(ASSETS / "bus.json", {"date": "2026-04", "stops": [f"{n}|{a}|{b}" for n, a, b in stops], "routes": routes})
    print(f"  {len(routes)} bus patterns, {len({r[0] for r in routes})} route names, {len(stops)} stops")


if __name__ == "__main__":
    facilities()
    bus()
