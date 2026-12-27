"""Phone masts near the railway lines of the app, for places without GPS.

Reads Mozilla's last export of its location service on standard input (public domain, March 2024) and keeps
India's masts that a phone in a train could hear:

    zcat MLS-full-cell-export-final.csv.gz | grep -aE '^[A-Z]+,40[45],' | python data/build_masts.py masts.bin near.csv

near.csv keeps the lines that were used, so the list can be made again without the big file.
On 4G one mast has many cells, and the first part of a cell's number names the mast. So 4G is kept by mast: the
list is much shorter, and a cell nobody had reported is still found. Old 3G is left out, except for BSNL, because
the other networks have switched it off. Networks that were closed are left out too.

The file is made for looking up, not for reading: 13 bytes per mast, sorted by the first six.
  6 bytes  the low 48 bits of FNV-1a (64) over "GSM-404-40-12345-67890" (radio, country, network, area, cell)
           or, for 4G, "LTE-404-40-264" (radio, country, network, mast)
  3 bytes  latitude,  0 to 60 degrees over 2^24 steps
  3 bytes  longitude, 60 to 120 degrees over 2^24 steps
  1 byte   range in steps of 250 m
Runs on GitHub (.github/workflows/masts.yml), because the export is 1.6 GB.
"""
import collections, json, math, os, struct, sys

HERE = os.path.dirname(os.path.abspath(__file__)); LINES = os.path.join(HERE, '..', 'app/src/main/assets/rail/lines.json')
BOX = 0.05; REACH = 2; MAGIC = b'MASTS1'

def fnv(s):
    h = 0xcbf29ce484222325
    for b in s.encode(): h = ((h ^ b) * 0x100000001b3) & 0xffffffffffffffff
    return h & 0xffffffffffff

def boxes(net):
    """Every box of about 5 km that a line crosses, and two more around it."""
    out = set()
    for e in net['edges']:
        pts = e.get('pts') or [net['nodes'][e['a']], net['nodes'][e['b']]]
        for p, q in zip(pts, pts[1:] or pts):
            n = max(1, math.ceil(max(abs(p[0] - q[0]), abs(p[1] - q[1])) / (BOX / 2)))
            for k in range(n + 1):
                a = math.floor((p[0] + (q[0] - p[0]) * k / n) / BOX); b = math.floor((p[1] + (q[1] - p[1]) * k / n) / BOX)
                for i in range(-REACH, REACH + 1):
                    for j in range(-REACH, REACH + 1): out.add((a + i, b + j))
    return out

def read(lines, near):
    """radio,mcc,net,area,cell,unit,lon,lat,range,samples,changeable,created,updated,averageSignal. The better known of two wins."""
    best = {}
    for line in lines:
        f = line.rstrip('\n').split(',')
        if len(f) < 13 or f[0] not in ('GSM', 'UMTS', 'LTE', 'NR', 'CDMA') or f[1] not in ('404', '405'): continue
        try: mcc, net, area, cell, lon, lat = int(f[1]), int(f[2]), int(f[3]), int(f[4]), float(f[6]), float(f[7]); reach = float(f[8] or 0); n = int(f[9] or 1); seen = int(f[12] or 0)
        except ValueError: continue
        if cell <= 0 or gone(mcc, net) or (math.floor(lat / BOX), math.floor(lon / BOX)) not in near: continue
        key = '%s-%d-%d-%d-%d' % (f[0], mcc, net, area, cell); had = best.get(key)
        if had is None or (min(n, 50), seen) > (min(had[3], 50), had[4]): best[key] = (lat, lon, min(max(reach or 5000, 500), 35000), n, seen)
    return best

def gone(mcc, net):
    """Networks that no longer exist: Aircel, Reliance Communications, Tata Docomo, Telenor, MTS and Videocon. Under 404 every real number has two digits."""
    if mcc == 404: return net > 98 or net in (9, 36, 50, 52, 67, 83, 85) or net in (17, 25, 28, 29, 37, 41, 42, 91)
    return net <= 47 or 800 <= net <= 844 or 875 <= net <= 939

BSNL = {34, 38, 51, 53, 54, 55, 57, 58, 59, 62, 64, 66, 71, 72, 73, 74, 75, 76, 77, 79, 80, 81}
def km(a, b): return math.hypot((a[0] - b[0]) * 111.2, (a[1] - b[1]) * 111.2 * math.cos(math.radians(a[0])))

def sites(best):
    """One entry per 4G mast. Its cells are averaged around the best known one, and a cell listed far away from it is left out."""
    out = {}; masts = collections.defaultdict(list)
    for key, v in best.items():
        radio, mcc, net, area, cell = key.split('-')
        if radio == 'LTE': masts['LTE-%s-%s-%d' % (mcc, net, int(cell) >> 8)].append(v)
        elif radio == 'GSM' or (radio == 'UMTS' and mcc == '404' and int(net) in BSNL): out[key] = v
    for key, l in masts.items():
        top = max(l, key=lambda v: (sum(km(v, w) < 5 for w in l), min(v[3], 50), v[4])); near = [v for v in l if km(top, v) < 5]; w = [min(v[3], 50) for v in near]
        lat = sum(v[0] * k for v, k in zip(near, w)) / sum(w); lon = sum(v[1] * k for v, k in zip(near, w)) / sum(w)
        out[key] = (lat, lon, min(max([v[2] for v in near] + [km((lat, lon), v) * 1000 for v in near]), 35000), sum(v[3] for v in near), max(v[4] for v in near))
    return out

def pack(best):
    rows = {}
    for key, (lat, lon, reach, n, seen) in best.items():
        rows[fnv(key)] = struct.pack('>I', round(lat / 60 * (1 << 24)))[1:] + struct.pack('>I', round((lon - 60) / 60 * (1 << 24)))[1:] + bytes([min(255, round(reach / 250))])
    return MAGIC + struct.pack('>I', len(rows)) + b''.join(struct.pack('>Q', h)[2:] + rows[h] for h in sorted(rows))

if __name__ == '__main__':
    raw = read(sys.stdin, boxes(json.load(open(LINES, encoding='utf-8')))); best = sites(raw); data = pack(best); open(sys.argv[1], 'wb').write(data)
    if len(sys.argv) > 2:
        with open(sys.argv[2], 'w') as f:
            for k, (lat, lon, reach, n, seen) in raw.items(): f.write(','.join(k.split('-') + ['0', '%.6f' % lon, '%.6f' % lat, str(round(reach)), str(n), '1', '0', str(seen), '0']) + '\n')
    print(len(raw), 'cells,', len(best), 'masts,', len(data), 'bytes'); print(collections.Counter(k.split('-')[0] for k in best))
    print('heard once:', sum(v[3] < 2 for v in best.values()), ' seen before 2018:', sum(v[4] < 1514764800 for v in best.values()), ' before 2021:', sum(v[4] < 1609459200 for v in best.values()))
    print(collections.Counter('-'.join(k.split('-')[1:3]) for k in best).most_common(25))
