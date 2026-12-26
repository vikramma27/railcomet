"""Build meta.json: where each data file comes from, how old it is and what is missing.

The app shows this under "Where the facts come from", so everything here is public. No train
time may appear in it: the timetable forbids reproducing them.
"""
import sys
from collections import Counter
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import ASSETS, OSM, OUT_PRIVATE, STATES_HOME, TAG, load, save  # noqa: E402

IST = timezone(timedelta(hours=5, minutes=30))
OSM_SOURCE = {
    "name": "OpenStreetMap", "url": "https://www.openstreetmap.org/copyright", "licence": "ODbL 1.0",
    "credit": "© OpenStreetMap contributors",
}
WIKIDATA_SOURCE = {
    "name": "Wikidata", "url": "https://www.wikidata.org/wiki/Wikidata:Licensing", "licence": "CC0 1.0",
    "credit": "Some station names and places from Wikidata",
}
TAG_SOURCE = {
    "name": "Trains at a Glance 2026, Ministry of Railways",
    "url": "https://rb.indianrailways.gov.in/uploads/directorate/coaching/TAG_2026/How2Read.pdf",
    "licence": "All rights reserved; reproduction needs written permission",
    "credit": "Trains at a Glance 2026, Indian Railways",
}
NO_COPY = ("Its own first pages reserve all rights and say that no part, train timings included, may be reproduced "
           "without written permission.")

# Kept as the build cannot find these out by itself
STATION_GAPS = [
    "Three stations have no railway code in OpenStreetMap: Puzhudivakkam, Adambakkam and Kateri. Their codes here "
    "start with OSM; never send those to a railway service.",
    "About 55 places around Tamil Nadu that only Wikidata lists as stations are left out, because it does not say "
    "whether they are still open.",
    "Kilambakkam is left out until a source confirms that trains stop there.",
    "Stations marked closed in OpenStreetMap are left out.",
    "Outside Tamil Nadu and Puducherry only stations used by the map or by trains that serve Tamil Nadu are listed.",
    "VMM (Valaramanikkam): Wikidata gives another name, so this one is not confirmed.",
]
LINE_GAPS = [
    "The map covers Tamil Nadu, Puducherry, Kerala and the main routes just beyond. Trains to the north leave it.",
    "Two pieces of track are not joined to the rest: the line towards Agastiyampalli, and HTK, NMGT and JSP.",
    "Lengths are measured along the drawn track, so they differ a little from the railway's own chargeable kilometres.",
]
TRAIN_GAPS = [
    "Mail and express trains only. Local passenger, MEMU and suburban trains are mostly not in the book.",
    "The book prints larger stops only; small stops of some trains are missing.",
    "The 2026 edition may be replaced on 1 January 2027. Compare with live data before relying on a time.",
    "Changes made after the book was printed are not in it.",
    "Monsoon timings of the Konkan line (10 June to 31 October) are not included.",
    "Fog-season cancellations printed for some northern trains are not included.",
    "Running days left open because the book contradicts itself: 12684, 16111, 16331, 16339, 16780, 17237, 17643, "
    "20924, 22536, 22826. The Nilgiri trains 56136 to 56143 have no running days in the book.",
    "Tables disagree about the running days of 11005, 12512, 12578, 15630, 15930, 16353, 16788, 20482, 20497, 20919, "
    "22475, 22497, 22503, 22504, 22664, 22833 and 22834; the days most tables give were taken.",
    "Stops left out because the printed time is impossible (train: station code): 12867 TNM; 16103 MV, KMU; 16752 KMU; "
    "22622 MNM; 20629 SC; 12604 SC; 22306 MDP; 22619 and 22815 VZM; 12624 CBE; 22671 KQN; 17408 VLR; 16367 CUPJ; "
    "12626 AGC; 12777 RRB; 12840 BHC; 12841 BBS, KUR; 22502 NOQ, NCB; 22852 BAM. The departure of 16525 from CBE is "
    "left out too.",
    "17421 and 17422: one table says Ernakulam Junction, another Ernakulam Town; Town was taken.",
    "22623 and 22624 run from and to Tambaram according to the index and the train name; one table says Egmore.",
    "12615 and 12616: the table says MGR Chennai Central, the index says Chennai Egmore; the table was taken.",
    "The book says that 12667, 16160, 16175 and 16176 use Tambaram instead of Chennai Egmore for the time being. 16160 "
    "is still listed to Egmore, as in the table.",
    "16112: the table stops at Villupuram although the train goes to Tirupati.",
    "20481 and 20482: the stop at Sogaria is missing because no station code was found.",
    "Printed kilometres that do not fit the track are left out.",
    "Left out: special trains run on demand (02197, 02198, 05073, 05074, 09419, 09420) and trains the book lists as "
    "not yet started (16621, 16622, 19421).",
]
TRAIN_CHECKS = [
    "28 trains were compared stop by stop with pictures of the printed pages and all agreed: {trains}. "
    "For 16127 and 16128 only the part between Chennai and Thiruvananthapuram was compared.",
    "All other trains were checked only by program: order of times, speed along the track, both directions and "
    "agreement between tables.",
]
STATION_CHECKS = ["By program: codes, places inside India, no two Tamil Nadu stations on one spot. Tamil names were "
                  "copied from the sources and not proof-read."]
