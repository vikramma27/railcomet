"""Read the ruled tables in the "Trains at a Glance" PDFs into plain cells.

Every table is drawn with long ruled lines, so the grid is found from the lines
themselves, not from guesses about text spacing. Needs PyMuPDF and numpy.
"""
import re
from collections import defaultdict

import numpy as np
import pymupdf

SHADE_NAMES = ("pink", "yellow", "blue", "green", "white")


def _segments(page):
    vert, horiz = [], []
    for d in page.get_drawings():
        for it in d["items"]:
            if it[0] == "l":
                a, b = it[1], it[2]
                if abs(a.x - b.x) < 0.6:
                    vert.append(((a.x + b.x) / 2, min(a.y, b.y), max(a.y, b.y)))
                elif abs(a.y - b.y) < 0.6:
                    horiz.append(((a.y + b.y) / 2, min(a.x, b.x), max(a.x, b.x)))
            elif it[0] == "re":
                r = it[1]
                if d.get("color"):
                    vert += [(r.x0, r.y0, r.y1), (r.x1, r.y0, r.y1)]
                    horiz += [(r.y0, r.x0, r.x1), (r.y1, r.x0, r.x1)]
                elif r.width < 1.8 and r.height > 3:      # some pages draw rules as thin filled bars
                    vert.append(((r.x0 + r.x1) / 2, r.y0, r.y1))
                elif r.height < 1.8 and r.width > 3:
                    horiz.append(((r.y0 + r.y1) / 2, r.x0, r.x1))
    return [v for v in vert if v[2] - v[1] > 3], [h for h in horiz if h[2] - h[1] > 3]


def _frames(vert, horiz):
    """Group lines that touch each other; each large group is one table. Returns its bounding boxes."""
    boxes = np.array([(x, a, x, b) for x, a, b in vert] + [(a, y, b, y) for y, a, b in horiz], float)
    if not len(boxes):
        return []
    left = np.ones(len(boxes), bool)
    out, tol = [], 1.6
    while left.any():
        i = int(np.argmax(left))
        left[i] = False
        queue, group = [i], [i]
        while queue:
            x0, y0, x1, y1 = boxes[queue.pop()]
            hit = np.nonzero(left & (boxes[:, 0] <= x1 + tol) & (boxes[:, 2] >= x0 - tol)
                             & (boxes[:, 1] <= y1 + tol) & (boxes[:, 3] >= y0 - tol))[0]
            left[hit] = False
            queue += hit.tolist()
            group += hit.tolist()
        g = boxes[group]
        x0, y0, x1, y1 = g[:, 0].min(), g[:, 1].min(), g[:, 2].max(), g[:, 3].max()
        if x1 - x0 > 90 and y1 - y0 > 90:
            out.append((x0, y0, x1, y1))
    return sorted(out, key=lambda b: (b[1], b[0]))


def _union(spans):
    total, end = 0.0, None
    for a, b in sorted(spans):
        if end is None or a > end:
            total += b - a
            end = b
        elif b > end:
            total += b - end
            end = b
    return total


def _rules(segs, lo, hi, share, tol=1.2):
    """Positions of ruled lines that cover at least `share` of lo..hi."""
    clipped = sorted((p, max(a, lo), min(b, hi)) for p, a, b in segs if min(b, hi) - max(a, lo) > 0.5)
    groups = []
    for p, a, b in clipped:
        if groups and p - groups[-1][-1][0] <= tol:
            groups[-1].append((p, a, b))
        else:
            groups.append([(p, a, b)])
    out = []
    for g in groups:
        if _union([(a, b) for _, a, b in g]) >= share * (hi - lo):
            long = max(g, key=lambda s: s[2] - s[1])
            out.append(long[0])
    return out


def _shade(page_fills, x, y):
    """Name of the background colour at a point (last fill drawn wins)."""
    name = "white"
    for rect, fill in page_fills:
        if rect.x0 <= x <= rect.x1 and rect.y0 <= y <= rect.y1:
            r, g, b = fill
            if min(fill) > 0.97:
                name = "white"
            elif r > 0.9 and b < 0.93 and g > 0.9:
                name = "yellow"
            elif r > 0.9 and g < 0.93:
                name = "pink"
            elif b > 0.9 and r < 0.93:
                name = "blue"
            elif g > r and g > b:
                name = "green"
            else:
                name = "other"
    return name


