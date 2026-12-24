"""Is every sound of an exported film in step with its picture, to the millisecond, after any amount of cutting? (AUD-late)

  sound_sync.py make <folder> [long]                    the films and sounds the test projects are cut from (long: a 20-minute one)
  sound_sync.py projects <folder> <device dir> [long]   one <name>.json project and <name>.plan.json (what must be heard when) each
  sound_sync.py measure <export> <plan>          prints what it finds; exit 1 = something is off
  sound_sync.py compare <pcm> <export> <plan>    the preview against the export of the same project, piece by piece: place and loudness
  sound_sync.py hear <pcm> <plan>                the PREVIEW, as the phone's mixer played it (HearProofActivity): lanes against the film's sound
  sound_sync.py selftest <folder>                a perfect film must read as perfect, and each planted fault must be found

How it can tell. Each film's picture carries its own time as a barcode (milliseconds, 21 black or white squares), and each
sound is a hiss of its own in a band of its own, in random bursts. So any moment of an export says which moment of the source
is seen and which moment of each source is heard. Film sound is judged against the picture itself, other sounds against the
place the project gives them. + = the sound is late. Needs numpy and ffmpeg."""
import json
import os
import subprocess
import sys

import numpy as np

SR, W, H = 48000, 320, 180
BITS, COLS, ROWS = 21, 7, 3
LIMIT = 10.0        # ms: more than this is a fault
FILM = 12_000
BANDS = {"film": (300, 3200), "wav": (4200, 6400), "mp3": (7200, 9400), "m4a": (10200, 12400), "music": (13200, 15400)}


def ff(*a, **k):
    return subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", *map(str, a)] if "input" not in k else ["ffmpeg", "-v", "error", "-y", *map(str, a)],
                          check=True, capture_output=True, **k).stdout


# ── what the projects are made of ──

def band(x, lo, hi):
    f = np.fft.rfft(x)
    k = np.fft.rfftfreq(len(x), 1 / SR)
    f[(k < lo) | (k > hi)] = 0
    return np.fft.irfft(f, len(x))


def hiss(which, ms, seed):
    """Noise in the band, in bursts of 15 to 70 ms with gaps between: it lines up in only one way, at any speed."""
    r = np.random.default_rng(seed)
    n = ms * SR // 1000
    gate, at = np.zeros(n), 0
    while at < n:
        on, off = r.integers(15, 70) * 48, r.integers(15, 60) * 48
        gate[at:at + on] = 1
        at += on + off
    gate = np.convolve(gate, np.hanning(96) / np.hanning(96).sum(), "same")
    x = band(r.normal(size=n), *BANDS[which]) * gate
    return 0.16 * x / np.sqrt(np.mean(x ** 2) + 1e-12)


def pcm(x):
    return (np.clip(x, -1, 1) * 32767).astype("<i2").tobytes()


def picture(times):
    """One small grey picture for each time: the time in squares, 21 bits, the first square the biggest bit."""
    out = np.zeros((len(times), ROWS * 2, COLS * 2), "u1")
    for i, t in enumerate(times):
        for b in range(BITS):
            if t >> (BITS - 1 - b) & 1:
                r, c = b // COLS * 2, b % COLS * 2
                out[i, r:r + 2, c:c + 2] = 255
    return out


def film(path, ms, times, seed, rate=48000, channels=1, raw=False):
    """A film whose frames are shown at {times} (ms); made at 1000 a second so any frame rate can be had exactly."""
    sound = hiss("film", ms, seed)
    np.save(path + ".npy", sound.astype("f4"))
    ff("-f", "s16le", "-ar", SR, "-ac", 1, "-i", "pipe:0", path + ".wav", input=pcm(sound))
    # frames with their own times: a list of still pictures and how long each stays, for ffmpeg's concat reader
    folder = path + ".frames"
    os.makedirs(folder, exist_ok=True)
    pics = picture(times)
    steps = [b - a for a, b in zip(times, times[1:] + [ms])]
    fixed = len(set(steps[:-1])) <= 2 and len(times) > 40 and max(steps[:-1]) - min(steps[:-1]) <= 1
    scale = f"scale={W}:{H}:flags=neighbor,format=yuv420p"
    code = ["-c:v", "libx264", "-preset", "ultrafast", "-crf", 24, "-g", 30, "-bf", 0]
    sounds = ["-i", path + ".wav", "-map", "0:v", "-map", "1:a", "-c:a", "aac", "-b:a", "192k", "-ar", rate, "-ac", channels]
    if fixed:
        ff("-f", "rawvideo", "-pix_fmt", "gray", "-s", f"{COLS * 2}x{ROWS * 2}", "-r", round(1000 / np.mean(steps[:-1])), "-i", "pipe:0", *sounds,
           "-vf", scale, *code, path, input=pics.tobytes())
    else:
        lines = ["ffconcat version 1.0"]
        for i, (p, s) in enumerate(zip(pics, steps)):
            with open(f"{folder}/{i}.pgm", "wb") as f:
                f.write(b"P5 %d %d 255\n" % (COLS * 2, ROWS * 2) + p.tobytes())
            lines += [f"file {i}.pgm", "option framerate 1000", f"duration {s / 1000:.3f}"]   # without it every time is rounded to 1/25 s
        open(f"{folder}/list.txt", "w").write("\n".join(lines + [f"file {len(pics) - 1}.pgm"]))
        ff("-f", "concat", "-safe", 0, "-i", f"{folder}/list.txt", *sounds, "-vf", scale, "-fps_mode", "vfr", "-video_track_timescale", 90000, *code, path)
    if raw:   # as our recorder writes it: fragments, and no note of the sound encoder's own run-up
        ff("-i", path, "-i", path + ".wav", "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-use_editlist", 0,
           "-movflags", "frag_keyframe+empty_moov+default_base_moof", path + ".raw.mp4")
        os.replace(path + ".raw.mp4", path)


