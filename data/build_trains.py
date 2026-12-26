"""Build trains.json from the columns read out of "Trains at a Glance 2026".

PRIVATE OUTPUT. The timetable's own "How to read" page reserves all rights and says no
part of it, train timings included, may be reproduced without written permission. The
result is therefore written to data/cache/out/, which git ignores.

  python data/build_trains.py             build data/cache/out/trains.json
  python data/build_trains.py --install   also copy it into the app's assets on this PC
"""
import re
import shutil
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import ASSETS, OUT_PRIVATE, TAG, km, load, save  # noqa: E402
from build_lines import Router  # noqa: E402
from station_names import Names  # noqa: E402

DAY = 1440
VALID_FROM = "2026-01-01"
# Dates printed in footnotes
VALID_FROM_TRAIN = {"20677": "2026-01-12", "20678": "2026-01-12"}
# Columns left out: table 8 still shows 20677 ending at Vijayawada, table 7 has the later version;
# table 7A prints 17654 with the days of 17656 and other times than table 71
OLD_COPY = {("20677", "8"), ("20678", "8"), ("17654", "7")}
# Printed times that cannot be right. Each was looked at on the page itself.
MISPRINTS = {
    "12867": {"TNM"},           # Tiruvannamalai impossibly soon after Vellore
    "16103": {"MV", "KMU"},     # Mayiladuturai too soon after Cuddalore Port, and a station off its way
    "16752": {"KMU"},           # Kumbakonam impossibly soon after Thanjavur
    "22622": {"MNM"},           # Manamadurai impossibly soon after Madurai
    "20629": {"SC"},            # Secunderabad later than the next two stops
    "12604": {"SC"},            # a Secunderabad time before the boxed start at Charlapalli
    "16525": {"CBE d"},         # leaves Coimbatore after it has reached Tiruppur
    "22306": {"MDP"},
    # Table 86 has only an "Ernakulam Jn." row; table 70 names Ernakulam Town with the same times
    "17421": {"ERS"}, "17422": {"ERS"},
    "12624": {"CBE"},           # Coimbatore impossibly soon after Palakkad
    "22671": {"KQN"},           # from Tiruchchirappalli far faster than every other train
    "17408": {"VLR"},           # from Tiruvannamalai far faster than every other train
    "16367": {"CUPJ"},          # from Chidambaram far too fast
    "22619": {"VZM"}, "22815": {"VZM"},   # Warangal's times in the Vizianagaram row of table 42A
}
# The index, the train's own name and its running time say Tambaram; one table prints the end
# of the run in the Chennai Egmore row
MOVED_END = {"22623": ("MS", "TBM"), "22624": ("MS", "TBM")}
# Times and days typed from footnotes by hand. They are the book's own figures, so they stay in
# the private cache: {"clock": {train: minutes after midnight}, "days": {train: "1010100"}}.
# 20681: its printed arrival days hold one slip; the departure days fit those on which 20682 returns
HAND = load(TAG / "hand.json") if (TAG / "hand.json").exists() else {"clock": {}, "days": {}}
DAYS_BY_HAND = HAND["days"]
# Footnotes about trains that share a column: (first or last stop, stations not served)
SHARED = {"12521": ("last", "ERS", {"ERN"}), "12646": ("last", "ERS", set()),
          "12522": ("first", "ERS", set()), "12643": (None, None, {"JTJ"})}
# Footnote: "date of introduction will be notified later". Not known to run, so left out.
MARKED_NOT_STARTED = re.compile(r"introduc", re.I)

# Misspelt in the timetable's index; the tables themselves print these
PRINTED_NAMES = {"Che ran": "Cheran", "Nilqiri": "Nilgiri", "Pandivan": "Pandiyan", "Koynu": "Koyna", "Shabri": "Sabari"}
GENERIC = {"", "AC", "MAIL", "INTERCITY", "JAN SHATABDI", "SHATABDI", "VANDE BHARAT", "HUMSAFAR", "DURONTO", "GARIB RATH",
           "TEJAS", "AMRIT BHARAT", "ANTYODAYA", "AC DOUBLE DECKER", "DOUBLE DECKER", "RAJDHANI", "TEJAS RAJDHANI",
           "TOD", "LINK", "MEMU", "PASSENGER", "PASS", "WEEKLY", "AC WEEKLY", "TRI WEEKLY"}
