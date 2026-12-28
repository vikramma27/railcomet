"""Download the raw sources into data/cache/ (git-ignored).

  python -I data/fetch.py osm     OpenStreetMap, through the public Overpass API
  python -I data/fetch.py facilities   one of its layers by name
  python -I data/fetch.py bus     Chennai's buses, from the open ChennaiGTFS repository
  python -I data/fetch.py tag     "Trains at a Glance" table PDFs (private use only, see README)

A file that is already there is not fetched again: delete it to refresh it.
"""
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import CACHE, OSM, TAG, USER_AGENT  # noqa: E402

OVERPASS = "https://overpass-api.de/api/interpreter"
QUERIES = {
    "tn_stations": """[out:json][timeout:300];
area["ISO3166-2"="IN-TN"][admin_level=4]->.tn;
area["ISO3166-2"="IN-PY"][admin_level=4]->.py;
(
 nwr["railway"~"^(station|halt|stop)$"](area.tn);
 nwr["railway"~"^(station|halt|stop)$"](area.py);
);
out center tags;""",
    "india_stations": """[out:json][timeout:600];
nwr["railway"~"^(station|halt)$"](6.5,68.0,35.7,97.5);
out center tags;""",
    "states": """[out:json][timeout:600];
area["ISO3166-2"~"^IN-"][admin_level=4]->.s;
foreach.s->.a(
  .a out tags;
  nwr["railway"~"^(station|halt)$"](area.a);
  out ids;
);""",
    "rails": """[out:json][timeout:600][maxsize:1500000000];
way["railway"~"^(rail|narrow_gauge|light_rail)$"](8.0,74.4,16.8,81.0);
out body;
>;
out skel qt;""",
    "metro": """[out:json][timeout:300];
(
 relation["route"~"^(subway|light_rail)$"](12.7,79.9,13.4,80.4);
 nwr["railway"~"^(station|stop)$"]["station"="subway"](12.7,79.9,13.4,80.4);
 way["railway"="subway"](12.7,79.9,13.4,80.4);
);
out center tags;
relation["route"="subway"](12.7,79.9,13.4,80.4);
out body;""",
    "metro_stops": """[out:json][timeout:180];
relation["route"="subway"](12.7,79.9,13.4,80.4);
node(r);
out body;""",
    # What is around the local stations: platforms, ways over the tracks, lifts, moving stairs, toilets, parking, buses.
    "facilities": """[out:json][timeout:170][bbox:12.6,79.6,13.5,80.4];
node["railway"~"^(station|halt)$"]["station"!="subway"]->.s;
(
 way(around.s:200)["railway"="platform"];
 node(around.s:200)["railway"="subway_entrance"];
 way(around.s:150)["highway"~"^(footway|steps)$"]["bridge"];
 way(around.s:150)["highway"~"^(footway|steps)$"]["tunnel"];
 way(around.s:150)["conveying"];
 node(around.s:150)["highway"="elevator"];
 nwr(around.s:200)["amenity"~"^(toilets|parking|bicycle_parking|motorcycle_parking|drinking_water)$"];
 nwr(around.s:400)["amenity"="bus_station"];
);
out center tags;""",
    "suburban_routes": """[out:json][timeout:180];
relation["route"~"^(train|railway|light_rail)$"](12.4,79.5,13.5,80.4);
out body;""",
}

# Station codes, Tamil labels and positions, to fill gaps in and cross-check OSM (licence CC0)
WIKIDATA = "https://query.wikidata.org/sparql"
WIKIDATA_QUERY = """SELECT ?s ?code ?coord ?en ?ta WHERE {
  ?s wdt:P5696 ?code; wdt:P625 ?coord.
  OPTIONAL { ?s rdfs:label ?en. FILTER(LANG(?en)="en") }
  OPTIONAL { ?s rdfs:label ?ta. FILTER(LANG(?ta)="ta") }
}"""

BUS = "https://github.com/ungalsoththu/ChennaiGTFS/raw/main/data/mtc-gtfs.zip"  # ODbL

TAG_BASE = "https://rb.indianrailways.gov.in/uploads/directorate/coaching/TAG_2026/"
TAG_TABLES = 97
TAG_EXTRA = ("How2Read", "Station_Code_Index", "TableNumberIndex", "Train_Name_Index",
             "VandeBharatTrains", "Amrit_Bharat_Trains", "Duronto_Exp", "Humsafar_Exp",
             "Janshatabdi_Exp", "Shatabdi_Exp", "Rajdhani_Exp", "TOD_Special_Trains",
             "AntyodayTrains", "YuvaTejas_Uday_GatimanTrains", "Sampark_Kranti_Exp", "DD")


def get(url, target, data=None):
    if target.exists() and target.stat().st_size:
        return
    request = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=900) as r:
        body = r.read()
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(body)
    print(f"{target.name}: {len(body) / 1024:.0f} KB")
    time.sleep(1)


def main(what):
    if what in QUERIES:
        get(OVERPASS, OSM / f"{what}.json", urllib.parse.urlencode({"data": QUERIES[what]}).encode())
    if what in ("bus", "all"):
        get(BUS, CACHE / "bus" / "mtc.zip")
    if what in ("osm", "all"):
        for name, q in QUERIES.items():
            get(OVERPASS, OSM / f"{name}.json", urllib.parse.urlencode({"data": q}).encode())
        get(WIKIDATA + "?" + urllib.parse.urlencode({"query": WIKIDATA_QUERY, "format": "json"}),
            CACHE / "wikidata" / "stations.json")
    if what in ("tag", "all"):
        for name in [str(n) for n in range(1, TAG_TABLES + 1)] + list(TAG_EXTRA):
            try:
                get(TAG_BASE + name + ".pdf", TAG / f"{name}.pdf")
            except urllib.error.HTTPError as e:
                print(f"{name}.pdf: not available ({e.code})")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "all")
