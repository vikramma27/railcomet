"""Build lines.json: a graph of neighbouring stations joined by the real track.

Track comes from OpenStreetMap. Every station is pinned to all running tracks
beside it, then a search walks along the rails from each station until it meets
the next ones. Crossovers, loops and yard tracks cost extra, so they are used
only to get from one running line to another. Walks may not double back sharply
at a switch, because a train cannot.
"""
import heapq
import math
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import ASSETS, OSM, OUT_PRIVATE, km, load, save  # noqa: E402
import build_stations  # noqa: E402

HOME = {"TN", "PY", "KL"}
SNAP_KM = 0.20            # tracks this near a station pass through it
SNAP_MAX_KM = 0.70        # a station node may sit this far from its nearest track
MAX_EDGE_KM = 80
EXTRA_COST = {None: 1.0, "crossover": 1.3, "siding": 3.0, "spur": 5.0, "yard": 5.0}
TOLERANCE_KM = 0.06
CORRIDORS = [("MAS", "SBC"), ("SBC", "MYS"), ("MAS", "BZA"), ("GDR", "RU"), ("AJJ", "RU"),
             ("RU", "TPTY"), ("TPTY", "KPD"), ("TCR", "MAJN"), ("MAQ", "MAJN")]


def local(p, lat0):
    return p[1] * 111.320 * math.cos(math.radians(lat0)), p[0] * 110.574


def project(p, a, b):
    """Nearest point to p on segment a-b: (distance km, fraction, point)."""
    ax, ay = local(a, p[0]); bx, by = local(b, p[0]); px, py = local(p, p[0])
    dx, dy = bx - ax, by - ay
    n = dx * dx + dy * dy
    f = 0.0 if n == 0 else max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / n))
    q = (a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f)
    return math.hypot(ax + dx * f - px, ay + dy * f - py), f, q


def simplify(pts, tol):
    """Douglas-Peucker with the tolerance in km."""
    if len(pts) < 3:
        return pts
    keep = {0, len(pts) - 1}
    stack = [(0, len(pts) - 1)]
    while stack:
        i, j = stack.pop()
        worst, at = 0.0, None
        for k in range(i + 1, j):
            d = project(pts[k], pts[i], pts[j])[0]
            if d > worst:
                worst, at = d, k
        if worst > tol:
            keep.add(at)
            stack += [(i, at), (at, j)]
    return [pts[k] for k in sorted(keep)]


def build_graph(stations):
    raw = load(OSM / "rails.json")["elements"]
    pos = {e["id"]: (e["lat"], e["lon"]) for e in raw if e["type"] == "node"}
    ways = [e for e in raw if e["type"] == "way" and e["tags"].get("usage") not in ("industrial", "military")]
    # grid index of track segments
    cell = 0.01
    grid = defaultdict(set)
    for wi, w in enumerate(ways):
        for a, b in zip(w["nodes"], w["nodes"][1:]):
            pa, pb = pos[a], pos[b]
            steps = max(1, int(max(abs(pa[0] - pb[0]), abs(pa[1] - pb[1])) / cell) + 1)
            for s in range(steps + 1):
                grid[int((pa[0] + (pb[0] - pa[0]) * s / steps) / cell),
                     int((pa[1] + (pb[1] - pa[1]) * s / steps) / cell)].add(wi)
    inserts = defaultdict(list)       # way -> (segment, fraction, code, point)
    unsnapped = []
    for code, r in stations.items():
        p = (r["lat"], r["lon"])
        if not (8.0 < p[0] < 16.8 and 74.4 < p[1] < 81.0):
            continue
        near = set()
        ci, cj = int(p[0] / cell), int(p[1] / cell)
        for i in range(ci - 1, ci + 2):
            for j in range(cj - 1, cj + 2):
                near |= grid.get((i, j), set())
        found = []
        for wi in near:
            ns = ways[wi]["nodes"]
            best = min(((*project(p, pos[a], pos[b]), k) for k, (a, b) in enumerate(zip(ns, ns[1:]))),
                       key=lambda t: t[0])
            found.append((best[0], wi, best[3], best[1], best[2]))
        main = [f for f in found if ways[f[1]]["tags"].get("service") is None]
        found = main or found
        if not found or min(found)[0] > SNAP_MAX_KM:
            unsnapped.append(code)
            continue
        limit = max(SNAP_KM, min(found)[0] + 0.08)
        for d, wi, seg, f, q in found:
            if d <= limit:
                inserts[wi].append((seg, f, code, q))
    adj = defaultdict(dict)
    label = {}
    nid = -1
    for wi, w in enumerate(ways):
        ns, extra = w["nodes"], defaultdict(list)
        for seg, f, code, q in inserts.get(wi, ()):
            extra[seg].append((f, code, q))
        chain = [ns[0]]
        for k in range(len(ns) - 1):
            for f, code, q in sorted(extra.get(k, ())):
                pos[nid] = q
                label[nid] = code
                chain.append(nid)
                nid -= 1
            chain.append(ns[k + 1])
        cost = EXTRA_COST.get(w["tags"].get("service"), 5.0)
        for a, b in zip(chain, chain[1:]):
            d = km(pos[a], pos[b]) * cost
            if b not in adj[a] or d < adj[a][b]:
                adj[a][b] = adj[b][a] = d
    return pos, adj, label, unsnapped


