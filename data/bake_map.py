"""Draws the map the 3D scene stands on: height, land, town lights and distance from the coast.

Run: python data/bake_map.py   (needs numpy and Pillow; reads the committed lines.json and stations.json)
Writes app/src/main/assets/scene/map.bin: for each of two areas (near 1024 px, far 512 px), a 16-bit height plane, then land, lights and far-coast planes of 8 bits.
The coast, hills and town brightness are hand-drawn approximations for the picture only. Nothing is measured from them.
"""
import json, os, re
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RAIL = os.path.join(ROOT, "app/src/main/assets/rail")
js = open(os.path.join(ROOT, "design/scene.js"), encoding="utf-8").read()
def table(name):
    return json.loads(re.sub(r"(?<![\d.])\.(\d)", r"0.\1", re.search(r"const %s = (\[.*?\]);\n" % name, js, re.S).group(1).replace("'", '"')))
COAST, LANKA, RIDGE, TOWN = (table(n) for n in ("COAST", "LANKA", "RIDGE", "TOWN"))
NET = json.load(open(os.path.join(RAIL, "lines.json"), encoding="utf-8"))
STATIONS = json.load(open(os.path.join(RAIL, "stations.json"), encoding="utf-8"))
MAIN = {"MS", "MAS", "TBM", "CGL", "VM", "TPJ", "DG", "MDU", "SBC", "SA", "ED", "TUP", "CBE", "PGT", "TEN", "TN", "NCJ", "TJ", "KMU", "MV", "KKDI", "RMM", "VPT", "KPD", "AJJ", "RU", "NLR", "TVC", "ERS", "TCR", "CLT", "MAQ", "MYS", "PDY", "CUPJ", "KRR"}

def bake(N, cx, cz, e):
    u = N / (2 * e); S = 4
    def px(la, lo, k=1): return (((lo - 79) * .98 - cx) / e * .5 + .5) * N * k, (((11 - la) - cz) / e * .5 + .5) * N * k
    def blur(a, r):
        for _ in range(2):
            for ax in (1, 0):
                p = np.pad(a, [(r + 1, r) if i == ax else (0, 0) for i in (0, 1)], mode="edge").cumsum(ax)
                a = (np.take(p, range(2 * r + 1, N + 2 * r + 1), ax) - np.take(p, range(0, N), ax)) / (2 * r + 1)
        return a
    im = Image.new("L", (N * S, N * S)); d = ImageDraw.Draw(im)
    for l in (COAST, LANKA): d.polygon([px(*q, S) for q in l], fill=255)
    land = np.asarray(im.resize((N, N), Image.BOX), np.float64) / 255
    far = blur(land, max(2, round(u * .16))); near = blur(land, max(1, round(u * .014)))
    im = Image.new("L", (N, N)); d = ImageDraw.Draw(im)
    for i, l in enumerate(RIDGE):
        w = u * (.34 if i < 3 else .2); pts = [px(*q) for q in l]; d.line(pts, fill=255, width=max(1, round(w)))
        for x, y in pts: d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=255)
    rg = blur(np.asarray(im, np.float64) / 255, max(1, round(u * .07)))
    lit = np.zeros((N, N))
    def spot(la, lo, w):
        x, y = px(la, lo); r = u * (.09 + .085 * w)
        if r <= 0 or x < -r or y < -r or x > N + r or y > N + r: return
        a0, b0, a1, b1 = max(0, int(x - r)), max(0, int(y - r)), min(N, int(x + r) + 2), min(N, int(y + r) + 2)
        if a0 >= a1 or b0 >= b1: return
        Y, X = np.mgrid[b0:b1, a0:a1]; q = np.hypot(X + .5 - x, Y + .5 - y) / r; A = min(1, max(0, .34 + .22 * w)); B = min(1, max(0, .12 + .1 * w))
        lit[b0:b1, a0:a1] += np.where(q < .3, A + (B - A) * q / .3, np.clip(B * (1 - (q - .3) / .7), 0, 1))
    for w, a in ((.05, .05), (.018, .1)):
        im = Image.new("L", (N, N)); d = ImageDraw.Draw(im)
        for g in NET["edges"]: d.line([px(*q) for q in g["pts"]], fill=255, width=max(1, round(u * w)))
        lit += np.asarray(im, np.float64) / 255 * a
    for q, w in TOWN: spot(*map(float, q.split(",")), w)
    for s in STATIONS: spot(s["lat"], s["lon"], .45 if s["code"] in MAIN else -.55)
    sd = 7
    def R():
        nonlocal sd; sd = sd * 16807 % 2147483647; return sd / 2147483647
    for _ in range(1500): a, b, c, f = R(), R(), R(), R(); spot(8 + a * 20, 73 + b * 14, c * f * .32 - .55)
    for _ in range(420): a, b, c, f = R(), R(), R(), R(); spot(8.2 + a * 5.2, 76.8 + b * 3.4, c * f * .4 - .5)
    lit = np.clip(lit, 0, 1)
    T = np.empty(4096); s2 = 11
    for i in range(4096): s2 = s2 * 16807 % 2147483647; T[i] = s2 / 2147483647
    def vn(x, y):
        i = np.floor(x).astype(np.int64); j = np.floor(y).astype(np.int64); f = x - i; g = y - j; a = f * f * (3 - 2 * f); b = g * g * (3 - 2 * g)
        h = lambda p, q: T[(p * 57 + q * 131) % 4096]
        return (h(i, j) * (1 - a) + h(i + 1, j) * a) * (1 - b) + (h(i, j + 1) * (1 - a) + h(i + 1, j + 1) * a) * b
    y, x = np.mgrid[0:N, 0:N] / u; h = np.zeros((N, N)); a, f = .5, 5.0
    for o in range(5): h += a * (1 - np.abs(2 * vn(x * f + o * 9, y * f) - 1)); f *= 2.05; a *= .5
    h = np.where(rg > .01, rg * np.maximum(0, (.1 + h) * 1.25 - (1 - rg) * .75 * vn(x * 4 + 3, y * 4)), 0)
    b8 = lambda v: np.clip(np.round(v * 255), 0, 255).astype(np.uint8).tobytes()
    return np.clip(np.round(h * 32768), 0, 65535).astype("<u2").tobytes() + b8(near) + b8(lit * np.minimum(1, near * 1.3)) + b8(far), (h, near, lit, far)

if __name__ == "__main__":
    A, pa = bake(1024, 0, 0, 4); B, _ = bake(512, 0, -10, 20)
    out = os.path.join(ROOT, "app/src/main/assets/scene/map.bin"); open(out, "wb").write(A + B)
    os.makedirs(os.path.join(ROOT, "data/cache"), exist_ok=True)
    Image.fromarray(np.dstack([np.clip(pa[0] * 255, 0, 255), pa[1] * 90, pa[2] * 255]).astype(np.uint8)).save(os.path.join(ROOT, "data/cache/map-preview.png"))
    print("map.bin", len(A + B), "height max", pa[0].max().round(2), "light mean", pa[2].mean().round(3))
