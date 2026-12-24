"""The films real phones make, and the projects real people end up with. The films and the judge are sound_sync.py's: the
picture carries its own time as a barcode and the sound is a hiss that lines up in one way only.

  phone_formats.py make <folder>                        the films (needs an ffmpeg with libx265, h263 and AMR)
  phone_formats.py projects <folder> <device dir>       fmt-<film>: three pieces of each film; fmt-mixed: all of them, one after another
  phone_formats.py hour <folder> <long.mp4> <uri base>  an hour of film in 300 pieces, out of three 21-minute films
  phone_formats.py measure <export> <plan>              exit 1 = something is off
"""
import json
import os
import subprocess
import sys

import numpy as np

import sound_sync as ss

S = 12_000
# name: (file, shown width, shown height, has sound)
FILMS = {
    "iphone": ("iphone.mov", 1080, 1920, True),     # HEVC, 10-bit HLG, lying on its side in the file, uneven frames
    "uhd": ("uhd60.mp4", 3840, 2160, True),         # 4K at 60
    "turned": ("turned.mp4", 1920, 1080, True),     # held the other way up: 180 degrees
    "screen": ("screen.mp4", 1080, 2340, False),    # a screen recording: tall, no sound track, a new frame only now and then
    "old": ("old.3gp", 352, 288, True),             # H.263 and AMR
}


def sparse(ms, seed):
    r, out, t = np.random.default_rng(seed), [], 0.0
    while t < ms:
        out.append(int(t))
        t += r.choice([16, 33, 50, 120, 400], p=[.45, .3, .15, .07, .03])
    return sorted(set(out))


def make(d):
    os.makedirs(d, exist_ok=True)
    keep = lambda name, src: os.replace(src + ".npy", f"{d}/{name if name.endswith('.mp4') else name.split('.')[0]}.npy")   # where sound_sync looks
    ss.film(f"{d}/a.mp4", S, ss.uneven(S, 31), 41)
    hlg = "format=yuv420p10le,setparams=color_primaries=bt2020:color_trc=arib-std-b67:colorspace=bt2020nc"
    ss.ff("-i", f"{d}/a.mp4", "-vf", f"scale=1080:1920:flags=neighbor,transpose=2,{hlg}", "-fps_mode", "passthrough", "-enc_time_base", "1:90000", "-video_track_timescale", 90000, "-c:v", "libx265", "-preset", "ultrafast",
          "-x265-params", "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc", "-crf", 24, "-tag:v", "hvc1", "-c:a", "copy", f"{d}/a2.mov")
    ss.ff("-display_rotation", -90, "-i", f"{d}/a2.mov", "-c", "copy", f"{d}/iphone.mov")
    keep("iphone.mov", f"{d}/a.mp4")
    ss.film(f"{d}/b.mp4", S, ss.even(S, 60), 42, rate=44100, channels=2)
    ss.ff("-i", f"{d}/b.mp4", "-vf", "scale=3840:2160:flags=neighbor", "-c:v", "libx264", "-preset", "veryfast", "-crf", 22, "-c:a", "copy", f"{d}/uhd60.mp4")
    keep("uhd60.mp4", f"{d}/b.mp4")
    ss.film(f"{d}/c.mp4", S, ss.even(S, 30), 43)
    ss.ff("-i", f"{d}/c.mp4", "-vf", "scale=1920:1080:flags=neighbor,hflip,vflip", "-c:v", "libx264", "-preset", "veryfast", "-c:a", "copy", f"{d}/c2.mp4")
    ss.ff("-display_rotation", 180, "-i", f"{d}/c2.mp4", "-c", "copy", f"{d}/turned.mp4")
    keep("turned.mp4", f"{d}/c.mp4")
    ss.film(f"{d}/d.mp4", S, sparse(S, 7), 44)
    ss.ff("-i", f"{d}/d.mp4", "-an", "-vf", "scale=1080:2340:flags=neighbor", "-fps_mode", "passthrough", "-enc_time_base", "1:90000", "-video_track_timescale", 90000, "-c:v", "libx264", "-preset", "veryfast", f"{d}/screen.mp4")
    keep("screen.mp4", f"{d}/d.mp4")
    ss.film(f"{d}/e.mp4", S, ss.even(S, 15), 45)
    ss.ff("-i", f"{d}/e.mp4", "-vf", "scale=352:288:flags=neighbor", "-r", 15, "-c:v", "h263", "-b:v", "1500k", "-c:a", "libopencore_amrnb", "-ar", 8000, "-ac", 1,
          "-b:a", "12.2k", f"{d}/old.3gp")
    keep("old.3gp", f"{d}/e.mp4")


def save(p, folder, shown):
    p.write(folder)
    f = f"{folder}/{p.name}.plan.json"
    plan = json.load(open(f))
    plan["shown"] = {FILMS[k][0]: FILMS[k][1:3] for k in shown}
    json.dump(plan, open(f, "w"))


def projects(folder, device):
    pieces = [(1_100, 4_300), (6_020, 8_333), (9_000, 11_950)]
    for k, (name, _, _, sound) in FILMS.items():
        p = ss.Project("fmt-" + k, device)
        for a, b in pieces:
            p.clip(name, a, b, muted=not sound)
        save(p, folder, [k])
    p = ss.Project("fmt-mixed", device)
    for a, b in pieces:
        for k in ("uhd", "iphone", "old", "screen", "turned"):
            p.clip(FILMS[k][0], a, b, muted=not FILMS[k][3])
    save(p, folder, FILMS)