def away(path, pos, least=0.03):
    """A point on the path about 30 m from its first node, to judge its direction."""
    start = pos[path[0]]
    for n in path[1:]:
        if km(start, pos[n]) >= least:
            return pos[n]
    return pos[path[-1]]


def sharp(pa, pb, pc):
    """True if going a-b-c means turning back by more than about 100 degrees."""
    ax, ay = local(pa, pb[0]); bx, by = local(pb, pb[0]); cx, cy = local(pc, pb[0])
    u, v = (bx - ax, by - ay), (cx - bx, cy - by)
    n = math.hypot(*u) * math.hypot(*v)
    return n > 1e-12 and (u[0] * v[0] + u[1] * v[1]) / n < -0.17


def contract(pos, adj, label):
    """Merge plain runs of track into single links so the search is quick."""
    keep = {n for n in adj if len(adj[n]) != 2 or n in label}
    links = defaultdict(list)
    for n in keep:
        for m in adj[n]:
            path, length, prev, cur = [n, m], adj[n][m], n, m
            while cur not in keep:
                nxt = next(x for x in adj[cur] if x != prev)
                length += adj[cur][nxt]
                prev, cur = cur, nxt
                path.append(cur)
            links[n].append((cur, length, path, away(path, pos), away(path[::-1], pos)))
    return links


def neighbours(code, points, links, label, pos):
    """Nearest stations along the track from one station: {code: (km, node path)}."""
    heap, done, found, back = [], set(), {}, {}
    count = 0
    for n in points:
        for m, d, path, _, tail in links[n]:
            count += 1
            back[count] = (None, path)
            heapq.heappush(heap, (d, count, m, path[-2], tail))
    while heap:
        d, ref, n, prev, came = heapq.heappop(heap)
        if (n, prev) in done or d > MAX_EDGE_KM:
            continue
        done.add((n, prev))
        lab = label.get(n)
        if lab and lab != code:
            if lab not in found:
                nodes, r = [], ref
                while r is not None:
                    r, p = back[r]
                    nodes = p + nodes[1:] if nodes else list(p)
                found[lab] = (d, nodes)
            continue
        if lab == code:
            continue                      # came back to where it started
        for m, dd, path, head, tail in links[n]:
            if path[1] == prev or sharp(came, pos[n], head):
                continue
            count += 1
            back[count] = (ref, path)
            heapq.heappush(heap, (d + dd, count, m, path[-2], tail))
    return found


