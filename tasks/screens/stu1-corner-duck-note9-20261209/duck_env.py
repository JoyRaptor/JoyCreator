"""Exported solo lane vs source x volume: does the export follow the duck envelope?"""
import subprocess, sys
import numpy as np

SR = 16000
def load(p):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", p, "-ac", "1", "-ar", str(SR), "-f", "f32le", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32)

exp, src = load(sys.argv[1]), load(sys.argv[2])
gain = 1.1252655
# clip 1: timeline 0..6551, clip 0: 6551..17078; keyframes local to each clip
k1 = [(0, 1.0), (128, .25), (2662, .25), (3062, 1.0), (3070, 1.0), (3220, .25), (5562, .25), (5962, 1.0), (5990, 1.0), (6140, .25)]
k0 = [(0, .25), (1723, .25), (2123, 1.0), (2131, 1.0), (2281, .25), (3551, .25), (3951, 1.0)]
def env(tms):
    if tms < 6551:
        ks, t = k1, tms
    else:
        ks, t = k0, tms - 6551
    xs = [a for a, _ in ks]; ys = [b for _, b in ks]
    return float(np.interp(t, xs, ys))

# align: find lag that best matches (search +-300 ms)
seg = slice(SR * 1, SR * 16)
best = None
for lag in range(-int(.3 * SR), int(.3 * SR), 16):
    a = exp[SR * 1 + lag: SR * 16 + lag]
    b = src[seg]
    if len(a) != len(b):
        continue
    c = float(np.dot(np.abs(a), np.abs(b)) / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))
    if best is None or c > best[0]:
        best = (c, lag)
print("alignment lag %.1f ms (env corr %.3f)" % (best[1] * 1000 / SR, best[0]))
lag = best[1]
win = SR // 10
rows = []
for i in range(0, int(17.0 * 10)):
    t0 = i * win
    a = exp[t0 + lag: t0 + lag + win]; b = src[t0: t0 + win]
    if len(a) < win or len(b) < win:
        break
    ra = np.sqrt((a ** 2).mean()) + 1e-9; rb = np.sqrt((b ** 2).mean()) * gain + 1e-9
    if rb < 1e-3:
        continue
    meas = 20 * np.log10(ra / rb)
    e = env(i * 100 + 50)
    rows.append((i * 0.1, meas, 20 * np.log10(e)))
m = np.array([r[1] for r in rows]); x = np.array([r[2] for r in rows])
low = x < -11; high = x > -1
print("windows: %d (env 25%%: %d, env 100%%: %d)" % (len(rows), low.sum(), high.sum()))
print("measured where envelope is 25%%  : median %.1f dB" % np.median(m[low]))
print("measured where envelope is 100%% : median %.1f dB" % np.median(m[high]) if high.any() else "no full windows")
print("median |measured - expected| over all windows: %.1f dB" % np.median(np.abs(m - x)))
print("tail after the lane (17-20 s) rms:", float(np.sqrt((exp[17 * SR + lag:20 * SR] ** 2).mean())) if len(exp) > 20 * SR else None)
for t, a, b in rows[::5]:
    print("%5.1fs measured %6.1f  expected %6.1f" % (t, a, b))
