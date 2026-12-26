"""Build suburban.json and metro.json: lines and stations only.

No timings are shipped. The metro operator's site does not license copying, the suburban
timetable is on a site we may not read automatically, and the open copies found are years
old. So "services" and "frequency" stay empty and "note" says why.
"""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_lines import Router  # noqa: E402
from build_stations import clean  # noqa: E402
from common import ASSETS, OSM, km, load, save  # noqa: E402

# Suburban lines: the end stations and the points the track must pass
SUBURBAN = [
    ("south", "Chennai Beach to Chengalpattu", ["MSB", "MS", "TBM", "CGL"]),
    ("west", "Chennai Moore Market Complex to Arakkonam", ["MASS", "PER", "AJJ"]),
    ("north", "Chennai Moore Market Complex to Gummidipundi", ["MASS", "BBQ", "GPD"]),
    ("mrts", "Chennai Beach to St. Thomas Mount (MRTS)", ["MSB", "VLCY", "STM"]),
]
# On the track but not a stop of that line: OSM's route relations 1289050 and 7849319 leave them out
NOT_SERVED = {"south": {"MPKT"}, "mrts": {"OSM5311755244"}}
SUBURBAN_NOTE = (
    "No timetable is included. Southern Railway publishes the suburban timings on its own site, which this "
    "project may not read automatically; permission was asked and is pending. No open copy that is in force "
    "was found. News reports say the timings changed on 1 June and 1 November 2026, so older copies are wrong. "
    "Stations come from OpenStreetMap in track order; not every train stops at each of them. Some trains of the "
    "west and north lines start at Chennai Beach by way of Royapuram and Washermanpet. "
    "Adambakkam is left out of the MRTS list: OpenStreetMap does not show it as a stop, and in March 2026 "
    "newspapers reported that trains ran through it. Kilambakkam is left out because no source confirms that it "
    "has opened.")

# Metro lines open to passengers: (id, name, OSM route relation)
METRO = [
    ("blue", "Blue Line: Airport to Wimco Nagar Depot", 7845610),
    ("green", "Green Line: St. Thomas Mount to Central", 7845612),
    ("inter", "Inter-corridor: Airport to Central by way of Vadapalani", 18214852),
    ("yellow", "Yellow Line: Vadapalani to Poonamallee Bypass", 12824987),
]
METRO_NOTE = (
    "No timings or intervals are included. The metro operator's site does not allow its contents to be copied, "
    "no open data set was found, and newspaper figures contradict each other. Check first and last trains with "
    "Chennai Metro. Stations and lines come from OpenStreetMap. Codes that start with CM- are made for this app. "
    "On the Yellow Line, opened on 11 October 2026 according to newspapers, only the stations OpenStreetMap marks "
    "as in use are listed. Lines under construction are left out.")


def suburban():
    net = load(ASSETS / "lines.json")
    router = Router({(e["a"], e["b"]): e["km"] for e in net["edges"]})
    lines = []
    for id_, name, points in SUBURBAN:
        path, total = [points[0]], 0.0
        for a, b in zip(points, points[1:]):
            r = router.route(a, b, 200)
            if not r:
                raise SystemExit(f"no track between {a} and {b}")
            total += r[0]
            path += r[1][1:]
        if len(set(path)) != len(path):
            raise SystemExit(f"{id_} runs over the same station twice: {path}")
        path = [c for c in path if c not in NOT_SERVED.get(id_, ())]
        lines.append({"id": id_, "name": name, "stations": path, "src": "osm"})
        print(f"  {id_}: {len(path)} stations, {total:.1f} km")
    save(ASSETS / "suburban.json", {"lines": lines, "services": [], "frequency": [], "note": SUBURBAN_NOTE})


def plain(name):
    return re.sub(r"\W+", "", re.sub(r"\(.*?\)|\bMetro\b", "", name, flags=re.I)).lower()


def metro():
    elements = load(OSM / "metro.json")["elements"]
    stops = {e["id"]: e for e in load(OSM / "metro_stops.json")["elements"]}
    routes = {}
    for e in elements:
        if e["type"] == "relation":
            routes.setdefault(e["id"], {}).update(e)
    places = []
    for e in elements:
        t = e.get("tags", {})
        if t.get("railway") == "station" and t.get("station") == "subway":
            c = e.get("center") or e
            places.append((e["id"], t, (c["lat"], c["lon"])))
    out, lines = {}, []
    for id_, name, rel in METRO:
        codes = []
        for m in routes[rel]["members"]:
            if m["role"] != "stop":
                continue            # "inactive_stop" is a station trains do not serve yet
            s = stops[m["ref"]]
            here = (s["lat"], s["lon"])
            title = s["tags"].get("name:en") or s["tags"]["name"]
            near = sorted((km(here, p), i, t, p) for i, t, p in places
                          if km(here, p) < 0.35 and plain(t.get("name:en") or t["name"])[:7] == plain(title)[:7])
            if not near:
                raise SystemExit(f"no station for metro stop {title}")
            _, i, t, p = near[0]
            code = f"CM-{t.get('ref') or i}"
            label = clean(re.sub(r"\s+\((Green|Yellow) Line\)$", "", t.get("name:en") or t["name"]))
            # Only "metro (rail) station" goes: "airport" and "bus stand" also end in the word for station
            ta = re.sub(r"\s*(மெட்ரோ\s+)?(ரயில் நிலையம்|மெட்ரோ)$", "", t.get("name:ta", "")).strip()
            out[code] = {"code": code, "name": label, "ta": ta or None, "lat": round(p[0], 5), "lon": round(p[1], 5),
                         "state": "TN", "src": "osm"}
            codes.append(code)
        lines.append({"id": id_, "name": name, "stations": codes, "src": f"osm:{rel}"})
        length = sum(km((out[a]["lat"], out[a]["lon"]), (out[b]["lat"], out[b]["lon"])) for a, b in zip(codes, codes[1:]))
        print(f"  {id_}: {len(codes)} stations, {length:.1f} km between stations")
    save(ASSETS / "metro.json", {"lines": lines, "stations": [out[c] for c in sorted(out)], "services": [],
                                 "frequency": [], "note": METRO_NOTE})


if __name__ == "__main__":
    suburban()
    metro()