LINE_CHECKS = ["By program: every Tamil Nadu train of the timetable finds a way along the track, and known distances "
               "such as Chennai Egmore to Madurai fit."]
TRANSIT_CHECKS = ["The order of stations was compared with OpenStreetMap's route relations. "
                  "Not compared with the operator's own map."]


def day(path):
    """The Indian date on which a cached file was fetched."""
    stamp = load(path).get("osm3s", {}).get("timestamp_osm_base") if path.suffix == ".json" else None
    when = datetime.fromisoformat(stamp.replace("Z", "+00:00")) if stamp else datetime.fromtimestamp(path.stat().st_mtime, IST)
    return when.astimezone(IST).date().isoformat()


def main():
    stations, net = load(ASSETS / "stations.json"), load(ASSETS / "lines.json")
    suburban, metro = load(ASSETS / "suburban.json"), load(ASSETS / "metro.json")
    old = load(ASSETS / "meta.json")["files"].get("trains.json") if (ASSETS / "meta.json").exists() else None
    home = [s for s in stations if s["state"] in STATES_HOME]
    osm_day = day(OSM / "tn_stations.json")
    no_ta = sum(1 for s in home if not s["ta"])
    files = {
        "stations.json": {
            "shipped": True, "sources": [OSM_SOURCE, WIKIDATA_SOURCE], "fetched": osm_day, "validFrom": osm_day,
            "counts": {"stations": len(stations), "tamilNaduAndPuducherry": len(home), "withTamilName": len(home) - no_ta},
            "gaps": [f"{no_ta} stations in Tamil Nadu and Puducherry have no Tamil name in the sources."] + STATION_GAPS,
            "checks": STATION_CHECKS,
        },
        "lines.json": {
            "shipped": True, "sources": [OSM_SOURCE], "fetched": day(OSM / "rails.json"),
            "validFrom": day(OSM / "rails.json"),
            "counts": {"links": len(net["edges"]), "stations": len(net["nodes"]),
                       "km": round(sum(e["km"] for e in net["edges"]))},
            "gaps": LINE_GAPS, "checks": LINE_CHECKS,
        },
        "suburban.json": {
            "shipped": True, "sources": [OSM_SOURCE], "fetched": day(OSM / "suburban_routes.json"), "validFrom": None,
            "counts": {"lines": len(suburban["lines"]), "services": len(suburban["services"])},
            "gaps": [suburban["note"]], "checks": TRANSIT_CHECKS,
        },
        "metro.json": {
            "shipped": True, "sources": [OSM_SOURCE], "fetched": day(OSM / "metro.json"), "validFrom": None,
            "counts": {"lines": len(metro["lines"]), "stations": len(metro["stations"]),
                       "services": len(metro["services"])},
            "gaps": [metro["note"]], "checks": TRANSIT_CHECKS,
        },
    }
    if (OUT_PRIVATE / "trains.json").exists():
        trains = load(OUT_PRIVATE / "trains.json")
        expected = load(TAG / "expected_times.json")
        files["trains.json"] = {
            "shipped": False,
            "why": "Not part of the public app. " + NO_COPY + " Train times come from the live sources instead.",
            "sources": [TAG_SOURCE], "fetched": day(TAG / "How2Read.pdf"),
            "validFrom": Counter(t["validFrom"] for t in trains).most_common(1)[0][0],
            "counts": {"trains": len(trains), "stops": sum(len(t["stops"]) for t in trains)},
            "gaps": TRAIN_GAPS, "checks": [c.format(trains=", ".join(sorted(expected))) for c in TRAIN_CHECKS],
        }
    elif old:
        files["trains.json"] = old          # this PC has no copy of the timetable: keep what was known
    save(ASSETS / "meta.json", {"built": datetime.now(IST).date().isoformat(), "files": files})


if __name__ == "__main__":
    main()
