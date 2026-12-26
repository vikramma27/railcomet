"""Turn the "Trains at a Glance" tables into one record per printed train column.

Output (git-ignored): cache/out/columns.json. Nothing is interpreted here beyond
"which time stands in which station's row".
"""
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pymupdf  # noqa: E402

from common import OUT_PRIVATE, TAG, save  # noqa: E402
from tag_grid import cell_text, page_tables  # noqa: E402

TIME = re.compile(r"(?<!\d)(?<!\d\.)([01]?\d|2[0-4])[.:]([0-5]\d)(?!\d)")
NUMBER = re.compile(r"\b\d{5}\b")
AD = re.compile(r"^[ad]( [ad])*$")


def times(text):
    return [(int(h) % 24) * 60 + int(m) for h, m in TIME.findall(text)]


def _row_kind(text):
    t = text.lower()
    if "train number" in t:
        return "number"
    if "train name" in t:
        return "name"
    if "accommodation" in t or "class of" in t:
        return "class"
    if "table" in t and ("from" in t or re.search(r"\bto\b", t)):
        return "table"
    if "days of" in t or "days" == t or "operation" in t or "originating" in t or "destination" in t:
        return "days"
    return None


def read_table(t, source):
    rows = t["rows"]
    n = len(rows[0])
    # the row of train numbers: its label is once misprinted, so the numbers themselves decide
    found = [(sum(bool(NUMBER.match(cell_text(c))) for c in r), -i) for i, r in enumerate(rows[:6])]
    if max(found)[0] < 2:
        return []
    num_row = -max(found)[1]
    trains = [c for c in range(n) if NUMBER.search(cell_text(rows[num_row][c]))]
    label_col = next((c for c in range(n) if re.search("Number|PECI", cell_text(rows[num_row][c]))), None)
    if label_col is None:
        gaps = [c for c in range(n) if c not in trains and not cell_text(rows[num_row][c])]
        label_col = gaps[0] if gaps else 0
        print("note: number row without a label in", source)
    left = [c for c in trains if c < label_col]
    right = [c for c in trains if c > label_col]
    lo = max(left) + 1 if left else 0
    hi = min(right) if right else n
    dual = bool(left)

    name_row, class_row, table_rows, day_rows, stations = None, None, [], [], []
    for i, r in enumerate(rows):
        centre = " ".join(cell_text(r[c]) for c in range(lo, hi)).strip()
        kind = _row_kind(centre)
        if i == num_row:
            continue
        if kind == "name" or i < num_row:
            name_row = i if name_row is None or kind == "name" else name_row
        elif kind == "class":
            class_row = i
        elif kind == "table":
            table_rows.append(i)
        elif kind == "days":
            day_rows.append(i)
        else:
            km, name, marks = None, [], []
            for c in range(lo, hi):
                for y, line in r[c]:
                    line = line.replace("\u00ad", "-").strip()
                    if AD.match(line):
                        marks += line.split()
                        continue
                    m = re.match(r"^(?:[Kk][Mm]\.?)?\s*(\d{1,4})?$", line)
                    if m:
                        km = int(m[1]) if m[1] else km
                        continue
                    line = re.sub(r"^[Kk]m\.?\s*(\d+)?\s*", lambda m: "", line)
                    if name and name[-1].endswith("-"):
                        name[-1] = name[-1][:-1] + line
                    else:
                        name.append(line)
            stations.append((i, km, " ".join(name).strip(), marks))
    out = []
    for c in trains:
        up = dual and c > label_col          # printed bottom to top
        cells, taken = [], set()
        where = {i: k for k, (i, *_) in enumerate(stations)}
        for i, km, name, marks in stations:
            if i in taken:
                continue
            got, last = list(rows[i][c]), i
            while last + 1 in where and not t["ruled"](last, c):
                last += 1
                taken.add(last)
                got += rows[last][c]
            if not got:
                continue
            lines = [x for _, x in got]
            merged = last > i
            if merged and not any(re.search(r"[A-Za-z]{2}", x) for x in lines):
                # one tall cell holding only times belongs to the row its middle falls in
                mid = sum(y for y, _ in got) / len(got)
                i = next(k for k in range(i, last + 1) if mid <= t["ys"][k + 1])
                i, km, name, marks = stations[where[i]]
            mark = "a" if marks and set(marks) == {"a"} else "d" if marks and set(marks) == {"d"} else "ad"
            if dual and marks:
                # left and right halves have their own a/d letters; two printed times settle it
                mark = "ad"
            cells.append({"row": i, "station": name, "km": km, "mark": mark, "lines": lines, "merged": merged})
        if up:
            cells.reverse()
        numbers = NUMBER.findall(cell_text(rows[num_row][c]))
        x = (t["xs"][c] + t["xs"][c + 1]) / 2
        y = (t["ys"][num_row] + 2)
        days = [cell_text(rows[i][c]) for i in day_rows]
        tabs = [cell_text(rows[i][c]) for i in table_rows]
        if up:
            days.reverse()
            tabs.reverse()
        labels = [" ".join(cell_text(rows[i][k]) for k in range(lo, hi)).strip() for i in day_rows]
        out.append({
            "day_labels": labels[::-1] if up else labels,
            "src": source, "col": c, "up": up, "numbers": numbers,
            "number_text": cell_text(rows[num_row][c]),
            "name": cell_text(rows[name_row][c]) if name_row is not None else "",
            "classes": cell_text(rows[class_row][c]) if class_row is not None else "",
            "days": days, "tables": tabs, "shade": t["shade"](x, y), "cells": cells})
    return out


def main():
    columns, notes = [], {}
    for f in sorted(TAG.glob("[0-9]*.pdf"), key=lambda p: int(p.stem)):
        doc = pymupdf.open(f)
        for page in doc:
            src = f"{f.stem}:{page.number + 1}"
            for t in page_tables(page):
                columns += read_table(t, src)
                foot = [b[4].strip() for b in page.get_text("blocks") if b[1] > t["bottom"] - 1 and len(b[4]) > 12]
                if foot:
                    notes[src] = foot
    save(OUT_PRIVATE / "columns.json", {"columns": columns, "notes": notes})
    print(len(columns), "train columns,", len({n for c in columns for n in c["numbers"]}), "train numbers")


if __name__ == "__main__":
    main()
