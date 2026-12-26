"""Match station names as printed in "Trains at a Glance" to station codes."""
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import OUT_PRIVATE, TAG, km, load, save  # noqa: E402
import build_stations  # noqa: E402

DROP = re.compile(r"\b(JN|JUNCTION|JUNC|RAILWAY STATION|STATION|HALT)\b")


def norm(name):
    s = name.upper().replace("\u00ad", "").replace("&", " AND ")
    s = re.sub(r"^\d+\s*/?\s*", "", s)
    s = re.sub(r"\([^)]*\)", lambda m: " T " if m[0].strip("()").strip() in ("T", "TERMINUS") else " ", s)
    s = s.replace("TERMINAL", " T ").replace("TERMINUS", " T ")
    s = DROP.sub(" ", s)
    s = re.sub(r"\bCANTT?\b\.?|\bCANTONMENT\b", "CANTT", s)
    s = re.sub(r"\bRD\b\.?", "ROAD", s)
    return re.sub(r"[^A-Z0-9]+", "", s)


# Printed spelling -> code. Only names that the station code index, OSM and Wikidata do
# not settle by themselves; each was checked by its place in the table and on the map.
ALIASES = {
    "SIRMVISHVESVARAYAT": "SMVB", "SIRMVISHVESVARAYATBENGALURU": "SMVB", "SIRMVISHVESVARAYATBENGLURU": "SMVB",
    "SIRMVISHVESWARAYAT": "SMVB", "SIRMVISHWESHWARAIAHTBENGALURU": "SMVB", "SMVTBENGALURU": "SMVB",
    "KSRBANGALURU": "SBC", "KSRBENGALURU": "SBC", "DRMGRCHENNAICENTRAL": "MAS", "MGRCHENNAICENTRAL": "MAS",
    "ARAKKONAMA": "AJJ", "VIRDUNAGAR": "VPT", "VILLUPURAMJN": "VM", "VILLUPURAM": "VM",
    "TIRUCHICHIRAPPALLI": "TPJ", "KANIYAKUMARI": "CAPE", "KANNIYAKUMARI": "CAPE", "KOCHUVELLI": "TVCN", "KCVL": "TVCN",
    "CUDDAPPAH": "HX", "CUDDAPAH": "HX", "NIZAMUDDIN": "NZM", "HNIZAMUDDIN": "NZM", "PRAYAGRAJCHEOKI": "PCOI",
    "SURATKAL": "SL", "BOLPUR": "BHP", "SIRPURKHAGAZNAGAR": "SKZR", "VIRANGNALAXMIBAIJHANSI": "VGLJ",
    "SAMAKHIYALI": "SIOB", "MAHABUBNAGAR": "MBNR", "RAJAMUNDRY": "RJY", "NARSAPUR": "NS",
    "SRISATHYASAIPRASHANTINILAYAM": "SSPN", "KANPUR": "CNB", "MIRYALGUDA": "MRGA", "CHERLAPALLI": "CHZ",
    "SSSHUBBALLI": "UBL", "SSSHUBLI": "UBL", "VIRNGANALAXMIBAIJHANSI": "VGLJ", "VIRANGANALAXMIBAIJHANSI": "VGLJ",
    "MAABELHADEVIDHAMPRATAPGARH": "MBDP", "LUCKNOWLUCKNOW": "LKO", "MIDNAPUR": "MDN", "NEWCOOCHBEHER": "NCB",
    "MARTYRCAPTAINTUSHARMAHAJAN": "MCTM", "TIRUVARUR": "TVR", "MADANAPALLIROAD": "MPL", "GUWAHATIA": "GHY",
    "LUMDINGA": "LMG", "AGARTALAA": "AGTL", "SILCHARA": "SCL", "BADARPURA": "BPB", "NEWDHAFLONG": "NHLG",
    "NEWAKARIMGANJD": "NKMG", "DHARMANDAGAR": "DMR",
    "NEWBONGAIGOAN": "NBQ", "BENGALURU": "SBC",
    "KARAIKKAL": "KIK", "KARAIKUDI": "KKDI", "CHERAPALLI": "CHZ", "CHENNAIEAMORE": "MS", "METTUPALAVAM": "MTP",
    "SHIVMOGGATOWN": "SMET", "THIRUVANTHAPURAMCENTRAL": "TVC", "MURUDESHWAR": "MRDW", "SMVTBENGLURU": "SMVB",
    "MANGALORE": "MAQ", "CHHATRAPATISHIVAJIMAHARAJT": "CSMT", "PUDUCHERY": "PDY", "RAMESHWARAM": "RMM",
    "MAYALADUTURAI": "MV", "PALGHATTOWN": "PGTN", "KAKINADA": "CCT", "FIROZPUR": "FZR", "BODINAYAKANUR": "BDNK",
    "CHENNAI": "MAS", "SSSHUBALLI": "UBL", "TAMBRAM": "TBM", "KSRBENGLURU": "SBC", "TATANAGARBANGRIPOSI": "TATA",
    "SMVTBENGALURUPURI": "SMVB", "SIRMVISVESVARAYATBENGALURU": "SMVB",
    "MAHABUBUBAD": "MABD", "SHIVAMOGGATOWN": "SMET", "MYSURU": "MYS", "NILAMBUR": "NIL",
}


