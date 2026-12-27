"""Makes the sound of a new special train: a two-tone horn far away, a bright run of bells as the comet passes, and an echo.
Written out by arithmetic alone, so nobody else holds a right to it. Run: python design/special-sound.py"""
import math, random, struct, wave, sys
R = 44100; N = int(R * 2.6); L = [0.0] * N; random.seed(7)
def add(at, dur, f, amp, parts, up=.03, down=.25, bend=0.0, shake=0.0):
    a = int(at * R); n = int(dur * R); ph = [0.0] * len(parts)
    for i in range(n):
        if a + i >= N: break
        t = i / R; env = min(1, t / up) * (min(1, (dur - t) / down) if down < dur else 1)
        g = f * (1 + bend * min(1, t / .12) - bend) * (1 + shake * math.sin(2 * math.pi * 5.4 * t)); s = 0
        for k, (m, v) in enumerate(parts): ph[k] += 2 * math.pi * g * m / R; s += v * math.sin(ph[k])
        L[a + i] += amp * env * s
HORN = [(1, 1), (2, .62), (3, .45), (4, .24), (5, .14), (6, .07)]
def horn(at, dur, amp):
    for f in (311.1, 370.0, 466.2): add(at, dur, f, amp / 3, HORN, .035, .16, .03, .003)
horn(0.0, .30, .55); horn(.38, .74, .62)
def bell(at, f, amp):
    n = int(1.15 * R); a = int(at * R)
    for i in range(n):
        if a + i >= N: break
        t = i / R; L[a + i] += amp * min(1, t / .004) * (math.exp(-4.2 * t) * math.sin(2 * math.pi * f * t) + .45 * math.exp(-7 * t) * math.sin(2 * math.pi * f * 2.01 * t) + .22 * math.exp(-11 * t) * math.sin(2 * math.pi * f * 3.02 * t))
for i, f in enumerate((932.3, 1174.7, 1396.9, 1864.7, 2349.3)): bell(.98 + i * .085, f, .30 - i * .025)
# Two soft echoes give it the open air of a platform.
for d, v in ((.11, .26), (.23, .15)):
    k = int(d * R)
    for i in range(N - 1, k, -1): L[i] += v * L[i - k]
top = max(abs(x) for x in L); fade = int(.25 * R)
out = b''.join(struct.pack('<h', int(29000 * math.tanh(1.25 * x / top) / math.tanh(1.25) * (min(1, (N - i) / fade)))) for i, x in enumerate(L))
with wave.open(sys.argv[1] if len(sys.argv) > 1 else 'app/src/main/res/raw/special.wav', 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes(out)
