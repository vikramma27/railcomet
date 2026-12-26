"""Shared helpers for the data scripts. Standard library only."""
import json
import math
from pathlib import Path

DATA = Path(__file__).resolve().parent
REPO = DATA.parent
CACHE = DATA / "cache"
OSM = CACHE / "osm"
TAG = CACHE / "tag2026"
OUT_PRIVATE = CACHE / "out"          # git-ignored: anything whose source forbids republishing
ASSETS = REPO / "app" / "src" / "main" / "assets" / "rail"
USER_AGENT = "railcomet-data/1.0"

STATES_HOME = ("TN", "PY")


def load(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def save(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(value, ensure_ascii=False, separators=(",", ":"))
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print(f"wrote {path.name}: {len(text.encode('utf-8')) / 1024:.0f} KB")


def km(a, b):
    """Great-circle distance in km between two (lat, lon) points."""
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 6371.0088 * 2 * math.asin(math.sqrt(h))


def osm_point(e):
    if "lat" in e:
        return e["lat"], e["lon"]
    c = e.get("center")
    return (c["lat"], c["lon"]) if c else None