def even(ms, fps):
    return [int(round(i * 1000 / fps)) for i in range(int(ms * fps / 1000))]


def uneven(ms, seed):
    """A phone's variable frame rate: 24 to 60 a second, wandering."""
    r, out, t = np.random.default_rng(seed), [], 0.0
    while t < ms:
        out.append(int(round(t)))
        t += r.uniform(16.7, 41.7)
    return sorted(set(out))


def make(d, long=False):
    os.makedirs(d, exist_ok=True)
    film(f"{d}/film30.mp4", FILM, even(FILM, 30), 1)
    ff("-f", "lavfi", "-i", "color=c=0x2F6FDF:s=320x180", "-frames:v", 1, f"{d}/still.png")
    film(f"{d}/film60.mp4", FILM, even(FILM, 60), 2, rate=44100, channels=2)
    film(f"{d}/filmvfr.mp4", FILM, uneven(FILM, 3), 3)
    if long:
        film(f"{d}/long.mp4", 1_260_000, even(1_260_000, 10), 9)
    for i, kind in enumerate(("wav", "mp3", "m4a", "music")):
        if long and kind != "music":
            continue   # the long film has music only
        ms = (1_260_000 if long else 130_000) if kind == "music" else 240_000
        x = hiss(kind, ms, 20 + i)
        np.save(f"{d}/{kind}.npy", x.astype("f4"))
        how = {"wav": ["-c:a", "pcm_s16le"], "mp3": ["-c:a", "libmp3lame", "-q:a", 2], "m4a": ["-c:a", "aac", "-b:a", "192k"], "music": ["-c:a", "libmp3lame", "-b:a", "192k"]}[kind]
        ff("-f", "s16le", "-ar", SR, "-ac", 1, "-i", "pipe:0", *how, f"{d}/{kind}.{'mp3' if kind == 'music' else kind}", input=pcm(x))
    if not long:
        ff("-i", f"{d}/film30.mp4", "-i", f"{d}/m4a.m4a", "-map", "0:v", "-map", "1:a", "-c", "copy", "-t", FILM / 1000, f"{d}/pip.mp4")


# ── the projects ──