def read_code_index():
    """The timetable's own list of station names and codes (needs PyMuPDF)."""
    import pymupdf
    out = {}
    for page in pymupdf.open(TAG / "Station_Code_Index.pdf"):
        words = page.get_text("words")
        heads = sorted(round(w[0]) for w in words if w[4] == "Code" and any(
            v[4] == "Name" and abs(v[1] - w[1]) < 2 and 0 < w[0] - v[0] < 90 for v in words))
        lines = defaultdict(list)
        for w in words:
            col = next((i for i, h in enumerate(heads) if w[0] < h + 22 and (i == 0 or w[0] > heads[i - 1] + 22)), None)
            if col is not None:
                lines[col, round((w[1] + w[3]) / 4)].append(w)
        for (col, _), ws in lines.items():
            ws.sort(key=lambda w: w[0])
            code, name = ws[-1][4], " ".join(w[4] for w in ws[:-1])
            if re.fullmatch(r"[A-Z]{1,5}", code) and name and ws[-1][0] > heads[col] - 12:
                out[name] = code
    save(OUT_PRIVATE / "tag_codes.json", out)
    return out


class Names:
    def __init__(self):
        self.stations = build_stations.all_stations()
        self.doubtful = {}
        f = OUT_PRIVATE / "tag_codes.json"
        self.index = load(f) if f.exists() else read_code_index()
        self.by_index = {norm(n): c for n, c in self.index.items()}
        self.by_osm = defaultdict(set)
        for c, r in self.stations.items():
            self.by_osm[norm(r["name"])].add(c)
        self.wiki = build_stations.wikidata()
        self.by_wiki = defaultdict(set)
        for c, (_, en, _) in self.wiki.items():
            self.by_wiki[norm(en)].add(c)

    def code(self, printed):
        """(code, how) or (None, reason)."""
        name = re.sub(r"\s+", " ", printed.strip(" .*#$@`"))
        if name in ALIASES:
            return ALIASES[name], "alias"
        if re.fullmatch(r"[A-Z]{2,5}", name) and (name in self.stations or name in self.wiki):
            return name, "code"
        k = norm(name)
        if not k:
            return None, "empty"
        if k in ALIASES:
            return ALIASES[k], "alias"
        # The printed code list has a few misprints, so a code from it must belong to a
        # station of that name on the map; otherwise the name itself decides.
        listed = self.by_index.get(k)
        if listed and self._agrees(k, listed):
            return listed, "index"
        for table, how in ((self.by_osm, "osm"), (self.by_wiki, "wikidata")):
            hit = table.get(k)
            if hit:
                return (next(iter(hit)), how) if len(hit) == 1 else (None, f"ambiguous {sorted(hit)}")
        if listed and self.point(listed):
            self.doubtful[name] = listed
            return listed, "index, name differs"
        return None, "unknown"

    def _agrees(self, k, code):
        names = []
        if code in self.stations:
            names.append(self.stations[code]["name"])
        if code in self.wiki:
            names.append(self.wiki[code][1])
        return any(norm(n)[:4] == k[:4] for n in names)

    def point(self, code):
        if code in self.stations:
            r = self.stations[code]
            return r["lat"], r["lon"]
        return self.wiki[code][0] if code in self.wiki else None


if __name__ == "__main__":
    index = read_code_index()
    names = Names()
    print(len(index), "names in the printed code list")
    # does the printed list agree with the map?
    for n, c in sorted(index.items()):
        if c not in names.stations and c not in names.wiki:
            print("  code not on the map:", n, c)
        else:
            got = names.stations.get(c, {}).get("name") or names.wiki[c][1]
            if norm(got)[:3] != norm(n)[:3]:
                print("  name differs:", n, c, "| map says", got)