def hour(folder, long, base):
    """{base}: what goes before a film's name in a link to it, as the app saves links into the Joy Creator folder."""
    os.makedirs(folder, exist_ok=True)
    enc = lambda *a: ["-c:v", *a, "-force_key_frames", "expr:gte(t,n_forced)", "-c:a", "copy"]   # a key picture a second, as phones do
    if not os.path.exists(f"{folder}/hour-a.mp4"):
        ss.ff("-i", long, "-vf", "fps=30,scale=1920:1080:flags=neighbor", *enc("libx264", "-preset", "ultrafast", "-crf", 28), f"{folder}/hour-a.mp4")
        ss.ff("-i", long, "-vf", "fps=30,scale=1080:1920:flags=neighbor,transpose=2,format=yuv420p10le", *enc("libx265", "-preset", "ultrafast", "-crf", 28,
              "-x265-params", "log-level=error", "-tag:v", "hvc1"), f"{folder}/x.mp4")
        ss.ff("-display_rotation", -90, "-i", f"{folder}/x.mp4", "-c", "copy", f"{folder}/hour-b.mp4")
        os.remove(f"{folder}/x.mp4")
        ss.ff("-i", long, "-vf", "fps=60,scale=3840:2160:flags=neighbor", *enc("libx264", "-preset", "ultrafast", "-crf", 30), f"{folder}/hour-c.mp4")
    p = ss.Project("hour", "/x")
    p.where = base
    r = np.random.default_rng(12)
    for i, (a, b) in enumerate(ss.cuts(3_600_000, 300, 13)):
        at = int(r.integers(0, 1_260_000 - (b - a)))
        p.clip("TEST-hour-" + "abc"[i % 3] + ".mp4", at, at + b - a, length=1_260_000)
    p.write(folder)


def seen_in(path, shown, canvas):
    """Like sound_sync.seen, for a film that sits inside a bigger picture."""
    w, h = shown
    k = min(canvas[0] / w, canvas[1] / h)
    cw, ch = int(w * k) // 2 * 2, int(h * k) // 2 * 2
    crop = f"crop={cw}:{ch}:{(canvas[0] - cw) // 2}:{(canvas[1] - ch) // 2},"
    raw = ss.ff("-i", path, "-an", "-vf", crop + f"scale={ss.COLS * 4}:{ss.ROWS * 4}:flags=area,format=gray", "-fps_mode", "passthrough", "-f", "rawvideo", "-")
    v = np.frombuffer(raw, "u1").reshape(-1, ss.ROWS * 4, ss.COLS * 4).astype(float)
    c = np.stack([v[:, b // ss.COLS * 4 + 1:b // ss.COLS * 4 + 3, b % ss.COLS * 4 + 1:b % ss.COLS * 4 + 3].mean(axis=(1, 2)) for b in range(ss.BITS)], axis=1)
    clear = ((c < 80) | (c > 150)).all(axis=1)
    return np.where(clear, (c > 115) @ (1 << np.arange(ss.BITS - 1, -1, -1)), -1)


def measure(path, planfile):
    plan = json.load(open(planfile))
    size = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height:stream_side_data=rotation", "-of", "json", path],
                          check=True, capture_output=True, text=True).stdout
    st = json.loads(size)["streams"][0]
    canvas = (st["width"], st["height"])
    if any(abs(int(x.get("rotation", 0))) % 180 == 90 for x in st.get("side_data_list", [])):
        canvas = canvas[::-1]
    when, _ = ss.seen(path)
    by = {f: seen_in(path, s, canvas) for f, s in plan["shown"].items()}
    code = np.full(len(when), -1)
    bad = 0
    print(f"INFO {plan['name']}: {canvas[0]}x{canvas[1]}")
    for p in plan["pieces"]:
        i = np.flatnonzero((when >= p["at"] - 1) & (when < p["at"] + p["span"] - 1))
        c = by[p["src"]][i[i < len(by[p["src"]])]]
        i = i[:len(c)]
        code[i] = c
        inside = (when[i] >= p["at"] + 40) & (when[i] < p["at"] + p["span"] - 40)   # the cut itself may fall between two pictures
        i, c = i[inside], c[inside]
        ok = c >= 0
        # a picture stays until the next one: what is shown is its own time or one frame back, never ahead
        far = c[ok] - (p["from"] + when[i][ok] - p["at"])
        room = 420 if p["src"] == "screen.mp4" else 75
        good = ok.mean() > .95 if len(ok) else False
        good = good and far.min() >= -room - 5 and np.sort(far)[-2:].min() <= 20
        bad |= not good
        print(("PASS " if good else "FAIL ") + f"{plan['name']} {p['src']} at {p['at'] / 1000:.1f} s: {len(i)} pictures, {100 * ok.mean() if len(ok) else 0:.0f}% readable"
              + (f", {far.min():+.0f} to {far.max():+.0f} ms from their time" if ok.any() else ""))
    ss.seen = lambda _: (when, code)
    b, _ = ss.measure(path, planfile)
    return bad | b


if __name__ == "__main__":
    what, a = sys.argv[1], sys.argv[2:]
    if what == "measure":
        sys.exit(int(bool(measure(*a))))
    {"make": make, "projects": projects, "hour": hour}[what](*a)
