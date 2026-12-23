"""How far is each clap from its flash? (AUD-late; pairs with SyncProofActivity)

  python tools/sync_proof_measure.py make <folder>            the film and the two sounds (needs ffmpeg)
  python tools/sync_proof_measure.py <film> [notes]           notes: clap,high,top (default clap)
  python tools/sync_proof_measure.py <sound> <notes> <s,s,..> a file with no picture: where the claps should be
  python tools/sync_proof_measure.py <film> splits <folder>   three hisses in bands of their own (WAV, MP3, AAC), each split
                                                              into pieces that touch: where every piece really sits, and how
                                                              much is missing around each split

The film flashes white for one frame and claps at the same instant, five times. For each flash: when it is shown, and when
each note starts, in ms. + = the sound is late."""
import subprocess
import sys

import numpy as np

SR, FPS = 48000, 30
AT = [1.0, 3.2, 5.0, 7.4, 9.0]
NOTE = {"clap": 1500, "high": 4000, "top": 9000}
HISS = {"hiss.wav": (300, 1500, ["-c:a", "pcm_s16le"]), "hiss.mp3": (2500, 5000, ["-c:a", "libmp3lame", "-b:a", "192k"]),
        "hiss.m4a": (7000, 11000, ["-c:a", "aac", "-b:a", "192k"])}


def sound(path):
    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", path, "-vn", "-ar", str(SR), "-f", "f32le", "-ac", "1", "-"], check=True, capture_output=True).stdout
    return np.frombuffer(raw, "<f4").astype(float)


def band(x, lo, hi):
    f = np.fft.rfft(x)
    k = np.fft.rfftfreq(len(x), 1 / SR)
    f[(k < lo) | (k > hi)] = 0
    return np.fft.irfft(f, len(x))


def make(folder):
    for name, hz in NOTE.items():
        x = np.zeros(12 * SR)
        t = np.arange(int(0.03 * SR)) / SR
        for a in AT:
            i = round(a * SR)
            x[i:i + len(t)] = 0.6 * np.sin(2 * np.pi * hz * t) * np.exp(-t / 0.012)
        raw = (x * 32767).astype("<i2").tobytes()
        wav = f"{folder}/{name}.wav"
        subprocess.run(
                       ["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "pipe:0", wav], input=raw, check=True)
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", f"{folder}/top.wav", "-c:a", "libmp3lame", "-b:a", "192k", f"{folder}/top.mp3"], check=True)
    for name, (lo, hi, how) in HISS.items():
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", f"anoisesrc=d=12:c=white:r={SR}:a=0.5:seed={lo}", "-af",
                        f"highpass=f={lo}:p=2,highpass=f={lo}:p=2,lowpass=f={hi}:p=2,lowpass=f={hi}:p=2", "-ac", "1", *how, f"{folder}/{name}"], check=True)
    lit = "+".join(f"eq(n,{round(a * FPS)})" for a in AT)
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", f"color=c=black:s=640x360:r={FPS}:d=12",
                    "-i", f"{folder}/clap.wav", "-vf", f"drawbox=c=white:t=fill:enable='{lit}'", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                    "-g", "30", "-bf", "0", "-c:a", "aac", "-b:a", "192k", f"{folder}/clap.mp4"], check=True)


def flashes(film):
    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", film, "-an", "-vf", "scale=16:16,format=gray", "-fps_mode", "passthrough", "-f", "rawvideo", "-"],
                         check=True, capture_output=True).stdout
    light = np.frombuffer(raw, "u1").reshape(-1, 256).mean(axis=1)
    when = [float(l.strip(",")) for l in subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "frame=pts_time", "-of", "csv=p=0", film],
                                                        check=True, capture_output=True, text=True).stdout.split()]
    return [when[i] for i in range(len(light)) if light[i] > 100 and (i == 0 or light[i - 1] <= 100)]


def claps(film, hz):
    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", film, "-vn", "-ar", str(SR), "-f", "f32le", "-ac", "1", "-"], check=True, capture_output=True).stdout
    x = np.frombuffer(raw, "<f4").astype(float)
    f = np.fft.rfft(x)
    k = np.fft.rfftfreq(len(x), 1 / SR)
    f[(k < hz * 0.75) | (k > hz * 1.3)] = 0
    e = np.convolve(np.abs(np.fft.irfft(f, len(x))), np.ones(48) / 48, "same")
    loud = e > 0.3 * e.max()
    out = []
    for i in np.flatnonzero(loud[1:] & ~loud[:-1]):
        if not out or i / SR - out[-1] > 0.3:
            out.append(i / SR)
    return out


def splits(film, folder):
    """Every piece against the file it was cut from (SyncProofActivity's cuts): its place, and what is missing at its edges."""
    x, at = sound(film), [0]
    while at[-1] < 12000:
        at.append(min(12000, at[-1] + 437 + at[-1] % 91))
    worst = 0
    for name, (lo, hi, _) in HISS.items():
        y, src = band(x, lo, hi), band(sound(f"{folder}/{name}"), lo, hi)
        y, src = (np.pad(v, (0, max(0, 13 * SR - len(v)))) for v in (y, src))
        size = np.dot(y[SR:11 * SR], y[SR:11 * SR]) ** 0.5 / np.dot(src[SR:11 * SR], src[SR:11 * SR]) ** 0.5
        places, holes = [], []
        for a, b in zip(at, at[1:]):
            i, j = (a + 60) * 48, (b - 60) * 48
            w = y[max(0, i - 9600):j + 9600]
            n = 1 << int(np.ceil(np.log2(len(w) + j - i)))
            c = np.fft.irfft(np.fft.rfft(w, n) * np.conj(np.fft.rfft(src[i:j], n)), n)[:len(w) - (j - i) + 1]
            places.append((int(np.argmax(c)) - min(i, 9600)) / 48)
        for c in at[1:-1]:
            i, j = (c - 60) * 48, (c + 60) * 48
            power = np.convolve(y[i:j] ** 2, np.ones(96) / 96, "same") / size ** 2
            should = np.convolve(src[i:j] ** 2, np.ones(480) / 480, "same") + 1e-12
            holes.append(float(np.sum(power < 0.02 * should)) / 48)
        ok = max(map(abs, places)) < 1.5
        worst |= not ok
        print(("PASS " if ok else "FAIL ") + f"{name}: {len(places)} pieces, from their place (ms):", " ".join(f"{p:+.1f}" for p in places))
        print(f"INFO {name}: silence around a split: {np.mean(holes):.1f} ms on average, {max(holes):.1f} at most")
    return worst


def main():
    if sys.argv[1] == "make":
        return make(sys.argv[2])
    if len(sys.argv) > 2 and sys.argv[2] == "splits":
        return splits(sys.argv[1], sys.argv[3])
    film, notes = sys.argv[1], (sys.argv[2] if len(sys.argv) > 2 else "clap").split(",")
    seen, worst = [float(v) for v in sys.argv[3].split(",")] if len(sys.argv) > 3 else flashes(film), 0
    print(f"{len(seen)} flashes at", ", ".join(f"{s:.3f}" for s in seen))
    for n in notes:
        heard = claps(film, NOTE[n])
        off = [1000 * (min(heard, key=lambda h: abs(h - s)) - s) for s in seen] if heard else []
        ok = len(heard) == len(seen) and max(map(abs, off)) < 10
        worst |= not ok
        print(("PASS " if ok else "FAIL ") + f"{n}: {len(heard)} claps, from their flashes (ms):", ", ".join(f"{o:+.1f}" for o in off))
    return worst


sys.exit(main())
