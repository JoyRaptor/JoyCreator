"""How far is each clap from its flash? (AUD-late; pairs with SyncProofActivity)

  python tools/sync_proof_measure.py make <folder>            the film and the two sounds (needs ffmpeg)
  python tools/sync_proof_measure.py <film> [notes]           notes: clap,high,top (default clap)
  python tools/sync_proof_measure.py <sound> <notes> <s,s,..> a file with no picture: where the claps should be
  python tools/sync_proof_measure.py <film> steady            three steady notes, each split into pieces that touch: any skip,
                                                              repeat or dip at a split (WAV 500 Hz, MP3 800, AAC 1300)

The film flashes white for one frame and claps at the same instant, five times. For each flash: when it is shown, and when
each note starts, in ms. + = the sound is late."""
import subprocess
import sys

import numpy as np

SR, FPS = 48000, 30
AT = [1.0, 3.2, 5.0, 7.4, 9.0]
NOTE = {"clap": 1500, "high": 4000, "top": 9000}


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
    for hz, name, how in ((500, "steady500.wav", ["-c:a", "pcm_s16le"]), (800, "steady800.mp3", ["-c:a", "libmp3lame", "-b:a", "192k"]), (1300, "steady1300.m4a", ["-c:a", "aac", "-b:a", "192k"])):
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", f"aevalsrc=0.2*sin(2*PI*{hz}*t):d=12:s={SR}", *how, f"{folder}/{name}"], check=True)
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


def steady(film):
    """Each note against a perfect one, 5 ms at a time: how far it is off its place (ms), and how much quieter (dB)."""
    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", film, "-vn", "-ar", str(SR), "-f", "f32le", "-ac", "1", "-"], check=True, capture_output=True).stdout
    x = np.frombuffer(raw, "<f4").astype(float)[int(0.1 * SR):int(11.8 * SR)]
    n = np.arange(len(x)) + int(0.1 * SR)
    worst = 0
    for hz, name in ((500, "WAV"), (800, "MP3"), (1300, "AAC")):
        step = SR // 100   # 10 ms: a whole number of waves of all three, so each is blind to the others
        k = len(x) // step
        z = (x * np.exp(-2j * np.pi * hz * n / SR))[:k * step].reshape(k, step).mean(axis=1) * 2
        turn = np.angle(z * np.conj(np.median(z.real) + 1j * np.median(z.imag)))
        off, dip = np.abs(turn) / (2 * np.pi * hz) * 1000, 20 * np.log10(np.abs(z) / np.median(np.abs(z)))
        ok = off.max() < 0.05 and dip.min() > -1.5
        worst |= not ok
        print(("PASS " if ok else "FAIL ") + f"{name}: {int(np.sum((off > 0.05) | (dip < -1.5)))} of {k} moments off; at most {off.max():.3f} ms out of place, {dip.min():+.1f} dB at the deepest")
    return worst


def main():
    if sys.argv[1] == "make":
        return make(sys.argv[2])
    if len(sys.argv) > 2 and sys.argv[2] == "steady":
        return steady(sys.argv[1])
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