TIME = re.compile(r"(?<!\d)(?<!\d\.)([01]?\d|2[0-4])[.:]([0-5]\d)(?!\d)")
WEEK = ["M", "TU", "W", "TH", "F", "SA", "SU"]


def times(text):
    return [(int(h) % 24) * 60 + int(m) for h, m in TIME.findall(text)]


def parse_days(text):
    """'M,W, F' -> '1010100'; None if the text is not a list of days."""
    t = text.upper().replace(".", " ").strip()
    if not t:
        return None
    if re.search(r"\bDAILY\b", t):
        return "1111111"
    minus = re.match(r"(EXCEPT|EXC|EX)\b", t)
    if minus:
        t = t[minus.end():]
    found = set()
    for w in re.findall(r"[A-Z]+", t):
        w = {"MON": "M", "TUE": "TU", "TUES": "TU", "WED": "W", "THU": "TH", "THUR": "TH", "FRI": "F",
             "FR": "F", "SAT": "SA", "SUN": "SU"}.get(w, w)
        if w not in WEEK:
            return None
        found.add(w)
    if not found:
        return None
    return "".join("1" if (d in found) != bool(minus) else "0" for d in WEEK)


def own_part(text, number, numbers):
    """The days of one train where a column is shared by two."""
    parts = [x for x in text.split("/") if x.strip()]
    if len(numbers) > 1 and len(parts) == len(numbers):
        return parts[numbers.index(number)]
    return text


def shift_days(days, by):
    by = by % 7
    return days[-by:] + days[:-by] if by else days


def parse_classes(text):
    t = text.upper().replace("3A(E)", "3E").replace("3A (E)", "3E")
    out = []
    for c in re.findall(r"1A|2A|3A|3E|SL|2S|CC|EC|EA|FC|VS|II", t):
        if c not in out:
            out.append(c)
    return out


def kind_of(name, shade, number):
    n = name.upper()
    for word, code in (("VANDE BHARAT", "VB"), ("RAJDHANI", "RAJ"), ("TEJAS", "TEJ"), ("DURONTO", "DUR"),
                       ("GARIB", "GR"), ("JAN SHATABDI", "JS"), ("JANSHATABDI", "JS"), ("HUMSAFAR", "HUM"),
                       ("HAMSAFAR", "HUM"), ("MEMU", "MEMU"), ("PASSENGER", "PAS"), ("AMRIT", "OTH")):
        if word in n:
            return code
    if number[0] == "5":
        return "PAS"
    if shade == "yellow" or number[:2] in ("12", "20", "22"):
        return "SF"
    return "EXP"


