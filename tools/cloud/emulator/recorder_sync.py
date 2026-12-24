"""Is a take of our own recorders in step? (AUD-rec) Reads a film that RecorderProofActivity flashed and clicked at.

  recorder_sync.py measure <film or wav> <logcat> [<SurfaceFlinger latency list>] [<the take's next file>...]
  recorder_sync.py selftest <folder>      a film in step must read as in step, and each planted fault must be found

The phone's own clock says when each click was heard (AudioTrack's timestamps) and when each flash was shown
(dumpsys SurfaceFlinger --latency; without it, two frames after it was asked for). The film says when it has them.
sound = the file's click against its flash, less what it really was: + means the sound is late. ms everywhere."""
import json
import re
import subprocess
import sys

import numpy as np

SR = 48000


def run(*a):
    return subprocess.run(list(map(str, a)), capture_output=True, check=True).stdout


def chirp():
    n = SR * 30 // 1000
    t, u = np.arange(n) / SR, np.arange(n) / n
    return np.sin(np.pi * u) * np.sin(2 * np.pi * (1000 * t + 6000 / 0.03 * t * t / 2))


def read_log(text, latency=None):
    heard = np.array([(int(a), int(b)) for a, b in re.findall(r"HEARD frame (\d+) at (\d+)", text)], float)
    clicks = [int(a) for a in re.findall(r"CLICK \d+ frame (\d+)", text)]
    flashes = {int(a): int(b) for a, b in re.findall(r"FLASH (\d+) frame time (\d+)", text)}
    if len(heard) < 3:
        raise SystemExit("the phone never said when the sound was heard")
    # the steady line through its timestamps; the first ones, while the output settles, are left out
    k = heard[2:]
    slope, at0 = np.polyfit(k[:, 0] - k[0, 0], k[:, 1] - k[0, 1], 1)
    true_click = np.array([((c - k[0, 0]) * slope + at0 + k[0, 1]) / 1e6 for c in clicks])
    shown = []
    if latency:
        rows = [list(map(int, l.split())) for l in latency.splitlines() if len(l.split()) == 3]
        shown = sorted(r[1] for r in rows if 0 < r[1] < 2 ** 62)
    true_flash = np.full(len(clicks), np.nan)
    for i, t in flashes.items():
        after = [p for p in shown if t < p < t + 120e6]
        if i < len(true_flash):
            true_flash[i] = (after[0] if after else t + 33.3e6) / 1e6
    return true_click, true_flash, len(shown)