class Project:
    def __init__(self, name, device):
        self.where = "file://" + device + ("" if device.endswith("-") else "/")   # "/sdcard/x/TEST-" gives /sdcard/x/TEST-film30.mp4
        self.name, self.device, self.clips, self.sounds, self.joins, self.pips, self.groups = name, device, [], [], [], [], None

    def clip(self, src, a, b, speed=1.0, muted=False, length=FILM, picture=False):
        self.clips.append((src, a, b, speed, muted, length, picture))

    def sound(self, src, a, b, at, lane, length=240_000, level=1.0, pan=0.0):
        self.sounds.append((src, a, b, at, lane, length, level, pan))

    def pip(self, a, b, at):
        """A picture-in-picture clip with its sound on: pip.mp4 holds the first film's picture and the m4a's sound."""
        self.pips.append((a, b, at))

    def write(self, folder):
        pid = "TEST-sync-" + self.name
        clips, plan, at = [], [], 0
        blend = {j[0]: j[1] for j in self.joins}
        for i, (src, a, b, speed, muted, length, picture) in enumerate(self.clips):
            clips.append({"id": f"{pid}-{i}", "sourceUri": self.where + src, "imageClip": picture, "inPointMs": a, "outPointMs": b, "sourceDurationMs": length,
                          "speedMultiplier": speed, "audioMuted": muted, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
                          "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False,
                          "captionStyleId": "pop", "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0})
            span = (b - a) / speed
            plan.append({"kind": "film", "src": src, "from": a, "to": b, "speed": speed, "at": at, "span": span, "muted": muted,
                         "clear": [blend.get(i - 1, 0), blend.get(i, 0)]})
            at += span - blend.get(i, 0)
        audio = []
        for i, (src, a, b, off, lane, length, level, pan) in enumerate(self.sounds):
            audio.append({"id": f"{pid}-s{i}", "sourceUri": self.where + src, "sourceDurationMs": length, "inPointMs": a, "outPointMs": b, "offsetMs": off,
                          "layerId": lane, "volumeLevel": level, "pan": pan, "muted": False, "label": src})
            plan.append({"kind": "sound", "src": src, "from": a, "to": b, "speed": 1.0, "at": off, "span": b - a, "lane": lane, "level": level})
        line = {"clips": clips, "rippleMode": "ripple", "textOverlays": [], "audioClips": audio}
        if self.pips:
            line["overlayClips"] = [{**clips[0], "id": f"{pid}-p{i}", "sourceUri": self.where + "pip.mp4", "imageClip": False, "inPointMs": a, "outPointMs": b, "sourceDurationMs": FILM,
                                     "speedMultiplier": 1.0, "layerId": "video", "overlayStartMs": at, "overlayAudioEnabled": True} for i, (a, b, at) in enumerate(self.pips)]
            plan += [{"kind": "sound", "src": "m4a.m4a", "from": a, "to": b, "speed": 1.0, "at": at, "span": b - a, "lane": "pip", "level": 1.0} for a, b, at in self.pips]
        if self.joins:
            line["transitions"] = [{"type": "CROSS_DISSOLVE", "durationMs": ms, "clipIndex": i} for i, ms in self.joins]
        if self.groups:
            line["audioGroups"] = {"groups": [{"id": "g1", "name": "Grouped", "audioFx": {"cards": [{"id": "echo", "slot": 0, "v": {"mix": 0.0}}], "nextSlot": 1}}],
                                   "routes": {self.groups: "g1"}, "nextId": 2}
        p = {"schemaVersion": 7, "id": pid, "name": "TEST sync " + self.name, "createdAt": 1796689329454, "lastModified": 1796689706543, "timeline": line,
             "canvasPreset": "original", "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
        json.dump(p, open(f"{folder}/{self.name}.json", "w"))
        json.dump({"name": self.name, "folder": folder, "ms": at, "pieces": plan}, open(f"{folder}/{self.name}.plan.json", "w"))


def cuts(ms, pieces, seed):
    """{pieces} touching pieces of {ms}, no two alike."""
    r = np.random.default_rng(seed)
    w = r.uniform(0.6, 1.4, pieces)
    e = np.concatenate([[0], np.round(np.cumsum(w) / w.sum() * ms)]).astype(int).tolist()
    return list(zip(e, e[1:]))


def projects(folder, device, long=False):
    if not device.startswith("/") or ":" in device:
        sys.exit(f"{device} is not a place on a phone (Git Bash rewrites /sdcard/...: set MSYS_NO_PATHCONV=1)")
    out = []

    def new(name):
        out.append(Project(name, device))
        return out[-1]

    p = new("plain"); p.clip("film30.mp4", 0, FILM)
    p = new("trimmed"); p.clip("film30.mp4", 2_345, 11_111)
    p = new("cuts25")
    for a, b in cuts(FILM, 25, 5):
        p.clip("film30.mp4", a, b)
        for k in ("wav", "mp3", "m4a"):
            p.sound(f"{k}.{k}", 60_000 + a, 60_000 + b, a, "lane-" + k)   # from the middle of the file, and touching
    p.sound("music.mp3", 0, FILM, 0, "lane-music", 130_000)
    p = new("shuffled")   # pieces that do not touch in the source: 120 cuts, every kind of film and sound, music under all
    r, at = np.random.default_rng(6), 0
    for i in range(120):
        ms, src = int(r.integers(180, 900)), ("film30.mp4", "film60.mp4", "filmvfr.mp4")[i % 3]
        a = int(r.integers(0, FILM - ms))
        p.clip(src, a, a + ms)
        k = ("wav", "mp3", "m4a")[int(r.integers(0, 3))]
        b = int(r.integers(0, 230_000))
        p.sound(f"{k}.{k}", b, b + ms, at, "lane-" + k)
        at += ms
    p.sound("music.mp3", 5_000, 5_000 + at, 0, "lane-music", 130_000)
    p = new("speeds")
    for i, (a, b) in enumerate(cuts(FILM, 16, 7)):
        p.clip(("film30.mp4", "film60.mp4")[i % 2], a, b, (1.0, 2.0, 0.5, 1.5, 1.0, 1.25)[i % 6])
    p = new("slow")   # AUD-slow: slowed pieces whose cuts fall between two frames
    for i, (a, b) in enumerate(cuts(6_000, 8, 9)):
        a = round(a * 30 // 1000 * 1000 / 30) + (5, 12, 8, 20)[i % 4]   # the first frame after each cut is 13 to 28 ms further on
        p.clip("film30.mp4", a, b, (0.5, 0.25, 0.75, 1.0)[i % 4])
    p = new("blends")
    for i, (a, b) in enumerate(cuts(FILM, 6, 8)):
        p.clip(("film30.mp4", "filmvfr.mp4")[i % 2], max(0, a - 300), b)
        if i < 5:
            p.joins.append((i, 400))
    for name in ("speeds4", "blends4", "pip4"):   # the same with sound lanes over them, for the preview
        p = new(name)
        if name == "speeds4":
            for i, (a, b) in enumerate(cuts(FILM, 16, 7)):
                p.clip(("film30.mp4", "film60.mp4")[i % 2], a, b, (1.0, 2.0, 0.5, 1.5, 1.0, 1.25)[i % 6])
        elif name == "blends4":
            for i, (a, b) in enumerate(cuts(FILM, 6, 8)):
                p.clip(("film30.mp4", "filmvfr.mp4")[i % 2], max(0, a - 300), b)
                if i < 5:
                    p.joins.append((i, 400))
        else:
            for a, b in cuts(FILM, 8, 12):
                p.clip("film30.mp4", a, b)
            p.pip(1_000, 5_000, 1_500)
            p.pip(6_000, 9_500, 7_000)
        for a, b in cuts(11_000, 10, 13):
            p.sound("wav.wav", 70_000 + a, 70_000 + b, a, "lane-wav")
            p.sound("mp3.mp3", 80_000 + a, 80_000 + b, a, "lane-mp3")
        p.sound("music.mp3", 0, 11_000, 0, "lane-music", 130_000)
    p = new("group"); p.clip("film30.mp4", 0, FILM)
    p.sound("wav.wav", 1_000, 1_000 + FILM, 0, "lane-wav"); p.sound("m4a.m4a", 3_333, 3_333 + FILM, 0, "lane-m4a"); p.groups = "lane-m4a"
    p = new("four25")   # what the preview must stand: 25 pieces on each of four lanes, cut anywhere, some softer, some to one side
    for a, b in cuts(FILM, 25, 15):
        p.clip("film30.mp4", a, b)
    for j, k in enumerate(("wav", "mp3", "m4a", "music")):
        for i, (a, b) in enumerate(cuts(FILM, 25, 16 + j)):
            p.sound("music.mp3" if k == "music" else f"{k}.{k}", 40_000 + a * (1 + i % 2), 40_000 + a * (1 + i % 2) + b - a, a, "lane-" + k,
                    130_000 if k == "music" else 240_000, level=(1.0, 0.5, 0.8)[i % 3], pan=(0.0, 0.0, 0.6, -0.6)[i % 4])
    p = new("still4")   # the same under a still picture: for an emulator, whose film cannot keep up
    p.clip("still.png", 0, FILM, muted=True, picture=True)
    for j, k in enumerate(("wav", "mp3", "m4a", "music")):
        for a, b in cuts(FILM, 25, 16 + j):
            p.sound("music.mp3" if k == "music" else f"{k}.{k}", 40_000 + a, 40_000 + b, a, "lane-" + k, 130_000 if k == "music" else 240_000)
    p = new("long4")   # four whole lanes under one film, to be cut while they play
    p.clip("film30.mp4", 0, FILM)
    for j, k in enumerate(("wav", "mp3", "m4a", "music")):
        p.sound("music.mp3" if k == "music" else f"{k}.{k}", 20_000 + j * 1_000, 20_000 + j * 1_000 + FILM, 0, "lane-" + k, 130_000 if k == "music" else 240_000)
    p = new("cuts200")   # a twenty-minute film
    for a, b in cuts(1_200_000, 200, 10):
        p.clip("long.mp4", a + 20_000, b + 20_000, length=1_260_000)
    p.sound("music.mp3", 7_000, 1_207_000, 0, "lane-music", 1_260_000)
    out = [q for q in out if (q.name == "cuts200") == long]
    for q in out:
        q.write(folder)
    print(" ".join(q.name for q in out))


# ── reading an export ──

def heard(path):
    raw = ff("-i", path, "-vn", "-ar", SR, "-f", "f32le", "-ac", 1, "-")
    return np.frombuffer(raw, "<f4").astype("f4")


def seen(path):
    """(when each frame is shown, the time its barcode says, or -1 while two pictures are blended), ms."""
    raw = ff("-i", path, "-an", "-vf", f"scale={COLS * 4}:{ROWS * 4}:flags=area,format=gray", "-fps_mode", "passthrough", "-f", "rawvideo", "-")
    v = np.frombuffer(raw, "u1").reshape(-1, ROWS * 4, COLS * 4).astype(float)
    cells = np.stack([v[:, b // COLS * 4 + 1:b // COLS * 4 + 3, b % COLS * 4 + 1:b % COLS * 4 + 3].mean(axis=(1, 2)) for b in range(BITS)], axis=1)
    clear = ((cells < 70) | (cells > 185)).all(axis=1)
    code = (cells > 128) @ (1 << np.arange(BITS - 1, -1, -1))
    when = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", path], check=True, capture_output=True, text=True).stdout
    when = np.sort(np.array([float(x.strip(",")) for x in when.split()])) * 1000
    n = min(len(when), len(code))
    return when[:n], np.where(clear[:n], code[:n], -1)


def loudness(x):
    """How loud, 1 ms at a time."""
    n = len(x) // 48
    return np.sqrt(np.convolve((x[:n * 48].reshape(n, 48) ** 2).mean(axis=1), np.ones(3) / 3, "same"))


def split(x):
    """Each band by itself; in pieces with a second to spare on either side, so a long film takes seconds and not minutes."""
    n, spare = 1 << 21, SR
    k = np.fft.rfftfreq(n, 1 / SR)
    out = {name: np.zeros(len(x), "f4") for name in BANDS}
    for at in range(0, len(x), n - 2 * spare):
        y = np.zeros(n)
        a, b = max(0, at - spare), min(len(x), at - spare + n)
        y[a - (at - spare):b - (at - spare)] = x[a:b]
        f = np.fft.rfft(y)
        for name, (lo, hi) in BANDS.items():
            m = min(n - 2 * spare, len(x) - at)
            out[name][at:at + m] = np.fft.irfft(np.where((k < lo) | (k > hi), 0, f), n)[spare:spare + m]
    return out


def place(got, want, reach):
    """How much later than expected (samples of what is given) want is found in got, which starts {reach} early; and how sure."""
    want, got = want - want.mean(), got - got.mean()
    n = 1 << int(np.ceil(np.log2(len(got) + len(want))))
    c = np.fft.irfft(np.fft.rfft(got, n) * np.conj(np.fft.rfft(want, n)), n)[:len(got) - len(want) + 1]
    run = np.concatenate([[0], np.cumsum(got ** 2)])
    there = run[len(want):] - run[:-len(want)]
    size = np.sqrt(np.maximum(max(1e-12, 0.02 * there.max()), there) * max(1e-12, np.dot(want, want)))   # next to nothing resembles anything
    s = c / size
    i = int(np.argmax(s))
    return i - reach, float(s[i])


class Sources:
    def __init__(self, folder):
        self.folder, self.kept = folder, {}

    def get(self, name):
        if name not in self.kept:
            p = f"{self.folder}/{name}.npy" if name.endswith(".mp4") else f"{self.folder}/{name.split('.')[0]}.npy"
            self.kept[name] = np.load(p, mmap_mode="r")
        return self.kept[name]


def judge(path, plan):
    x, src, rows = heard(path), Sources(plan["folder"]), []
    when, code = seen(path)
    layers = split(x)
    pieces = plan["pieces"]
    for p in pieces:
        if p.get("muted"):
            continue
        which = "film" if p["kind"] == "film" else p["src"].split(".")[0]
        y, s = layers[which], src.get(p["src"])
        start, end = p["at"] + p.get("clear", [0, 0])[0], p["at"] + p["span"] - p.get("clear", [0, 0])[1]
        shift = 0.0
        if p["kind"] == "film":   # the picture says where this piece really is
            i = np.flatnonzero((when >= start - 1) & (when < end - 1) & (code >= 0))
            i = [j for j in i if p["from"] - 60 <= code[j] <= p["to"] + 60]
            if not i:
                rows.append({"kind": which, "at": p["at"], "late": None, "why": "no picture"})
                continue
            # A frame stays until the next one, so a picture in its place shows a time up to one frame back, never ahead.
            # Then the place itself is the measure; a picture that is off its place takes the measure with it.
            # The first frame of a film, and of each part a long film is made in, is shown at once even when it belongs a few
            # ms later (a cut between two frames): the second furthest counts, when there are enough.
            far = [a / p["speed"] for a in sorted(code[j] - (p["from"] + (when[j] - p["at"]) * p["speed"]) for j in i)]
            ahead = far[-1] if far[-1] < 0 or len(far) < 5 else max(0, far[-2])
            # Media3 slowed a piece from its first frame, not from the cut: its picture came up to 100 ms early (AUD-slow, until 12-24).
            early = 3 + 10 * (p["speed"] != 1)
            shift = 0.0 if -45 / p["speed"] <= ahead <= early else -ahead
            if shift or ahead > 10:
                rows.append({"kind": "picture", "at": p["at"], "off": -ahead, "speed": p["speed"]})
        n = 160 / min(1, p["speed"])   # as much of the source at any speed: 40 ms of it, one burst, fits in many places
        spots = [(start, min(end, start + n)), (max(start, end - n), end)] if end - start < 2000 else \
                [(start, start + n)] + [(t, t + n) for t in np.arange(start + 5000, end - n - 240, 5000)] + [(end - n, end)]
        for a, b in spots:
            if b - a < 50:
                continue
            sa = p["from"] + (a - p["at"]) * p["speed"]
            reach = 1500.0
            if p["speed"] == 1:
                want = np.array(s[int(sa * 48):int((sa + b - a) * 48)], dtype=float)
                lo = int((a + shift - reach) * 48)
                got = y[max(0, lo):int((b + shift + reach) * 48)].astype(float)
                got = np.pad(got, (max(0, -lo), max(0, int((b - a + 2 * reach) * 48) - len(got) - max(0, -lo))))
                if np.dot(want, want) < 1e-6 or len(want) < 1000:
                    continue
                d, sure = place(got, want, int(reach * 48))
                # Pieces from all over may hold the same moment twice, close by: its own place counts first.
                off = int((reach - 60) * 48)
                d2, sure2 = place(got[off:len(got) - off], want, 60 * 48)
                if sure2 > 0.8 or sure2 > sure - 0.05:
                    d, sure = d2, sure2
                d /= 48
            else:   # stretched: the bursts still line up
                e = loudness(np.array(s[int(max(0, sa) * 48):int((sa + (b - a) * p["speed"]) * 48)], dtype=float))
                want = np.interp(np.arange(0, b - a) * p["speed"], np.arange(len(e)), e)
                lo = int((a + shift - 300) * 48)
                got = loudness(np.pad(y[max(0, lo):int((b + shift + 300) * 48)].astype(float), (max(0, -lo), 0)))
                if len(got) <= len(want) or want.std() < 1e-4:
                    continue
                d, sure = place(got, want, 300)
                d2, sure2 = place(got[240:len(got) - 240], want, 60) if len(got) - 480 > len(want) else (0, 0)   # its own place counts first here too
                if sure2 > 0.8 or sure2 > sure - 0.05:
                    d, sure = d2, sure2
            rows.append({"kind": which, "at": a, "late": float(d) if sure > 0.35 else None, "sure": sure, "why": "not heard" if sure <= 0.35 else ""})
        # what is missing just after the cut: the source against what came out, both 12 ms long
        if p["speed"] == 1 and end - start > 60:
            w = np.array(s[int(sa0 * 48):int((sa0 + 12) * 48)], dtype=float) if (sa0 := p["from"] + start - p["at"]) >= 0 else np.zeros(1)
            g = y[int((start + shift) * 48):int((start + shift + 12) * 48)].astype(float)
            m = np.array(s[int(sa0 * 48):int((sa0 + min(400, end - start)) * 48)], dtype=float)
            h = y[int((start + shift) * 48):int((start + shift + min(400, end - start)) * 48)].astype(float)
            if len(g) == len(w) and np.mean(w ** 2) > 0.3 * np.mean(m ** 2) and np.mean(m ** 2) > 0 and np.mean(h ** 2) > 0:
                rows.append({"kind": which, "at": start, "dip": 10 * np.log10((np.mean(g ** 2) + 1e-9) / np.mean(w ** 2) * np.mean(m ** 2) / np.mean(h ** 2))})
    return rows, when, code


def measure(path, planfile, quiet=False):
    plan = json.load(open(planfile))
    if not os.path.isdir(plan["folder"]):
        plan["folder"] = os.path.dirname(os.path.abspath(planfile))
    rows, when, _ = judge(path, plan)
    bad, said = 0, []
    for kind in BANDS:
        at = [r for r in rows if r["kind"] == kind and "dip" not in r]
        if not at:
            continue
        late = np.array([r["late"] for r in at if r["late"] is not None])
        lost = len(at) - len(late)
        if not len(late):
            bad = 1
            said.append(f"FAIL {plan['name']} {kind}: never heard ({len(at)} places)")
            continue
        half = max(1, len(late) // 4)
        ok = lost == 0 and np.abs(late).max() <= LIMIT
        bad |= not ok
        dips = [r["dip"] for r in rows if r["kind"] == kind and "dip" in r]
        said.append(("PASS " if ok else "FAIL ") + f"{plan['name']} {kind}: {len(late)} places, {late.min():+.1f} to {late.max():+.1f} ms, start {np.median(late[:half]):+.1f}, end {np.median(late[-half:]):+.1f}"
                    + f", {int((np.abs(late) > LIMIT).sum())} over {LIMIT:.0f} ms" + (f", {lost} not heard" if lost else "")
                    + (f"; first 12 ms after a cut {np.median(dips):+.1f} dB, worst {min(dips):+.1f}" if len(dips) > 2 else ""))
    opens = [r["dip"] for r in rows if "dip" in r and r["at"] == 0]   # the film's very first 12 ms (AUD-first)
    if opens:
        bad |= min(opens) < -3
        said.append(("FAIL " if min(opens) < -3 else "PASS ") + f"{plan['name']} opening: its first 12 ms are {min(opens):+.1f} dB against the source")
    off = [r["off"] for r in rows if r["kind"] == "picture"]
    if off:
        said.append(f"INFO {plan['name']} picture: {len(off)} pieces off their place, {min(off):+.0f} to {max(off):+.0f} ms (the film's sound is judged against the picture)")
    if any(p["speed"] < 1 for p in plan["pieces"]):
        slow = [r["off"] for r in rows if r["kind"] == "picture" and r["speed"] < 1]
        bad |= bool(slow)
        said.append(f"FAIL {plan['name']} slowed picture: {len(slow)} pieces off their cut, {min(slow):+.0f} to {max(slow):+.0f} ms" if slow else f"PASS {plan['name']} slowed picture: in its place in every piece")
    last = max(plan["pieces"], key=lambda p: p["at"] + p["span"])
    if not last.get("muted"):   # a player stops where the file says the sound does: its last packets must have a time of their own
        there = len(heard(path)) / 48
        ok = there >= plan["ms"] - 2
        bad |= not ok
        said.append(("PASS " if ok else "FAIL ") + f"{plan['name']} end: its sound goes on for {there:.0f} ms, should be {plan['ms']:.0f}")
    length = when[-1] - when[0] + np.median(np.diff(when))
    ok = abs(length - plan["ms"]) < 80
    bad |= not ok
    said.append(("PASS " if ok else "FAIL ") + f"{plan['name']} picture: {length:.0f} ms, should be {plan['ms']:.0f}")
    if not quiet:
        print("\n".join(said))
    return bad, said


# ── the preview, as heard ──

def score(plan):
    """What each kind of sound should be over the whole project, at 48 a millisecond."""
    src, out = Sources(plan["folder"]), {}
    for p in plan["pieces"]:
        if p.get("muted") or p["speed"] != 1:
            continue
        kind = "film" if p["kind"] == "film" else p["src"].split(".")[0]
        y = out.setdefault(kind, np.zeros(int(plan["ms"] * 48) + SR, "f4"))
        s = np.array(src.get(p["src"])[int(p["from"] * 48):int(p["to"] * 48)])
        a = int(p["at"] * 48)
        y[a:a + len(s)] = s[:len(y) - a] * p.get("level", 1.0)
    return out


def hear(pcmfile, planfile, quiet=False, x=None, data=None):
    """Every 40 ms: which moment of the film is heard, and which moment of each lane, in the same instant of the recording."""
    plan = json.load(open(planfile))
    if not os.path.isdir(plan["folder"]):
        plan["folder"] = os.path.dirname(os.path.abspath(planfile))
    x = np.fromfile(pcmfile, "<i2").astype("f4") / 32768 if x is None else x
    if len(x) < SR:
        said = [f"NOT MEASURED {plan['name']} preview: nothing was recorded"]
        if not quiet:
            print(said[0])
        return 1, said
    got, want, said, bad = split(x), score(plan), [], 0
    if "film" not in want:   # a still picture: the first lane stands for it, and is checked against the recording's own clock
        want["film"], got["film"] = want.pop("wav"), got["wav"]
    W_, REACH = 120, 700
    loud = np.flatnonzero(np.abs(got["film"]) > 0.05 * max(1e-9, np.abs(got["film"]).max()))
    if not len(loud) or np.abs(got["film"]).max() < 1e-3:
        said.append(f"NOT MEASURED {plan['name']} preview: the recording is silent (some phones capture nothing at volume 0)")
        if not quiet:
            print("\n".join(said))
        return 1, said
    # where the project starts in the recording: a second of the film's sound, found anywhere
    d = sure = first = 0
    for f in range(loud[0] + 4_800, min(loud[0] + 6 * SR, len(x) - SR), 9_600):   # where it is clearest: a film may change speed or be blended
        d_, s_ = place(want["film"][:12 * SR], got["film"][f:f + SR // 2], 0)
        if s_ > sure + 0.02:
            d, sure, first = d_, s_, f
        if sure > 0.97:
            break
    begin = (first - d) / 48
    times = np.arange(0, len(x) / 48 - begin - W_, 40)   # a film that stops takes longer than the project
    times = times[begin + times >= loud[0] / 48 + 20]   # it may have been started further on

    def track(kind, off):
        """The moment of the project heard at each instant (NaN: not found), and whether there should be something and is nothing."""
        now, loudness_ = np.full(len(times), np.nan), np.full(len(times), np.nan)
        whole = np.sqrt(np.mean(want[kind] ** 2))
        gains, near = [], 0
        for i, t in enumerate(times):
            o = off[i] if off is not None else near   # the film stops for a moment at its cuts: it is looked for where it was last
            a = int((begin + t) * 48)
            g = got[kind][max(0, a):a + W_ * 48]
            c = int((t + o) * 48)
            if len(g) < W_ * 48:
                continue
            lo = max(0, c - REACH * 48)
            w = want[kind][lo:c + (W_ + REACH) * 48]
            there = want[kind][max(0, c):c + W_ * 48]
            if len(w) <= len(g) or len(there) < 2000:
                continue
            level = np.sqrt(np.mean(g ** 2))
            if level > 1e-4:
                d, s = place(w, g, 0)
                size = np.sqrt(np.mean(want[kind][lo + d:lo + d + len(g)] ** 2))
                if s > 0.6 and size > 0.3 * whole:   # between two bursts almost anything looks alike
                    now[i] = (lo + d) / 48
                    near = now[i] - t
                    gains.append(level / size)
                    loudness_[i] = level / size
        # silence, 10 ms at a time, by the lane's own time: a lane that is late but whole is not called silent
        def level10(y):
            n = len(y) // 480
            return np.sqrt((y[:n * 480].reshape(n, 480) ** 2).mean(axis=1))
        o = now - times
        t10 = np.arange(times[0] + 5, times[-1], 10)
        o = np.interp(t10, times[~np.isnan(o)], o[~np.isnan(o)]) if (~np.isnan(o)).any() else np.zeros(len(t10))
        should, is_ = level10(want[kind]), level10(got[kind])
        mute = 0
        for t, d in zip(t10, o):
            c, a = int((t + d) / 10), int((begin + t) / 10)
            near = should[max(0, c - 1):c + 2]
            if gains and len(near) and a < len(is_) and near.min() > 0.5 * whole and is_[a] < 0.18 * np.median(gains) * near.min():
                mute += 10
        if data is not None:
            data[kind] = (times, now, loudness_, off)
        return now, mute

    film, hush = track("film", None)
    seen_ = ~np.isnan(film)
    if seen_.sum() < 3:
        said.append(f"FAIL {plan['name']} preview: what the lanes are measured by is hardly heard ({int(seen_.sum())} places)")
        if not quiet:
            print("\n".join(said))
        return 1, said
    off = np.interp(times, times[seen_], film[seen_] - times[seen_])   # how far the film's own clock is from the recording's
    said.append(f"INFO {plan['name']} preview film: heard in {seen_.mean() * 100:.0f}% of the places, silent for {hush} ms; it ran {off.min():+.0f} to {off.max():+.0f} ms against the clock, and fell {off[0] - off[-1]:.0f} ms behind")
    for kind in want:
        if kind == "film":
            continue
        now, mute = track(kind, off)
        late = (times + off - now)[~np.isnan(now)]
        if not len(late):
            bad = 1
            said.append(f"FAIL {plan['name']} preview {kind}: never heard")
            continue
        n = max(1, len(late) // 4)
        ok = np.percentile(np.abs(late), 95) <= LIMIT and mute <= 80
        bad |= not ok
        said.append(("PASS " if ok else "FAIL ") + f"{plan['name']} preview {kind}: {len(late)} places, median {np.median(late):+.1f} ms, 95% within {np.percentile(np.abs(late), 95):.1f}, "
                    f"{late.min():+.0f} to {late.max():+.0f}, start {np.median(late[:n]):+.1f}, end {np.median(late[-n:]):+.1f}; silent where it is loud in the project: {mute} ms")
    if not quiet:
        print("\n".join(said))
    return bad, said


def two(pcmfile, logfile):
    """How far the recording itself puts two outputs from where Android says they are heard (HearProofActivity, do two)."""
    import re
    x = np.fromfile(pcmfile, "<i2").astype("f4") / 32768
    t = np.arange(4_800) / SR
    env = np.sin(np.pi * np.arange(4_800) / 4_800)
    hits = []
    for a, b in ((600, 3_000), (6_000, 9_000)):
        w = env * np.sin(2 * np.pi * (a * t + (b - a) * t * t / 0.2))
        n = 1 << int(np.ceil(np.log2(len(x) + len(w))))
        c = np.abs(np.fft.irfft(np.fft.rfft(x, n) * np.conj(np.fft.rfft(w, n)), n)[:len(x)])
        top, at, one = c.max(), [], 0
        while one < len(c):
            if c[one] > 0.4 * top:
                p = one + int(np.argmax(c[one:one + 4_800]))
                at.append(p / 48)
                one = p + 12_000
            else:
                one += 1
        groups = []
        for h in at:   # seven sweeps, half a second apart, for each try
            if groups and h - groups[-1][-1] < 900:
                groups[-1].append(h)
            else:
                groups.append([h])
        hits.append(groups)
    said, off, awake = re.findall(r"TWO (\d+) low (-?\d+) high (-?\d+) known (\w+)", open(logfile, encoding="utf8", errors="ignore").read()), {"asleep": [], "awake": []}, re.findall(r"TWO \d+ .* recorder (\w+)", open(logfile, encoding="utf8", errors="ignore").read())
    print(f"INFO {len(said)} tries, {len(hits[0])} and {len(hits[1])} found in the recording")
    for (k, a, b, known), g, h, how in zip(said, *hits, awake or ["asleep"] * len(said)):
        real, rec = (int(b) - int(a)) / 1000, h[0] - g[0]
        print(f"INFO try {k}: the second begins {real:.1f} ms after the first, the recorder {how}, Android says ({known}); in the recording {rec:.1f} ms: the recording is off by {rec - real:+.1f} ms")
        if known == "true":
            off[how].append(rec - real)
    for how, o in off.items():
        if o:
            print(f"INFO with the recorder {how} it puts the second output {min(o):+.1f} to {max(o):+.1f} ms from where it is (middle {np.median(o):+.1f}), against the first")
    return 0


def compare(pcmfile, export, planfile):
    """Where each piece of each lane is against the film, and how loud: in the preview and in the export of the same project."""
    plan = json.load(open(planfile))
    a, b = {}, {}
    _, said = hear(pcmfile, planfile, quiet=True, data=a)
    print("\n".join(said))
    hear("", planfile, quiet=True, x=heard(export), data=b)
    if "film" not in a or "film" not in b:
        print(f"NOT MEASURED {plan['name']}: one of the two is silent")
        return 1
    bad = 0

    def piece(d, kind, p):
        t, now, loud, off = d[kind]
        i = (t >= p["at"]) & (t + 120 <= p["at"] + p["span"]) & ~np.isnan(now)
        if i.sum() < 2:
            return None
        return np.median((t + off - now)[i]), 20 * np.log10(np.median(loud[i]))

    ref = [20 * np.log10(np.nanmedian(d["film"][2])) for d in (a, b)]
    for kind in a:
        if kind == "film":
            continue
        place_, level = [], []
        lost = 0
        for p in plan["pieces"]:
            if p["kind"] == "film" or p["src"].split(".")[0] != kind:
                continue
            x, y = piece(a, kind, p), piece(b, kind, p)
            if y is None:
                continue
            if x is None:
                lost += 1
                continue
            place_.append(x[0] - y[0])
            level.append((x[1] - ref[0]) - (y[1] - ref[1]))
        if not place_:
            print(f"FAIL {plan['name']} {kind}: nothing to compare")
            bad = 1
            continue
        q, l = np.abs(place_), np.array(level)
        ok = q.max() <= 20 and np.abs(l).max() <= 1.0 and not lost
        bad |= not ok
        print(("PASS " if ok else "FAIL ") + f"{plan['name']} {kind}, preview against export: {len(q)} pieces, place within {q.max():.1f} ms (middle {np.median(place_):+.1f}), loudness {l.min():+.1f} to {l.max():+.1f} dB" + (f", {lost} not heard in the preview" if lost else ""))
    return bad


# ── does it see what it should? ──

def render(folder, plan, path, sin=None):
    """The export as it should be, from the sources; {sin} plants a fault in it."""
    n = int(plan["ms"] * 48) + SR // 10
    out, src = np.zeros(n), Sources(folder)
    frames = np.zeros(int(plan["ms"] * 30 / 1000), int)
    for i, p in enumerate(plan["pieces"]):
        s = np.array(src.get(p["src"])[p["from"] * 48:p["to"] * 48], dtype=float)
        if p["speed"] != 1:   # tape speed is enough here: only the bursts are compared
            s = np.interp(np.arange(0, len(s), p["speed"]), np.arange(len(s)), s)
        at = p["at"]
        if sin == "late":
            at += 21.3
        if sin == "growing":
            at += 0.8 * i
        if sin == "one" and i == 7:
            at += 14
        if sin == "dip":
            s[:12 * 48] *= 0.1
        a = int(round(at * 48))
        s = s[:max(0, n - a)]
        out[a:a + len(s)] += s
        if p["kind"] == "film":
            for j in range(len(frames)):
                t = j * 1000 / 30
                if p["at"] - 0.5 <= t < p["at"] + p["span"]:
                    m = p["from"] + (t - p["at"]) * p["speed"]
                    frames[j] = int(np.floor(m * 30 / 1000 + 1e-6) * 1000 / 30 + 0.5)
    ff("-f", "s16le", "-ar", SR, "-ac", 1, "-i", "pipe:0", path + ".wav", input=pcm(out * 0.6))
    ff("-f", "rawvideo", "-pix_fmt", "gray", "-s", f"{COLS * 2}x{ROWS * 2}", "-r", 30, "-i", "pipe:0", "-i", path + ".wav", "-vf", f"scale={W}:{H}:flags=neighbor,format=yuv420p",
       "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", "-b:a", "256k", path, input=picture(frames.tolist()).tobytes())


def selftest(folder):
    wrong = 0
    for name in ("plain", "cuts25", "speeds"):
        planfile = f"{folder}/{name}.plan.json"
        plan = json.load(open(planfile))
        for sin in (None, "late", "growing", "one") if name == "cuts25" else (None, "late"):
            render(folder, plan, f"{folder}/self.mp4", sin)
            bad, said = measure(f"{folder}/self.mp4", planfile, quiet=True)
            ok = bool(bad) == (sin is not None)
            wrong |= not ok
            print(("PASS " if ok else "FAIL ") + f"{name}, {sin or 'nothing wrong'}: " + ("a fault is found" if bad else "nothing is found"))
            if not ok or sin is None:
                print("     " + "\n     ".join(said))
    render(folder, json.load(open(f"{folder}/cuts25.plan.json")), f"{folder}/self.mp4", "dip")
    print("INFO a planted 20 dB dip after each cut reads as:", measure(f"{folder}/self.mp4", f"{folder}/cuts25.plan.json", quiet=True)[1][0].split(";")[-1])
    # the ear: the same project as the mixer would play it, 1.7 s into a recording
    planfile = f"{folder}/cuts25.plan.json"
    plan = json.load(open(planfile))
    want = score(plan)
    for sin in (None, "late", "hole"):
        x = np.zeros(int(plan["ms"] * 48) + 4 * SR, "f4")
        for kind, y in want.items():
            y = y.copy()
            if sin == "hole" and kind == "mp3":
                for p in plan["pieces"]:
                    if p["src"] == "mp3.mp3":
                        y[p["at"] * 48:(p["at"] + 90) * 48] = 0
            a = int(1700 * 48) + (int(35 * 48) if sin == "late" and kind == "wav" else 0)
            x[a:a + len(y)] += y[:len(x) - a] * 0.4
        x += np.random.default_rng(1).normal(0, 1e-4, len(x)).astype("f4")
        bad, said = hear("", planfile, quiet=True, x=x)
        ok = bool(bad) == (sin is not None)
        wrong |= not ok
        print(("PASS " if ok else "FAIL ") + f"the ear, {sin or 'nothing wrong'}: " + ("a fault is found" if bad else "nothing is found"))
        print("     " + "\n     ".join(said))
    return wrong


if __name__ == "__main__":
    what = sys.argv[1]
    if what == "make":
        make(sys.argv[2], "long" in sys.argv[3:])
    elif what == "projects":
        projects(sys.argv[2], sys.argv[3], "long" in sys.argv[4:])
    elif what == "measure":
        sys.exit(measure(sys.argv[2], sys.argv[3])[0])
    elif what == "compare":
        sys.exit(compare(sys.argv[2], sys.argv[3], sys.argv[4]))
    elif what == "two":
        sys.exit(two(sys.argv[2], sys.argv[3]))
    elif what == "hear":
        sys.exit(hear(sys.argv[2], sys.argv[3])[0])
    elif what == "selftest":
        sys.exit(selftest(sys.argv[2]))
