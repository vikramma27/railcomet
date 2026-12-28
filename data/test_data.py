"""Check the railway data. Standard library only.

Run: python -I data/test_data.py

The files in app/src/main/assets/rail are always checked. The train timetable is private
(see data/README.md), so its checks run only on a PC that holds data/cache/out/trains.json,
and the output says so when they were skipped.
"""
import json
import re
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_lines import Router  # noqa: E402
from common import ASSETS, OUT_PRIVATE, REPO, TAG, km, load  # noqa: E402

TRAINS = OUT_PRIVATE / "trains.json"
EXPECTED = TAG / "expected_times.json"      # typed by hand from pictures of the book's pages
TYPES = {"SF", "EXP", "VB", "TEJ", "RAJ", "DUR", "GR", "JS", "HUM", "PAS", "SUB", "MEMU", "OTH"}
CLASSES = {"1A", "2A", "3A", "3E", "SL", "2S", "CC", "EC", "EA", "FC", "VS", "II"}
CODE = re.compile(r"^([A-Z]{1,5}|OSM\d+)$")
DATE = re.compile(r"^20\d\d-[01]\d-[0-3]\d$")
DAYS = re.compile(r"^(?!0{7})[01]{7}$")
CLUTTER = re.compile(r"\b(station|raiway|railway|rly|stn|rs)\.?$", re.I)
CLUTTER_TA = re.compile(r"(நிலையம்|ரயில்வே|இரயில்|ரயில்|தொடருந்து|புகையிரத)$")
# Small pieces of track that OpenStreetMap does not join to the rest of the network
ISLANDS = {"KVV", "NVK", "KXY", "TOY", "VDY", "AGX", "HTK", "NMGT", "JSP"}
LONGEST_LEG_MARGIN = 0.08

REPORT = []


def router():
    return Router({(e["a"], e["b"]): e["km"] for e in load(ASSETS / "lines.json")["edges"]})


class Stations(unittest.TestCase):
    def setUp(self):
        self.all = load(ASSETS / "stations.json")
        self.by = {s["code"]: s for s in self.all}

    def test_format(self):
        self.assertEqual(len(self.all), len(self.by), "a code is used twice")
        for s in self.all:
            self.assertEqual(list(s), ["code", "name", "ta", "lat", "lon", "state", "src"])
            self.assertRegex(s["code"], CODE)
            self.assertRegex(s["state"], r"^[A-Z]{2}$")
            self.assertIn(s["src"], ("osm", "wikidata"))
            self.assertEqual(s["name"], s["name"].strip())
            self.assertTrue(s["name"])
            self.assertTrue(s["ta"] is None or re.search(r"[\u0b80-\u0bff]", s["ta"]), s)

    def test_names_do_not_end_in_station(self):
        self.assertEqual([s["name"] for s in self.all if CLUTTER.search(s["name"])], [])
        self.assertEqual([s["ta"] for s in self.all if s["ta"] and CLUTTER_TA.search(s["ta"])], [])

    def test_agreed_names(self):
        for code, name in (("MAS", "MGR Chennai Central"), ("MS", "Chennai Egmore"), ("SBC", "KSR Bengaluru"),
                           ("TPJ", "Tiruchchirappalli Junction"), ("TBM", "Tambaram")):
            self.assertEqual(self.by[code]["name"], name)

    def test_places(self):
        for s in self.all:
            self.assertTrue(6.5 < s["lat"] < 37.1 and 68.1 < s["lon"] < 97.4, f"outside India: {s}")
            if s["state"] == "TN":
                self.assertTrue(8.0 < s["lat"] < 13.6 and 76.2 < s["lon"] < 80.4, f"outside Tamil Nadu: {s}")

    def test_two_stations_are_not_on_one_spot(self):
        home = [s for s in self.all if s["state"] in ("TN", "PY")]
        near = [(a["code"], b["code"]) for i, a in enumerate(home) for b in home[i + 1:]
                if km((a["lat"], a["lon"]), (b["lat"], b["lon"])) < 0.15]
        self.assertEqual(near, [])