def file_clicks(path):
    """Every click in the file: where the file says its samples are, not where they would be if it had no gaps."""
    fr = json.loads(run("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "frame=pts_time,nb_samples:stream=sample_rate,start_time", "-of", "json", path))
    if not fr.get("streams"):
        return np.array([]), np.array([]), []
    rate = int(fr["streams"][0]["sample_rate"])
    x = np.frombuffer(run("ffmpeg", "-v", "error", "-i", path, "-map", "0:a:0", "-ac", "1", "-c:a", "pcm_f32le", "-f", "f32le", "-"), "<f4").astype(float)
    pts = np.array([float(f["pts_time"]) for f in fr["frames"]])
    n = np.array([int(f["nb_samples"]) for f in fr["frames"]])
    begin = np.concatenate([[0], np.cumsum(n)[:-1]])
    jumps = (pts[1:] - pts[:-1] - n[:-1] / rate) * 1000
    # as a player plays it: straight on from the first stamp, and by the stamps again only where they are 0.2 s off
    play, now = np.zeros(len(pts)), pts[0]
    for k in range(len(pts)):
        if abs(pts[k] - now) > 0.2:
            now = pts[k]
        play[k] = now
        now += n[k] / rate
    c = chirp()
    c = np.interp(np.arange(0, len(c), SR / rate), np.arange(len(c)), c)
    m = 1 << int(np.ceil(np.log2(len(x) + len(c))))
    y = np.fft.irfft(np.fft.rfft(x, m) * np.conj(np.fft.rfft(c, m)), m)[:len(x)]
    # how alike, whatever the loudness around it
    e = np.convolve(x * x, np.ones(len(c)), "full")[len(c) - 1:][:len(x)]
    like = np.abs(y) / np.sqrt(np.maximum(e, 1e-9) * (c * c).sum())
    out, taken = [], np.zeros(len(x), bool)
    for i in np.argsort(-like * (np.abs(y) > np.abs(y).max() * 0.12)):
        if like[i] < 0.2 or np.abs(y[i]) < np.abs(y).max() * 0.12:
            break
        if taken[i]:
            continue
        taken[max(0, i - rate // 3):i + rate // 3] = True
        k = np.searchsorted(begin, i, "right") - 1
        out.append(((pts[k] + (i - begin[k]) / rate) * 1000, (play[k] + (i - begin[k]) / rate) * 1000))
    out = np.array(sorted(out)).reshape(-1, 2)
    return out[:, 0], np.sort(out[:, 1]), jumps


def file_flashes(path):
    """Every moment the picture jumps to bright: the first picture that is half way there."""
    fr = json.loads(run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "frame=pts_time", "-of", "json", path))
    if not fr.get("frames"):
        return np.array([]), 0
    pts = np.array([float(f["pts_time"]) for f in fr["frames"]]) * 1000
    raw = np.frombuffer(run("ffmpeg", "-v", "error", "-i", path, "-map", "0:v:0", "-vf", "scale=32:32,format=gray", "-fps_mode", "passthrough", "-f", "rawvideo", "-"), "u1")
    y = raw[:len(raw) // 1024 * 1024].reshape(-1, 1024).mean(1)
    n = min(len(y), len(pts))
    y, pts = y[:n], pts[:n]
    rise = np.array([y[i:i + 3].max() - np.median(y[max(0, i - 12):i]) if i > 3 else 0 for i in range(n)])
    most = np.sort(rise)[-max(3, n // 60):].mean()
    out, i = [], 0
    while i < n:
        if rise[i] > most * 0.45:
            base = np.median(y[max(0, i - 12):i])
            top = y[i:i + 4].max()
            k = i
            while k < n - 1 and y[k] < (base + top) / 2:
                k += 1
            out.append(pts[k])
            while i < n and pts[i] < out[-1] + 500:
                i += 1
        else:
            i += 1
    return np.array(out), float(np.median(np.diff(pts))) if n > 1 else 0


def match(found, true, near=None):
    """Each true moment's place in the file, or nan: by the pattern, whatever the clocks' offset, or one within 1.4 s of near."""
    ok = ~np.isnan(true)
    if len(found) == 0 or not ok.any():
        return np.full(len(true), np.nan)
    best = (-1, 0, 0)
    for f in found:
        for t in true[ok]:
            if near is not None and abs(f - t - near) > 1400:
                continue
            d = np.abs((true[ok] + f - t)[:, None] - found[None, :]).min(1)
            hit = d < 250
            best = max(best, (int(hit.sum()), -float(d[hit].sum()), f - t))
    out = np.full(len(true), np.nan)
    for i, t in enumerate(true):
        if np.isnan(t):
            continue
        k = np.abs(found - t - best[2]).argmin()
        if abs(found[k] - t - best[2]) < 400:
            out[i] = found[k]
    return out


def say(name, v):
    v = v[~np.isnan(v)]
    if len(v):
        print(f"  {name}: median {np.median(v):+.0f}, from {v.min():+.0f} to {v.max():+.0f}, first {v[0]:+.0f}, last {v[-1]:+.0f}  ({len(v)} of them)")
    return v


def measure(path, log, latency=None, more=()):
    true_click, true_flash, shown = read_log(log, latency)
    if path.endswith(".wav"):
        clicks, played, jumps = file_clicks(path)
        c = match(clicks, true_click)
        print(f"{path}: {int((~np.isnan(c)).sum())} of {len(true_click)} clicks found")
        asked, back = map(int, re.search(r"VOICE start asked (\d+) returned (\d+)", log).groups())
        return say("file begins, after Record was pressed", true_click - c - asked / 1e6)
    away = [int(a) / 1e6 for a in re.findall(r"PAUSE asked (\d+)", log)[:1] + re.findall(r"RESUME asked (\d+)", log)[:1]]
    parts = [("", np.ones(len(true_click), bool))]
    if len(away) == 2:
        parts = [("before the pause", true_click < away[0] - 100), ("after the pause", true_click > away[1] + 700)]
    all_errors, ends = [], []
    start = None
    first = path
    for path in (path, *more):
        clicks, played, jumps = file_clicks(path)
        flashes, gap = file_flashes(path)
        big = jumps[np.abs(jumps) > 1.5] if len(jumps) else []
        print(f"{path}: {len(clicks)} clicks and {len(flashes)} flashes, a picture every {gap:.0f}; {shown} shown frames known; the sound's own time jumps {len(big)} times"
              + (f", by {np.abs(big).max():.0f} at most" if len(big) else ""))
        for name, these in parts:
            tc, tf = np.where(these, true_click, np.nan), np.where(these, true_flash, np.nan)
            # the take begins about a second after the check does; the part after a pause stands the pause's length earlier
            ran = re.search(r"RUN \w+ \d+ ms, clock (\d+)", log)
            near = None if path != first else start - (away[1] - away[0]) if start is not None else -int(ran.group(1)) / 1e6 - 900 if ran and len(away) == 2 else None
            c = match(clicks, tc, near)
            here = np.nanmedian(c - tc) if (~np.isnan(c)).any() else None
            p, f = match(played, tc, here), match(flashes, tf, here)
            start = here if start is None else start
            n = (~np.isnan(c)).sum()
            if n < 2:
                print(f"  {name}: only {n} clicks")
                continue
            inside = np.where(~np.isnan(c))[0]
            lost = [int(k) for k in range(inside[0], inside[-1] + 1) if np.isnan(c[k])]
            if lost:
                print(f"  {name}: clicks lost between: {lost}")
            say(f"{name} sound against the phone's clock", (c - tc) - np.nanmedian(c - tc))
            say(f"{name} picture against the phone's clock", (f - tf) - np.nanmedian(f - tf))
            say(f"{name} by the sound's stamps alone", (c - f) - (tc - tf))
            e = say(f"{name} SOUND AGAINST PICTURE AS PLAYED, + late".strip(), (p - f) - (tc - tf))
            all_errors += list(e)
            ends.append(np.nanmedian(c - tc))
    if len(away) == 2 and len(ends) == 2:
        print(f"  the pause: {away[1] - away[0]:.0f} asked, {ends[0] - ends[1]:.0f} taken out of the film")
    e = np.array(all_errors)
    if len(e):
        print(f"  ALL: median {np.median(e):+.0f}, worst {e[np.abs(e).argmax()]:+.0f}  ({len(e)})")
    return e


def selftest(d):
    fps, secs = 30, 20
    gaps = [1500 + (k * 7919 + 13) % 11 * 50 for k in range(20)]
    at = [t for t in 3000 + np.cumsum([0] + gaps) if t < secs * 1000 - 300]
    base = 5_000_000_000_000
    log = "\n".join([f"HEARD frame {k * SR // 2} at {base + k * 500_000_000}" for k in range(1, secs * 2)]
                    + [f"CLICK {i} frame {int(t) * 48}" for i, t in enumerate(at)] + [f"FLASH {i} frame time {base + int(t * 1e6) - 20_000_000}" for i, t in enumerate(at)])
    latency = "16666666\n" + "\n".join(f"{base + int(t * 1e6)}\t{base + int(t * 1e6)}\t{base}" for t in at)
    r = np.random.default_rng(1)
    bad = 0
    for name, late, drift, dim in (("in step", 0, 0, 0), ("80 ms late", 80, 0, 0), ("40 ms early", -40, 0, 0), ("drifting to 100 late", 0, 100, 0), ("in step, a dim flash", 0, 0, 1)):
        x = r.normal(size=secs * SR) * 0.004
        for t in at:
            i = int((t + late + drift * t / 1000 / secs) * 48)
            if i + 1440 < len(x):
                x[i:i + 1440] += 0.1 * chirp()
        v = b""
        for k in range(secs * fps):
            t = k * 1000 / fps
            on = any(a <= t < a + 200 for a in at)
            v += (np.clip(r.normal(70 if dim else 16, 2, 64 * 64) + on * (9 if dim else 200), 0, 255)).astype("u1").tobytes()
        open(f"{d}/v.raw", "wb").write(v)
        open(f"{d}/a.raw", "wb").write((np.clip(x, -1, 1) * 32767).astype("<i2").tobytes())
        run("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "gray", "-s", "64x64", "-r", fps, "-i", f"{d}/v.raw", "-f", "s16le", "-ar", SR, "-ac", 1, "-i", f"{d}/a.raw",
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", f"{d}/t.mp4")
        e = measure(f"{d}/t.mp4", log, latency)
        want = late + (drift * 0.55 if drift else 0)
        ok = len(e) >= 8 and abs(np.median(e) - want) < (18 if not drift else 25) and (not drift or e[-1] - e[0] > 55)
        print(("PASS " if ok else "FAIL ") + name)
        bad += not ok
    return bad


if __name__ == "__main__":
    if sys.argv[1] == "selftest":
        sys.exit(1 if selftest(sys.argv[2]) else 0)
    text = lambda p: open(p, encoding="utf8", errors="replace").read()
    measure(sys.argv[2], text(sys.argv[3]), text(sys.argv[4]) if len(sys.argv) > 4 else None, sys.argv[5:])
