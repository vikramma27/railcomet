"""Read the book's train number index into cache/tag2026/index.json.

Each record is [train numbers, from, to, name, tables]. build_trains.py uses it for train
names and to check where a train starts and ends.
Run: python data/tag_index.py   (needs PyMuPDF)
"""
import re
import sys
from pathlib import Path

import pymupdf

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import TAG, save  # noqa: E402

# A page holds two lists side by side, 249 points apart. Distances below are from a list's left side.
SECOND_LIST, MIDDLE = 249, 290
FIRST_NAME = 79
COLUMNS = ((137, 1), (197, 2), (250, 3), (999, 4))      # right edge, place in the record
NUMBER = re.compile(r"^\d{5}/?(\d{5})?$")


def records():
    for page in pymupdf.open(TAG / "TableNumberIndex.pdf"):
        words = page.get_text("words")
        for left in (0, SECOND_LIST):
            here = sorted((w for w in words if (w[0] >= MIDDLE) == bool(left)), key=lambda w: (w[1], w[0]))
            starts = [w for w in here if NUMBER.match(w[4]) and w[0] - left < 60]
            for i, s in enumerate(starts):
                top = s[1] - 3
                bottom = starts[i + 1][1] - 3 if i + 1 < len(starts) else s[1] + 30
                cells = [[s[4]], [], [], [], []]
                for w in here:
                    x = w[0] - left
                    if top <= w[1] < bottom and w is not s and x >= FIRST_NAME:
                        cells[next(k for edge, k in COLUMNS if x < edge)].append(w[4])
                yield [" ".join(c) for c in cells]


if __name__ == "__main__":
    out = list(records())
    save(TAG / "index.json", out)
    print(f"{len(out)} index lines")
