"""STU-precut: the films and the cut-out files of SoundWalkPreCutTest, made with FFmpeg (the emulator cannot run the app's own).

    python tools/precut-films.py <ffmpeg>

Every picture shows its own number, in three rows of ten places: tens of seconds, seconds, tenths. Each second begins with 30 ms of a pitch
of its own (800 + 100 x second Hz). The cut-out files are made with PreTrimCache's command as it was until 2027-01-01, letter for letter.
"""
import math, os, struct, subprocess, sys

W, H, FPS, SECONDS, RATE = 320, 180, 10, 60, 48000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "androidTest", "assets", "precut")


def picture(n):
    rows = [bytearray([60]) * W for _ in range(H)]
    for top, place in ((16, n // 100), (76, n // 10 % 10), (136, n % 10)):
        for y in range(top, top + 28):
            rows[y][20 + 28 * place:20 + 28 * place + 28] = bytes([210]) * 28
    return b"".join(rows) + bytes([128]) * (W * H // 2)


def sound():
    x = []
    for i in range(SECONDS * RATE):
        s, into = i // RATE, i % RATE / RATE
        v = 0.02 * math.sin(2 * math.pi * 200 * i / RATE)
        if s >= 1 and into < 0.03:
            v += 0.5 * math.sin(2 * math.pi * (800 + 100 * s) * into)
        x.append(int(32767 * v))
    return struct.pack("<%dh" % len(x), *x)


def main(ffmpeg):
    os.makedirs(OUT, exist_ok=True)
    raw, wav = os.path.join(OUT, "raw.tmp"), os.path.join(OUT, "sound.tmp")
    with open(raw, "wb") as f:
        for n in range(SECONDS * FPS):
            f.write(picture(n))
    with open(wav, "wb") as f:
        f.write(sound())
    try:
        for name, every in (("often", 2), ("rare", 10)):
            subprocess.run([ffmpeg, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "yuv420p", "-s", f"{W}x{H}", "-r", str(FPS), "-i", raw,
                            "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", wav, "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "24",
                            "-g", str(every * FPS), "-keyint_min", str(every * FPS), "-sc_threshold", "0", "-c:a", "aac", "-b:a", "48k",
                            os.path.join(OUT, name + ".mp4")], check=True)
    finally:
        os.remove(raw)
        os.remove(wav)
    for name, start, end in (("often", 5, 8), ("often", 11, 14), ("rare", 19, 24)):
        pad = max(0, start - 10)
        out = os.path.join(OUT, f"{name}-{start}-{end}.mp4")
        cmd = '-copyts -ss %.3f -i "%s" -t %.3f -c copy -movflags +faststart -y "%s"' % (pad, os.path.join(OUT, name + ".mp4"), end - pad, out)
        subprocess.run(f'"{ffmpeg}" -v error {cmd}', check=True)
    print(subprocess.run([ffmpeg, "-version"], capture_output=True, text=True).stdout.splitlines()[0])
    for f in sorted(os.listdir(OUT)):
        print(f, os.path.getsize(os.path.join(OUT, f)))


main(sys.argv[1])