"""Build stations.json from OpenStreetMap, with gaps filled from Wikidata.

Holds every open station and halt in Tamil Nadu and Puducherry, every station a
train in trains.json uses, and every station that is a node in lines.json.
"""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import ASSETS, CACHE, OSM, OUT_PRIVATE, STATES_HOME, km, load, osm_point, save  # noqa: E402

CLOSED = re.compile(r"closed|non[-_ ]?operational|abandoned|disused", re.I)
CODE = re.compile(r"^[A-Z]{1,5}$")

# Stations that are really on the ground and served, but have no railway code in OSM.
# The key is made from the OSM number, so it can never be mistaken for a real code.
# Built but not confirmed open: OSM still marks it as under construction, and a news report of
# August 2026 only expected it "around Deepavali". Remove it from here once trains stop there.
NOT_OPEN = {"KKBT"}
UNCODED_KEEP = {("node", 5311755243), ("node", 5311755244), ("node", 6027050751)}


def _states():
    where, current = {}, None
    for e in load(OSM / "states.json")["elements"]:
        if e["type"] == "area":
            current = e["tags"]["ISO3166-2"][3:]
        elif current:
            # Puducherry's districts lie inside other states: the smaller area wins
            if where.get((e["type"], e["id"])) != "PY":
                where[e["type"], e["id"]] = current
    return where


def is_metro(t):
    if t.get("station") in ("subway", "monorail") or t.get("subway") == "yes":
        return True
    return bool(re.search(r"metro(?!politan)|monorail|RRTS", t.get("network", ""), re.I))


# Short names in everyday and official use, for objects whose OSM name is ceremonial
SHORT_NAME = {"SBC": "KSR Bengaluru", "MAS": "MGR Chennai Central", "MS": "Chennai Egmore",
              "TPJ": "Tiruchchirappalli Junction", "CGL": "Chengalpattu Junction",
              "MASS": "Chennai Central Suburban",
              # places whose OSM name is an old or ceremonial one, given as railways and timetables now write them
              "VM": "Villupuram Junction", "VPT": "Virudunagar Junction", "UAM": "Udagamandalam",
              "SMVB": "SMVT Bengaluru", "BNC": "Bengaluru Cantt.", "MYS": "Mysuru Junction", "UBL": "Hubballi Junction",
              "NZM": "Hazrat Nizamuddin", "PCOI": "Prayagraj Chheoki Junction", "SCL": "Silchar",
              "DDU": "Pt. Deen Dayal Upadhyaya Junction", "EKNR": "Ekta Nagar", "SMET": "Shivamogga Town",
              "BSBS": "Banaras", "BSB": "Varanasi Junction", "AMLA": "Amla Junction", "CRJ": "Chittaranjan",
              "MCTM": "Martyr Captain Tushar Mahajan", "MBDP": "Maa Belha Devi Dham Pratapgarh Junction",
              "HYB": "Hyderabad", "FZR": "Firozpur Cantt.", "SRR": "Shoranur Junction"}
# Words that only say "this is a station". Junction, Town, Terminus, Central, Halt and Road stay.
CLUTTER = re.compile(r"[\s,.-]+(((Rail?i?way|Rly|Train)\.?\s+)?(Station|Stn|Sta)\.?|Rail?i?way|Rly\.?|R\.?\s?S\.?)$", re.I)


def _name(t):
    name = t.get("name:en") or t.get("name") or ""
    if ";" in t.get("name", ""):          # two things tagged on one point
        name = t["name"].split(";")[0]
    if len(name) > 30:                    # e.g. the full ceremonial name of Chennai Central
        name = t.get("int_name") or t.get("alt_name") or name
    return clean(name)


def clean(name):
    name = re.sub(r"\s+", " ", name).strip()
    while CLUTTER.search(name):
        name = CLUTTER.sub("", name).strip()
    return name


def clean_ta(name):
    name = re.sub(r"\s+", " ", name or "").strip()
    if not re.search(r"[\u0b80-\u0bff]", name):
        return None          # some objects hold a Telugu or Hindi name in the Tamil field
    short = TA_SUFFIX.sub("", name).strip()
    if short != name and re.search(r"[கசதப]்$", short):
        return None          # the word was joined to "station"; cutting it leaves a broken form
    return short or None


# Stations that OSM does not show as a station object, taken whole from Wikidata because
# trains or Chennai suburban lines use them.
FROM_WIKIDATA = {
    "KPD": ("Katpadi Junction", "TN"), "MASS": ("Chennai Central Suburban", "TN"),
    "AIPP": ("Athipattu Pudhunagar", "TN"), "PRES": ("Pattabiram East Depot", "TN"),
    "BZU": ("Betul", "MP"), "HBD": ("Narmadapuram", "MP"), "SV": ("Siwan Junction", "BR"),
}
TA_SUFFIX = re.compile(r"\s*((தொடருந்து|தொடர்வண்டி|இரயில்வே|ரயில்வே|இரயில்|ரயில்|புகைவண்டி|புகையிரத)\s*)?(நிலையம்|நிலயம்|ஸ்டேஷன்)\s*$")