def page_tables(page):
    """Yield dicts {top, bottom, xs, ys, rows} where rows[r][c] is a list of text lines."""
    words = page.get_text("words")
    vert, horiz = _segments(page)
    fills = []
    for d in page.get_drawings():
        if d.get("fill"):
            # one path may colour several columns, so its parts are looked at one by one
            parts = [it[1] for it in d["items"] if it[0] == "re"] or [d["rect"]]
            fills += [(pymupdf.Rect(r), d["fill"]) for r in parts if r.width > 15 and r.height > 5]

    def holds_numbers(f):
        return sum(bool(re.match(r"\d{5}", w[4])) for w in words
                   if f[0] < w[0] and w[2] < f[2] + 2 and f[1] < w[1] < f[3]) >= 2

    frames = []
    for f in _frames(vert, horiz):
        # the station names sometimes stand in a frame of their own beside the times
        p = frames and frames[-1]
        if p and abs(p[1] - f[1]) < 4 and abs(p[3] - f[3]) < 4 and 0 < f[0] - p[2] < 8 and \
                holds_numbers(p) != holds_numbers(f):
            frames[-1] = (p[0], min(p[1], f[1]), f[2], max(p[3], f[3]))
        else:
            frames.append(f)
    for x0, top, x1, bottom in frames:
        if not holds_numbers((x0, top, x1, bottom)):
            continue
        near_v = [(x, a, b) for x, a, b in vert if x0 - 1 <= x <= x1 + 1]
        near_h = [(y, a, b) for y, a, b in horiz if top - 1 <= y <= bottom + 1]
        ys = _rules(near_h, x0, x1, 0.5)
        xs = _rules(near_v, top, bottom, 0.55)
        if len(xs) < 4 or len(ys) < 4:
            print("warning: no full grid found on page", page.number + 1, "of", page.parent.name[-8:],
                  [round(v) for v in (x0, top, x1, bottom)], len(xs), len(ys))
            continue
        top, bottom = ys[0], ys[-1]
        rows = [[[] for _ in xs[1:]] for _ in ys[1:]]
        cellw = defaultdict(list)
        for w in words:
            cx, cy = (w[0] + w[2]) / 2, (w[1] + w[3]) / 2
            if not (top < cy < bottom and xs[0] < cx < xs[-1]):
                continue
            r = next(k for k in range(len(ys) - 1) if ys[k] <= cy <= ys[k + 1])
            c = next(k for k in range(len(xs) - 1) if xs[k] <= cx <= xs[k + 1])
            cellw[r, c].append(w)
        for (r, c), ws in cellw.items():
            lines = []
            for w in sorted(ws, key=lambda w: ((w[1] + w[3]) / 2, w[0])):
                cy = (w[1] + w[3]) / 2
                if lines and abs(cy - lines[-1][0]) < 3:
                    lines[-1][1].append(w)
                else:
                    lines.append([cy, [w]])
            rows[r][c] = [(round(cy, 1), " ".join(w[4] for w in sorted(l, key=lambda w: w[0]))) for cy, l in lines]
        def ruled(k, c, ys=ys, xs=xs, horiz=near_h):
            """Is there a line under row k in column c? If not, the cell runs on downwards."""
            a, b = xs[c] + 1, xs[c + 1] - 1
            spans = [(max(p, a), min(q, b)) for y, p, q in horiz if abs(y - ys[k + 1]) < 1.3 and min(q, b) > max(p, a)]
            return _union(spans) >= 0.6 * (b - a)

        yield {"ruled": ruled, "top": top, "bottom": bottom, "xs": xs, "ys": ys, "rows": rows,
               "shade": lambda x, y: _shade(fills, x, y)}


def cell_text(cell):
    """Join the lines of a cell, undoing soft hyphens at line ends."""
    out = ""
    for _, t in cell:
        t = t.strip()
        if out.endswith("\u00ad") or out.endswith("-"):
            out = out.rstrip("\u00ad-") + t
        else:
            out = (out + " " + t).strip()
    return re.sub(r"\s+", " ", out.replace("\u00ad", "")).strip()