class Lines(unittest.TestCase):
    def setUp(self):
        self.net = load(ASSETS / "lines.json")
        self.by = {s["code"]: s for s in load(ASSETS / "stations.json")}

    def test_format(self):
        self.assertEqual(set(self.net), {"nodes", "edges"})
        for c, p in self.net["nodes"].items():
            self.assertEqual(p, [self.by[c]["lat"], self.by[c]["lon"]])
        seen = set()
        for e in self.net["edges"]:
            self.assertEqual(list(e), ["a", "b", "km", "via", "pts"])
            self.assertIn(e["a"], self.net["nodes"])
            self.assertIn(e["b"], self.net["nodes"])
            self.assertEqual((e["via"][0], e["via"][-1]), (e["a"], e["b"]))
            self.assertGreaterEqual(len(e["pts"]), 2)
            seen.add((e["a"], e["b"]))
        self.assertEqual(len(seen), len(self.net["edges"]))

    def test_track_starts_and_ends_at_its_stations(self):
        for e in self.net["edges"]:
            for code, p in ((e["a"], e["pts"][0]), (e["b"], e["pts"][-1])):
                self.assertLess(km(self.net["nodes"][code], p), 1.0, (e["a"], e["b"], code))

    def test_lengths(self):
        for e in self.net["edges"]:
            drawn = sum(km(p, q) for p, q in zip(e["pts"], e["pts"][1:]))
            # drawing with fewer points cuts corners, most of all on the Nilgiri hill line
            self.assertLess(abs(drawn - e["km"]), max(0.06 * e["km"], 0.3), (e["a"], e["b"], drawn, e["km"]))

    def test_every_home_station_is_on_a_line_and_joined_up(self):
        home = {c for c, s in self.by.items() if s["state"] in ("TN", "PY")}
        self.assertEqual(home - set(self.net["nodes"]), set())
        r = router()
        seen, todo = {"MS"}, ["MS"]
        while todo:
            for n, _ in r.adj[todo.pop()]:
                if n not in seen:
                    seen.add(n)
                    todo.append(n)
        self.assertEqual(home - seen - ISLANDS, set())

    def test_known_distances(self):
        """Well-known rail distances, to catch a broken link that forces a long way round."""
        r = router()
        for a, b, low, high in (("MS", "TBM", 23, 27), ("MS", "CGL", 53, 58), ("MAS", "AJJ", 66, 71),
                                ("MS", "MDU", 480, 500), ("MAS", "CBE", 485, 502), ("MS", "TPJ", 330, 342)):
            self.assertTrue(low <= r.route(a, b)[0] <= high, (a, b, r.route(a, b)[0]))


class Transit(unittest.TestCase):
    def check(self, data, codes):
        self.assertEqual(len({x["id"] for x in data["lines"]}), len(data["lines"]))
        for line in data["lines"]:
            self.assertTrue(line["name"] and line["src"])
            self.assertEqual(len(set(line["stations"])), len(line["stations"]), line["id"])
            for c in line["stations"]:
                self.assertIn(c, codes)
        ids = {x["id"] for x in data["lines"]}
        for s in data["services"]:
            self.assertIn(s["line"], ids)
            self.assertRegex(s["validFrom"], DATE)
            clock = [x["t"] for x in s["stops"]]
            self.assertEqual(clock, sorted(clock), s["no"])
        for f in data["frequency"]:
            self.assertIn(f["line"], ids)
        if not data["services"]:
            self.assertRegex(data["note"], r"No tim(etable|ings)", "missing times must be explained")

    def test_suburban(self):
        data = load(ASSETS / "suburban.json")
        self.check(data, {s["code"] for s in load(ASSETS / "stations.json")})
        self.assertEqual([x["id"] for x in data["lines"]], ["south", "west", "north", "mrts"])
        r = router()
        for line in data["lines"]:
            for a, b in zip(line["stations"], line["stations"][1:]):
                self.assertLess(r.route(a, b)[0], 8, (a, b))

    def test_metro(self):
        data = load(ASSETS / "metro.json")
        by = {s["code"]: s for s in data["stations"]}
        self.assertEqual(len(by), len(data["stations"]))
        self.check(data, by)
        self.assertEqual(set(by), {c for x in data["lines"] for c in x["stations"]})
        for s in by.values():
            self.assertRegex(s["code"], r"^CM-[A-Z0-9]+$")
            self.assertTrue(12.9 < s["lat"] < 13.25 and 80.0 < s["lon"] < 80.35, s)
        for line in data["lines"]:
            spots = [(by[c]["lat"], by[c]["lon"]) for c in line["stations"]]
            for a, b, c in zip(spots, spots[1:], line["stations"]):
                self.assertLess(km(a, b), 7, c)