class Builder:
    def __init__(self):
        self.names = Names()
        self.data = load(OUT_PRIVATE / "columns.json")
        self.log = defaultdict(list)
        lines = ASSETS / "lines.json"
        net = load(lines) if lines.exists() else {"nodes": {}, "edges": []}
        self.mapped = set(net["nodes"])
        self.router = Router({(e["a"], e["b"]): e["km"] for e in net["edges"]}) if self.mapped else None
        self.dist = {}
        self.home = {c for c, r in self.names.stations.items() if r["state"] in ("TN", "PY")}
        self.index = {}
        for nums, a, b, name, tabs in load(TAG / "index.json"):
            pair = nums.split("/")
            self.index[pair[0]] = (a, b, name)
            if len(pair) > 1 and pair[1]:
                self.index[pair[1]] = (b, a, name)

    def check_km(self, number, stops):
        """Some tables print kilometres of two lines in one column. A figure that does not fit
        the length of the track is left out, with all that follow it."""
        if self.router is None:
            return
        cut, last = False, None
        for s in stops:
            if cut:
                s["km"] = None
            if s["km"] is None:
                continue
            if last and {last["c"], s["c"]} <= self.mapped:
                r = self.router.route(last["c"], s["c"], 900)
                step = s["km"] - last["km"]
                if r and abs(r[0] - step) > max(0.08 * r[0], 4):
                    self.log["kilometres do not fit the track"].append(
                        f"{number} {last['c']} {s['c']}: printed {step}, track {r[0]:.0f}")
                    s["km"], cut = None, True
                    continue
            last = s

    def gap(self, a, b):
        k = (a, b)
        if k not in self.dist:
            p, q = self.names.point(a), self.names.point(b)
            self.dist[k] = km(p, q) if p and q else 0.0
        return self.dist[k]

    # ---- one printed column -> ordered stops ------------------------------------------

    def segment(self, col):
        """Stops of one column as dicts {c, a, d, km, t}, times counted from its first stop's day."""
        main, notes, pending = [], [], []
        for x in col["cells"]:
            text = " / ".join(x["lines"])
            letters = re.sub(r"\u00ad\s*/?\s*|-\s*/\s*", "", " / ".join(pending + [text]))
            if re.search(r"[A-Za-z]", letters):
                if not times(letters):
                    pending.append(text)          # the rest of the note may be in the next cell
                    if re.search(r"\b[Vv]ia\b", letters):
                        pending = []
                    continue
                pending = []
                words = re.sub(r"[\d.:]+|[/#$*,]", " ", letters)
                arr = bool(re.search(r"\b(Arr|Arrival|ARR|A)\b", words))
                dep = bool(re.search(r"\b(Dep|Departure|DEP|Dept|D)\b", words))
                station = re.sub(r"\b(Arr|Arrival|ARR|Dep|Departure|DEP|Dept|A|D|[Vv]ia)\b", " ", words)
                station = re.sub(r"\s+", " ", station).strip()
                ts = times(letters)
                code, how = self.names.code(station or x["station"])
                if not code:
                    self.log["unknown station"].append(f"{col['src']} {col['numbers']}: {station or x['station']}")
                    continue
                stop = {"c": code, "km": None if station else x["km"], "a": None, "d": None}
                if len(ts) >= 2:
                    stop["a"], stop["d"] = ts[0], ts[1]
                elif arr and not dep:
                    stop["a"] = ts[0]
                elif dep and not arr:
                    stop["d"] = ts[0]
                else:
                    stop["one"] = ts[0]
                if station:
                    notes.append(stop)
                else:
                    main.append(stop)
                continue
            if pending:
                self.log["loose note"].append(f"{col['src']} {col['numbers']}: {' / '.join(pending)}")
                pending = []
            ts = times(text)
            if not ts:
                continue
            code, how = self.names.code(x["station"])
            if not code:
                self.log["unknown station"].append(f"{col['src']} {col['numbers']}: {x['station']}")
                continue
            if len(ts) > 2:
                self.log["more than two times"].append(f"{col['src']} {col['numbers']} {code}: {text}")
            stop = {"c": code, "km": x["km"], "a": None, "d": None}
            if len(ts) >= 2:
                a, d = (ts[1], ts[0]) if col["up"] else (ts[0], ts[1])
                if (d - a) % DAY > 720:
                    a, d = d, a
                stop["a"], stop["d"] = a, d
            elif x["mark"] == "a":
                stop["a"] = ts[0]
            elif x["mark"] == "d":
                stop["d"] = ts[0]
            else:
                stop["one"] = ts[0]
            main.append(stop)
        if not main and not notes:
            return []
        placed = self.place(main, col)
        for n in sorted(notes, key=lambda s: s["a"] is None or s["d"] is None):
            self.place_note(placed, n, col)
        # a station printed twice in one column
        out = []
        for s in placed:
            if out and out[-1]["c"] == s["c"] and s["t"] - out[-1]["t"] < 60:
                for k in ("a", "d", "km"):
                    out[-1][k] = out[-1][k] if out[-1][k] is not None else s[k]
                continue
            out.append(s)
        # single times: the first stop leaves, the last one arrives, others are departures
        for i, s in enumerate(out):
            if "one" in s:
                s["a" if i == len(out) - 1 and len(out) > 1 else "d"] = s.pop("one")
        if len(out) > 1:
            if out[-1]["a"] is None:
                out[-1]["a"], out[-1]["d"] = out[-1]["d"], None
            if out[0]["d"] is None:
                out[0]["a"], out[0]["d"] = None, out[0]["a"]
        base = out[0]["t"] // DAY * DAY
        for s in out:
            s["t"] -= base
        return out

    @staticmethod
    def first_time(s):
        return s["a"] if s["a"] is not None else s["d"] if s["d"] is not None else s["one"]

    def cost(self, stops):
        """How unlikely a run is: its length, plus fines for impossible speed and for idling."""
        total = 0.0
        for p, q in zip(stops, stops[1:]):
            far, hours = self.gap(p["c"], q["c"]), (q["t"] - p["t"]) / 60
            total += far
            if far > 8 and far > 120 * hours:
                total += 5 * (far - 120 * hours)
            idle = hours - far / 25 - 3
            if idle > 0:
                total += 25 * idle
        return total

    def settle(self, stops):
        """Move single stops, or everything before a stop, by whole days while that makes the run likelier."""
        cur = self.cost(stops)
        for _ in range(8):
            best = None
            for i in range(len(stops)):
                for k in (-3, -2, -1, 1, 2, 3):
                    tries = [[dict(s, t=s["t"] + k * DAY) if j == i else s for j, s in enumerate(stops)]]
                    if i:
                        tries.append([dict(s, t=s["t"] + k * DAY) if j < i else s for j, s in enumerate(stops)])
                    for trial in tries:
                        trial.sort(key=lambda x: x["t"])
                        c = self.cost(trial)
                        if c < cur - 30 and (best is None or c < best[0]):
                            best = (c, trial)
            if best is None:
                break
            cur, stops = best
        return stops

    def peak(self, stops, limit):
        """Legs faster than any train here can run: (excess, index)."""
        out = []
        for i, (p, q) in enumerate(zip(stops, stops[1:])):
            leave = p["t"] if p["d"] is None or p["a"] is None else p["t"] + (p["d"] - p["a"]) % DAY
            far = self.gap(p["c"], q["c"])
            v = far / max((q["t"] - leave) / 60, 0.01)
            if far > 9 and v > limit:
                out.append((v, i))
        return max(out) if out else None

    def drop_misprints(self, number, stops, limit):
        """A printed time that would need an impossible speed is left out and noted."""
        for _ in range(4):
            bad = self.peak(stops, limit)
            if not bad:
                break
            i = bad[1]
            fixes = []
            for j in (i, i + 1):
                s = stops[j]
                if s["a"] is not None and s["d"] is not None and (s["d"] - s["a"]) % DAY > 25:
                    k = "d" if j == i else "a"
                    gone = dict(s, **{k: None})
                    if k == "a":
                        gone["t"] = s["t"] + (s["d"] - s["a"]) % DAY
                    fixes.append(([*stops[:j], gone, *stops[j + 1:]], f"{s['c']} {k}"))
                else:
                    fixes.append(([*stops[:j], *stops[j + 1:]], s["c"]))
            good = [f for f in fixes if not self.peak(f[0], 95)] or \
                [min(fixes, key=lambda f: (self.peak(f[0], 1) or (0,))[0])]
            if len(good) == 2 and i == 0 or len(good) == 2 and i + 2 == len(stops):
                good = [good[1] if i == 0 else good[0]]       # keep the end of the run
            if len(good) == 2 and " " not in good[0][1] + good[1][1]:
                stops = [*stops[:i], *stops[i + 2:]]
                self.log["misprint dropped"].append(f"{number} {good[0][1]} and {good[1][1]}, one of them wrong, {bad[0]:.0f} km/h")
            else:
                f = good[0]
                stops = f[0]
                self.log["misprint dropped"].append(f"{number} {f[1]}, {bad[0]:.0f} km/h")
        return stops

    def place(self, stops, col):
        """Give every stop an absolute time. Rows are not always printed in running order,
        and a table may leave out a long middle part that another table shows."""
        out = []
        for s in stops:
            clock = self.first_time(s)
            if not out:
                out.append(dict(s, t=clock))
                continue
            last = out[-1]["t"]
            after = last + (clock - last) % DAY
            best = None
            for t in (after, after + DAY, after + 2 * DAY, after - DAY):
                trial = sorted(out + [dict(s, t=t)], key=lambda x: x["t"])
                c = self.cost(trial) + (40 if t < last else 0)
                if best is None or c < best[0] - 1e-6:
                    best = (c, t, trial)
            if best[1] < last:
                self.log["row printed out of order"].append(f"{col['src']} {col['numbers']} {s['c']}")
            out = best[2]
        return self.settle(out)

    def place_note(self, placed, n, col):
        """Fit a boxed note such as 'station, arrival, departure' where the train could really be."""
        base, best = self.first_time(n), None
        ends = self.ends(col)
        for k in range(-2, 5):
            t = base + k * DAY
            before = any(s["t"] <= t for s in placed)
            after = any(s["t"] > t for s in placed)
            if (n["a"] is not None and n["d"] is None and after) or (n["d"] is not None and n["a"] is None and before):
                continue
            if "one" in n and ((n["c"] == ends[0] and before) or (n["c"] == ends[1] and after)):
                continue
            trial = sorted(placed + [dict(n, t=t)], key=lambda x: x["t"])
            c = self.cost(trial)
            if best is None or c < best[0]:
                best = (c, trial)
        if best is None:
            self.log["note not placed"].append(f"{col['src']} {col['numbers']} {n}")
            return
        placed[:] = best[1]

    def ends(self, col):
        for n in col["numbers"]:
            if n in self.index:
                return [self.names.code(x)[0] for x in self.index[n][:2]]
        return [None, None]

    # ---- several columns -> one train -------------------------------------------------

    def merge(self, number, segs):
        """Join the parts of a train printed in different tables."""
        segs = [s for s in segs if s[1]]
        segs.sort(key=lambda s: -len(s[1]))
        base = [dict(s, src=segs[0][0]["src"]) for s in segs[0][1]]
        used, rest = [segs[0]], segs[1:]
        while rest:
            # the part that shares most stops with what is there comes next
            rest.sort(key=lambda s: -len({x["c"] for x in s[1]} & {x["c"] for x in base}))
            col, seg = rest.pop(0)
            at = {s["c"]: s for s in base}
            shared = {round((at[s["c"]]["t"] - s["t"]) / DAY) for s in seg if s["c"] in at}
            best = None
            for k in shared or range(-5, 6):
                extra = [dict(s, t=s["t"] + k * DAY, src=col["src"]) for s in seg if s["c"] not in at]
                trial = sorted(base + extra, key=lambda x: x["t"])
                c = self.cost(trial)
                if best is None or c < best[0]:
                    best = (c, trial)
            base = best[1]
            for s in seg:
                old = at.get(s["c"])
                if old is None:
                    continue
                for k in ("a", "d"):
                    if s[k] is None:
                        continue
                    if old[k] is None:
                        other = old["d" if k == "a" else "a"]
                        if other is not None and ((old["d"] or s["d"]) - (old["a"] or s["a"])) % DAY > 180:
                            self.log["tables disagree"].append(f"{number} {s['c']}: halves of {old['src']} and {col['src']} do not fit")
                            continue
                        old[k] = s[k]
                    elif old[k] != s[k]:
                        rank = [SOUTHERN.get(x.split(":")[0], 2) for x in (old["src"], col["src"])]
                        if s["c"] in self.home and rank[1] < rank[0]:
                            old[k], s[k] = s[k], old[k]
                            old["src"], col = col["src"], dict(col, src=old["src"])
                        self.log["tables disagree"].append(
                            f"{number} {s['c']} {k}: {hm(old[k])} in {old['src']}, {hm(s[k])} in {col['src']}")
            used.append((col, seg))
            for s in base:
                s["t"] = self.anchor(s)
            base.sort(key=lambda s: s["t"])
        for word in MISPRINTS.get(number, ()):
            code, _, part = word.partition(" ")
            for s in [s for s in base if s["c"] == code]:
                if part == "a":
                    s["t"] += (s["d"] - s["a"]) % DAY
                if part:
                    s[part] = None
                else:
                    base.remove(s)
            self.log["misprint dropped by hand"].append(f"{number} {word}")
        end, code, skip = SHARED.get(number, (None, None, ()))
        base = [s for s in base if s["c"] not in skip]
        clock = HAND["clock"].get(number)
        if end and clock is None:
            self.log["footnote time missing from hand.json"].append(number)
        elif end:
            i = next(i for i, s in enumerate(base) if s["c"] == code)
            near = min((base[i]["t"] // DAY * DAY + clock + k * DAY for k in (-1, 0, 1)), key=lambda t: abs(t - base[i]["t"]))
            base[i] = dict(base[i], t=near, a=clock if end == "last" else None, d=clock if end == "first" else None)
            base = base[:i + 1] if end == "last" else base[i:]
        if number in MOVED_END:
            old, new = MOVED_END[number]
            base = [dict(s, c=new, km=None) if s["c"] == old else s for s in base]
        base = self.settle(base)
        base = self.drop_misprints(number, base, 165 if self.fast else 130)
        start = base[0]["t"] // DAY * DAY
        for s in base:
            s["t"] -= start
        return base, [c for c, _ in used]

    def anchor(self, s):
        """Keep the day of t but use the arrival time once it is known."""
        first = s["a"] if s["a"] is not None else s["d"]
        if first is None:
            return s["t"]
        d = s["t"] // DAY
        return min((first + k * DAY for k in (d - 1, d, d + 1)), key=lambda t: abs(t - s["t"]))


def running_days(b, n, cols, stops, segs):
    """The days on which the train leaves its first stop, checked against the printed arrival days."""
    span = stops[-1]["t"] // DAY
    votes, notes = Counter(), []
    origin = {c["src"] for c, seg in segs if any(s["c"] == stops[0]["c"] for s in seg)}
    for c in cols:
        two = [own_part(x, n, c["numbers"]) for x in c["days"]][:2]
        if not two:
            continue
        sets = [[d for d in (parse_days(x), parse_days(re.sub(r"\bT\b", "Tu", x))) if d][:1] for x in two]
        p = sets[0][0] if sets[0] else None
        q = sets[1][0] if len(sets) > 1 and sets[1] else None
        if len(two) == 1 and p and re.search("arriv", c["day_labels"][0], re.I) and "Dep" not in c["day_labels"][0]:
            p, q = None, p
        home = 0.5 if c["src"] in origin else 0
        notes.append(f"{c['src']} {p}>{q}")
        if p and q and shift_days(p, span) == q:
            votes[p] += 2 + home
        elif p and q and shift_days(q, span) == p:
            votes[q] += 2 + home       # centre-column pages print arrival days on top on the right-hand side
        elif p:
            votes[p] += 1 + home
        elif q:
            votes[shift_days(q, -span)] += 0.5
    if not votes:
        b.log["no running days printed"].append(n)
        return None
    top = votes.most_common(2)
    if len(top) > 1:
        tie = top[0][1] - top[1][1] < 1 and top[0][1] < 2 or top[0][1] == top[1][1]
        b.log["running days disagree" + (", left open" if tie else "")].append(
            f"{n} span {span}: {', '.join(notes)} -> {None if tie else top[0][0]}")
        if tie:
            return None
    if n in DAYS_BY_HAND:
        return DAYS_BY_HAND[n]
    if top[0][1] < 2 and not any("None" in x for x in notes):
        # the only table contradicts itself: do not pretend to know
        b.log["arrival day does not fit, left open"].append(f"{n}: span {span}, {', '.join(notes)}")
        return None
    return top[0][0]


# The table of a region is taken before the tables of trains that only pass through it
SOUTHERN = {"21": 0, "69": 1, "86": 1}


def hm(t):
    return f"{t // 60 % 24:02d}.{t % 60:02d}"


def title(first, last, name, number):
    """A readable train name: its own name, or the places in the direction of travel."""
    n = re.sub(r"\s+", " ", (name or "")).replace("lntercity", "Intercity").strip()
    n = re.sub(r"\b(S\.?\s?Fast|Super Fast|SF|Exp\.?|Express|Jn\.?)\b\.?", "", n).strip(" -.")
    n = PRINTED_NAMES.get(n, n)
    if n.upper() in GENERIC or number[0] == "5":
        tail = {"": "Express", "MAIL": "Mail"}.get(n.upper(), f"{n} Express")
        return f"{first} {last} {'Passenger' if number[0] == '5' else tail}"
    return n if re.search(r"(Express|Mail|Queen)$", n) else f"{n} Express"


def main():
    b = Builder()
    home = b.home
    groups = defaultdict(list)
    not_started, specials = set(), set()
    seen_pages = {}
    for col in b.data["columns"]:
        table, page = col["src"].split(":")
        if table == "26" and int(page) >= 9:
            continue       # Konkan timings of 10 June to 31 October 2026, over by now
        if re.search(r"\(M\)|monsoon", col["name"], re.I):
            continue       # the same, printed in another table
        feet = " ".join(b.data["notes"].get(col["src"], []))
        # several file numbers hold the same page (for example 60, 61 and 62)
        mark = tuple((x["station"], tuple(x["lines"])) for x in col["cells"])
        for n in col["numbers"]:
            if (n, mark) in seen_pages:
                continue
            seen_pages[n, mark] = 1
            if (n, table) in OLD_COPY:
                b.log["older copy ignored"].append(f"{n} {col['src']}")
                continue
            star = re.search(re.escape(n) + r"\s*([*#$@]+)", col["number_text"])
            if star and re.search(r"(^|\s)" + re.escape(star[1]) + r"\s*[^*#$@]*?Date of introduction", feet, re.I):
                not_started.add(n)
            groups[n].append(col)
    trains, private = [], {"notes": {}}
    for n, cols in sorted(groups.items()):
        quiet, b.log = b.log, defaultdict(list)
        segs = [(c, b.segment(c)) for c in cols]
        fresh, b.log = b.log, quiet
        if not any(s["c"] in home for _, seg in segs for s in seg):
            continue
        for k, v in fresh.items():
            b.log[k] += v
        if n[0] == "0":
            specials.add(n)
            continue
        if n in not_started:
            continue
        b.fast = "VANDE" in " ".join(c["name"] for c in cols).upper()
        stops, used = b.merge(n, segs)
        days = running_days(b, n, cols, stops, segs)
        # does the run begin and end where the timetable's index says?
        if n in b.index:
            want = [b.names.code(x)[0] for x in b.index[n][:2]]
            have = [stops[0]["c"], stops[-1]["c"]]
            if have not in (want, want[::-1]):
                b.log["ends differ from index"].append(f"{n}: {have}, index {b.index[n][:2]} {want}")
        # speeds
        for p, q in zip(stops, stops[1:]):
            mins = q["t"] - p["t"]
            v = b.gap(p["c"], q["c"]) / max(mins / 60, 0.01)
            if v > 125 or (mins > 240 and v < 12):
                b.log["odd speed"].append(f"{n} {p['c']}>{q['c']} {mins} min, {b.gap(p['c'], q['c']):.0f} km, {q.get('src')}")
        out = []
        for i, s in enumerate(stops):
            t = s["t"]
            a = d = None
            if s["a"] is not None:
                a = t
            if s["d"] is not None:
                d = t if s["a"] is None else t + (s["d"] - s["a"]) % DAY
            out.append({"c": s["c"], "a": a, "d": d, "km": None})
        if out[0]["d"] is None:
            out[0]["d"] = out[0]["a"]
        if out[-1]["a"] is None:
            out[-1]["a"] = out[-1]["d"]
        out[0]["a"] = None
        out[-1]["d"] = None
        kms = chain_km(b, cols, segs, [s["c"] for s in stops])
        for s in out:
            s["km"] = kms.get(s["c"])
        b.check_km(n, out)
        first, last, short = b.index.get(n, ("", "", ""))
        head = Counter(c["name"] for c in cols if c["name"]).most_common(1)
        head = head[0][0] if head else ""
        classes = []
        for c in cols:
            for x in parse_classes(c["classes"]):
                if x not in classes:
                    classes.append(x)
        if not first:
            b.log["not in the train index"].append(f"{n}: {head}")
        here, there = stops[0]["c"], stops[-1]["c"]
        p, q = (b.names.code(x)[0] if x else None for x in (first, last))
        if p and q and b.gap(p, there) + b.gap(q, here) < b.gap(p, here) + b.gap(q, there):
            p, q = q, p            # the index does not always print the lower number's direction first
        places = []
        for known, end in ((p, here), (q, there)):
            if known and b.gap(known, end) > 60:
                end = known        # the table stops short of the real end of the run
            r = b.names.stations.get(end)
            places.append(re.sub(r" (Junction|Jn)$", "", r["name"] if r else b.names.wiki[end][1]).replace("MGR ", ""))
        name = title(*places, short if first else re.search(r"Vande Bharat|$", head)[0], n)
        tables = sorted({c["src"].split(":")[0] for c in used}, key=int)
        if not believable(out):
            b.log["printed distances that no train could cover"].append(n)
        trains.append({"no": n, "name": name, "type": kind_of(f"{name} {head}", cols[0]["shade"], n), "days": days,
                       "classes": classes, "validFrom": VALID_FROM_TRAIN.get(n, VALID_FROM), "validTo": None,
                       "src": "tag2026:" + ",".join(tables), "stops": out})
        feet = {f.replace("\n", " ") for c in cols for f in b.data["notes"].get(c["src"], []) if n in f}
        if feet:
            private["notes"][n] = sorted(feet)
    private["excluded_specials"] = sorted(specials)
    private["excluded_not_started"] = sorted(not_started & set(groups))
    private["log"] = b.log
    save(OUT_PRIVATE / "trains.json", trains)
    save(OUT_PRIVATE / "trains_notes.json", private)
    print(len(trains), "trains")
    for k, v in b.log.items():
        print(f"  {k}: {len(v)}")
    if "--install" in sys.argv:
        ASSETS.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(OUT_PRIVATE / "trains.json", ASSETS / "trains.json")
        print("installed into the app's assets. NEVER commit app/src/main/assets/rail/trains.json")


def believable(stops):
    """Drops printed distances from the first stretch faster than any train here. The app then measures along the map."""
    last = None
    for i, s in enumerate(stops):
        if s["km"] is None:
            continue
        there = s["a"] if s["a"] is not None else s["d"]
        if last:
            here = last["d"] if last["d"] is not None else last["a"]
            if there > here and (s["km"] - last["km"]) / (there - here) * 60 > 165:
                for x in stops[i:]:
                    x["km"] = None
                return False
        last = s
    return True


def chain_km(b, cols, segs, order):
    """Kilometres from the first stop, only where the printed figures allow it."""
    pos = {c: i for i, c in enumerate(order)}
    parts = []
    for _, seg in segs:
        pts = sorted(((pos[s["c"]], s["c"], s["km"]) for s in seg if s["km"] is not None and s["c"] in pos))
        if len(pts) < 2:
            continue
        if pts[-1][2] < pts[0][2]:
            pts = [(i, c, -k) for i, c, k in pts]
        # keep only figures that rise along the run and are not shorter than the crow flies
        good = [pts[0]]
        for i, c, k in pts[1:]:
            step = k - good[-1][2]
            if step > 0 and step >= 0.93 * b.gap(good[-1][1], c) and step <= 2.5 * b.gap(good[-1][1], c) + 15:
                good.append((i, c, k))
        if len(good) > 1:
            parts.append({c: k for _, c, k in good})
    if not parts:
        return {}
    parts.sort(key=lambda p: (order[0] not in p, -len(p)))
    if order[0] not in parts[0]:
        return {}
    total = {c: k - parts[0][order[0]] for c, k in parts[0].items()}
    rest = parts[1:]
    while rest:
        nxt = next((p for p in rest if set(p) & set(total)), None)
        if nxt is None:
            break
        rest.remove(nxt)
        # join at the shared stop that lies furthest along
        c = max(set(nxt) & set(total), key=lambda c: pos[c])
        for k, v in nxt.items():
            total.setdefault(k, total[c] + v - nxt[c])
    # never let a figure fall behind an earlier one
    out, high = {}, -1
    for c in order:
        if c in total and total[c] > high:
            out[c] = high = total[c]
    return out


if __name__ == "__main__":
    main()