def raw_edges():
    stations = build_stations.all_stations()
    pos, adj, label, unsnapped = build_graph(stations)
    points = defaultdict(list)
    for n, c in label.items():
        points[c].append(n)
    links = contract(pos, adj, label)
    edges = {}
    for c in points:
        for other, (d, nodes) in neighbours(c, points[c], links, label, pos).items():
            k = tuple(sorted((c, other)))
            if k not in edges or d < edges[k][2]:
                pts = [pos[n] for n in nodes]
                real = sum(km(p, q) for p, q in zip(pts, pts[1:]))
                edges[k] = (real, pts if k[0] == c else pts[::-1], d)
    return stations, prune(edges), unsnapped


def prune(edges):
    """Drop links that only skip past a station which another chain of links goes through."""
    left = dict(edges)
    router = Router({k: v[0] for k, v in left.items()})
    for k in sorted(left, key=lambda k: -left[k][0]):
        a, b = k
        d = left[k][0]
        router.adj[a] = [x for x in router.adj[a] if x[0] != b]
        router.adj[b] = [x for x in router.adj[b] if x[0] != a]
        if router.route(a, b, d * 1.03 + 0.6):
            del left[k]
        else:
            router.adj[a].append((b, d))
            router.adj[b].append((a, d))
    return left


class Router:
    """Shortest path between stations over the edges."""

    def __init__(self, edges):
        self.adj = defaultdict(list)
        for (a, b), d in edges.items():
            self.adj[a].append((b, d))
            self.adj[b].append((a, d))

    def route(self, a, b, limit=2500):
        if a not in self.adj or b not in self.adj:
            return None
        heap, best = [(0.0, a, None)], {}
        while heap:
            d, n, prev = heapq.heappop(heap)
            if d > limit:
                return None
            if n in best:
                continue
            best[n] = prev
            if n == b:
                path = [n]
                while best[path[-1]] is not None:
                    path.append(best[path[-1]])
                return d, path[::-1]
            for m, dd in self.adj[n]:
                if m not in best:
                    heapq.heappush(heap, (d + dd, m, n))
        return None


def main():
    stations, edges, unsnapped = raw_edges()
    router = Router({k: v[0] for k, v in edges.items()})
    use = set()
    for k in edges:
        if any(stations[c]["state"] in HOME for c in k):
            use.add(k)
    def mark(a, b):
        r = router.route(a, b)
        if r:
            use.update(tuple(sorted(p)) for p in zip(r[1], r[1][1:]))
        return r
    for a, b in CORRIDORS:
        if not mark(a, b):
            print("warning: no track found between", a, b)
    trains = OUT_PRIVATE / "trains.json"
    if trains.exists():
        for t in load(trains):
            cs = [s["c"] for s in t["stops"]]
            if any(stations[c]["state"] in ("TN", "PY") for c in cs):
                for a, b in zip(cs, cs[1:]):
                    mark(a, b)
    nodes, out = {}, []
    for a, b in sorted(use):
        d, pts, _ = edges[a, b]
        pts = [[round(p[0], 4), round(p[1], 4)] for p in simplify(pts, TOLERANCE_KM)]
        pts = [p for i, p in enumerate(pts) if i == 0 or p != pts[i - 1]]
        if len(pts) < 2:        # two stations beside each other, such as MGR Chennai Central and its suburban wing
            pts = [[stations[c]["lat"], stations[c]["lon"]] for c in (a, b)]
            d = km(*pts)
        out.append({"a": a, "b": b, "km": round(d, 2), "via": [a, b], "pts": pts})
        for c in (a, b):
            nodes[c] = [stations[c]["lat"], stations[c]["lon"]]
    save(ASSETS / "lines.json", {"nodes": dict(sorted(nodes.items())), "edges": out})
    total = sum(e["km"] for e in out)
    print(f"{len(nodes)} nodes, {len(out)} edges, {total:.0f} km, {sum(len(e['pts']) for e in out)} points")
    lonely = [c for c, r in stations.items() if r["state"] in ("TN", "PY") and c not in nodes]
    print("Tamil Nadu stations with no track in the graph:", lonely)


if __name__ == "__main__":
    main()