def wikidata():
    """{code: (point, English label, Tamil label)}"""
    out = {}
    for r in load(CACHE / "wikidata" / "stations.json")["results"]["bindings"]:
        m = re.match(r"Point\(([-\d.]+) ([-\d.]+)\)", r["coord"]["value"])
        if m:
            ta = r.get("ta", {}).get("value")
            out.setdefault(r["code"]["value"].strip().upper(),
                           ((float(m[2]), float(m[1])), r.get("en", {}).get("value", ""),
                            clean_ta(ta)))
    return out


def all_stations():
    """Every coded, open, non-metro station OSM knows in India: {code: record}."""
    where, wiki = _states(), wikidata()
    seen, best, uncoded = set(), {}, []
    elements = load(OSM / "tn_stations.json")["elements"] + load(OSM / "india_stations.json")["elements"]
    for e in elements:
        key = (e["type"], e["id"])
        t = e.get("tags", {})
        if key in seen or t.get("railway") not in ("station", "halt") or is_metro(t):
            continue
        seen.add(key)
        state, point = where.get(key), osm_point(e)
        if not state or not point:
            continue
        if any(CLOSED.search(t.get(k, "")) for k in ("status", "operational_status")) or t.get("disused") == "yes":
            continue
        code = (t.get("ref") or t.get("railway:ref") or "").strip().upper()
        if code in NOT_OPEN:
            continue
        if not CODE.match(code):
            if key not in UNCODED_KEEP:
                uncoded.append((point, t, state))
                continue
            code = f"OSM{e['id']}"
        elif code in wiki and km(wiki[code][0], point) > 100:
            # a mistyped code: take the code Wikidata gives to this very spot, if the names agree
            here = [c for c, (p, en, _) in wiki.items() if km(p, point) < 1.5
                    and en.lower().split()[:1] == _name(t).lower().split()[:1]]
            code = here[0] if len(here) == 1 else code
        rec = {"code": code, "name": _name(t), "ta": clean_ta(t.get("name:ta")),
               "lat": round(point[0], 5), "lon": round(point[1], 5), "state": state, "src": "osm"}
        if not rec["name"]:
            continue
        # When OSM holds two objects with one code, prefer the main-line one with more names
        score = (t.get("network") in ("IR", "SR", "Indian Railways"), bool(rec["ta"]), len(t))
        if code not in best or score > best[code][0]:
            best[code] = (score, rec)
    out = {c: r for c, (_, r) in best.items()}
    # OSM stations without a code, where Wikidata has a coded station on the same spot
    for point, t, state in uncoded:
        if t.get("train") != "yes" and t.get("network") not in ("IR", "SR"):
            continue
        here = [c for c, (p, en, _) in wiki.items() if c not in out and km(p, point) < 0.5
                and en[:4].lower() == _name(t)[:4].lower() and "High Speed" not in t.get("name", "")]
        if len(here) == 1 and _name(t):
            out[here[0]] = {"code": here[0], "name": _name(t), "ta": clean_ta(t.get("name:ta")),
                            "lat": round(point[0], 5), "lon": round(point[1], 5), "state": state, "src": "osm"}
    for code, (name, state) in FROM_WIKIDATA.items():
        if code not in out:
            p = wiki[code][0]
            out[code] = {"code": code, "name": name, "ta": None, "lat": round(p[0], 5),
                         "lon": round(p[1], 5), "state": state, "src": "wikidata"}
    for code, r in out.items():
        if code == "VMM":
            continue            # Wikidata puts the name of another place here, so its Tamil name is not used
        r["name"] = SHORT_NAME.get(code, r["name"])
        if code == "MASS":          # both live services and the tickets call the local trains' building this
            r["ta"] = "சென்னை சென்ட்ரல் புறநகர்"
        if not r["ta"] and code in wiki and km(wiki[code][0], (r["lat"], r["lon"])) < 15:
            r["ta"] = wiki[code][2]
    return out


def clashes():
    """Codes that OSM gives to two different places more than 3 km apart."""
    where, by = _states(), {}
    for e in load(OSM / "india_stations.json")["elements"]:
        t = e.get("tags", {})
        code = (t.get("ref") or t.get("railway:ref") or "").upper()
        p = osm_point(e)
        if CODE.match(code) and p and not is_metro(t) and (e["type"], e["id"]) in where:
            by.setdefault(code, []).append((p, t.get("name")))
    return {c: [n for _, n in l] for c, l in by.items()
            if len(l) > 1 and max(km(a[0], b[0]) for a in l for b in l) > 3}


def main():
    every = all_stations()
    want = {c for c, r in every.items() if r["state"] in STATES_HOME}
    home = len(want)
    trains = OUT_PRIVATE / "trains.json"
    if trains.exists():
        want |= {s["c"] for t in load(trains) for s in t["stops"]}
    lines = ASSETS / "lines.json"
    if lines.exists():
        want |= set(load(lines)["nodes"])
    missing = sorted(c for c in want if c not in every)
    if missing:
        raise SystemExit(f"no OSM station for codes {missing}")
    out = sorted((every[c] for c in want), key=lambda r: r["code"])
    save(ASSETS / "stations.json", out)
    ta = sum(1 for r in out if r["ta"] and r["state"] in STATES_HOME)
    print(f"{len(out)} stations, {home} in Tamil Nadu and Puducherry, {ta} of those with a Tamil name")


if __name__ == "__main__":
    main()