class CityFiles(unittest.TestCase):
    """What a local station has, and the bus routes."""
    def setUp(self):
        self.metro = {s["code"] for s in load(ASSETS / "metro.json")["stations"]}
        self.local = {c for l in load(ASSETS / "suburban.json")["lines"] for c in l["stations"]} | {"MAS", "WST"}  # Central proper, and the link from Beach

    def test_facilities(self):
        f = load(ASSETS / "facilities.json")
        self.assertGreater(len(f), 50)
        for c, x in f.items():
            self.assertIn(c, self.local)
            self.assertLessEqual(set(x), {"platforms", "over", "under", "lift", "escalator", "toilets", "water", "parking", "metro", "bus"}, c)
            self.assertTrue(1 <= x.get("platforms", 1) <= 25, c)
            if "metro" in x:
                self.assertIn(x["metro"], self.metro, c)

    def test_buses(self):
        b = load(ASSETS / "bus.json")
        self.assertGreater(len(b["stops"]), 3000)
        for s in b["stops"]:
            name, lat, lon = s.rsplit("|", 2)
            self.assertTrue(name.strip() and 12 < float(lat) < 14 and 79 < float(lon) < 81, s)
        for r in b["routes"]:
            way = [int(x) for x in r[1].split()]
            self.assertTrue(r[0] and len(way) > 1 and max(way) < len(b["stops"]) and min(way) >= 0, r[0])


class Files(unittest.TestCase):
    def test_sizes(self):
        size = {p.name: p.stat().st_size for p in ASSETS.glob("*.json")}
        self.assertLess(size["lines.json"], 2.5e6)
        self.assertLess(sum(size.values()), 5e6)

    def test_meta_agrees_with_the_files(self):
        meta = load(ASSETS / "meta.json")
        have = {"stations.json": len(load(ASSETS / "stations.json")),
                "lines.json": len(load(ASSETS / "lines.json")["edges"]),
                "suburban.json": len(load(ASSETS / "suburban.json")["lines"]),
                "metro.json": len(load(ASSETS / "metro.json")["lines"])}
        self.assertLessEqual(set(have) | {"trains.json"}, set(meta["files"]))
        for name, f in meta["files"].items():
            for key in ("sources", "fetched", "validFrom", "counts", "gaps"):
                self.assertIn(key, f, name)
            for s in f["sources"]:
                for key in ("name", "url", "licence", "credit"):
                    self.assertTrue(s[key], (name, key))
            if name in have:
                self.assertEqual(next(iter(f["counts"].values())), have[name], f"{name}: run build_meta.py")

    def test_the_timetable_is_not_shipped(self):
        """The book forbids reproducing its timings, so they must stay out of git."""
        ignored = (REPO / ".gitignore").read_text(encoding="utf-8")
        self.assertIn("app/src/main/assets/rail/trains.json", ignored)
        self.assertFalse(load(ASSETS / "meta.json")["files"]["trains.json"]["shipped"])


@unittest.skipUnless(TRAINS.exists(), "private timetable not on this PC")
class Trains(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.all = load(TRAINS)
        cls.by = {t["no"]: t for t in cls.all}
        cls.stations = {s["code"]: s for s in load(ASSETS / "stations.json")}

    def test_format(self):
        self.assertEqual(len(self.by), len(self.all), "a train number is used twice")
        for t in self.all:
            self.assertRegex(t["no"], r"^\d{5}$")
            self.assertTrue(t["name"])
            self.assertIn(t["type"], TYPES)
            self.assertTrue(t["days"] is None or DAYS.match(t["days"]), t["no"])
            self.assertLessEqual(set(t["classes"]), CLASSES, t["no"])
            self.assertRegex(t["validFrom"], DATE)
            self.assertRegex(t["src"], r"^tag20\d\d:")
            self.assertGreaterEqual(len(t["stops"]), 2)
            codes = [s["c"] for s in t["stops"]]
            self.assertEqual(len(set(codes)), len(codes), t["no"])
            for c in codes:
                self.assertIn(c, self.stations, t["no"])

    def test_times_only_go_forward(self):
        for t in self.all:
            stops, last = t["stops"], -1
            self.assertIsNone(stops[0]["a"], t["no"])
            self.assertIsNone(stops[-1]["d"], t["no"])
            self.assertTrue(0 <= stops[0]["d"] < 1440, t["no"])
            for s in stops:
                self.assertTrue(s["a"] is not None or s["d"] is not None, (t["no"], s["c"]))
                for x in (s["a"], s["d"]):
                    if x is not None:
                        self.assertGreaterEqual(x, last, (t["no"], s["c"]))
                        last = x
            self.assertLess(last, 5 * 1440, t["no"])
            far = [s["km"] for s in stops if s["km"] is not None]
            self.assertEqual(far, sorted(far), t["no"])

    def test_every_home_train_has_a_route(self):
        """Follow each train that serves Tamil Nadu along the track; list printed lengths that differ."""
        r, nodes = router(), load(ASSETS / "lines.json")["nodes"]
        missing, routed, compared, beyond, off = set(), 0, 0, 0, {}
        for t in self.all:
            stops = t["stops"]
            if not any(self.stations[s["c"]]["state"] in ("TN", "PY") for s in stops):
                continue
            for p, q in zip(stops, stops[1:]):
                if p["c"] not in nodes or q["c"] not in nodes:
                    beyond += 1             # north of the map; the station itself is still known
                    self.assertFalse({self.stations[x["c"]]["state"] for x in (p, q)} <= {"TN", "PY"}, t["no"])
                    continue
                way = r.route(p["c"], q["c"])
                if not way:
                    missing.add((t["no"], p["c"], q["c"]))
                    continue
                routed += 1
                if p["km"] is not None and q["km"] is not None:
                    compared += 1
                    printed = q["km"] - p["km"]
                    if abs(way[0] - printed) > max(LONGEST_LEG_MARGIN * printed, 3):
                        off.setdefault((p["c"], q["c"], round(printed), round(way[0])), []).append(t["no"])
        REPORT.append(f"Routes: {routed} legs of Tamil Nadu trains follow the track, {beyond} lie beyond the map. "
                      f"{compared} legs have a printed length; {len(off)} differ by more than 8 percent (and 3 km).")
        REPORT.extend(f"  {a} to {b}: printed {x} km, track {y} km ({', '.join(n[:3])})"
                      for (a, b, x, y), n in sorted(off.items()))
        log = load(OUT_PRIVATE / "trains_notes.json")["log"].get("kilometres do not fit the track", [])
        legs = {}
        for line in log:
            legs.setdefault(line.split(" ", 1)[1], []).append(line.split(" ", 1)[0])
        REPORT.append(f"The build had already left out the printed km of {len(log)} trains from the point "
                      f"where they do not fit the track ({len(legs)} places):")
        REPORT.extend(f"  {leg} ({', '.join(n[:4])})" for leg, n in sorted(legs.items()))
        self.assertEqual(missing, set())

    def test_speeds(self):
        r = router()
        for t in self.all:
            for p, q in zip(t["stops"], t["stops"][1:]):
                if not {self.stations[x["c"]]["state"] for x in (p, q)} <= {"TN", "PY"}:
                    continue
                leave = p["d"] if p["d"] is not None else p["a"]
                reach = q["a"] if q["a"] is not None else q["d"]
                far = r.route(p["c"], q["c"])[0]
                if far > 15:        # shorter hops are blurred by times rounded to five minutes
                    self.assertLess(far / max((reach - leave) / 60, 0.01), 125, (t["no"], p["c"], q["c"]))

    def test_times_read_by_eye(self):
        """Exact times of trains that a reader typed from pictures of the pages."""
        self.assertTrue(EXPECTED.exists(), "expected_times.json is missing from the cache")
        expected = load(EXPECTED)
        self.assertGreaterEqual(len(expected), 10)
        stops = 0
        for no, want in expected.items():
            t = self.by[no]
            self.assertEqual(t["days"], want["days"], no)
            have = {s["c"]: (s["a"], s["d"]) for s in t["stops"]}
            # 16128 was read from Thiruvananthapuram on, so its day count starts there
            first = want["stops"][0]
            shift = (have[first[0]][1] or 0) // 1440 * 1440
            for c, a, d in want["stops"]:
                a, d = (None if x is None else x + shift for x in (a, d))
                got = have[c]
                self.assertEqual([x for x in got if x is not None], [x for x in (a, d) if x is not None], (no, c))
                stops += 1
        REPORT.append(f"Times read by eye: {len(expected)} trains, {stops} stops, all equal.")


if __name__ == "__main__":
    result = unittest.main(argv=[sys.argv[0]], verbosity=1, exit=False).result
    print("\n".join(REPORT))
    if not TRAINS.exists():
        print("NOT CHECKED: the train timetable (data/cache/out/trains.json is not on this PC).")
    sys.exit(not result.wasSuccessful())
