"""STU-aacindex: the films of SoundWalkPickedTest, made with FFmpeg from tools/late-films.py's late-0.mp4, whose first piece of sound
plays 21 ms before 0.

    python tools/picked-films.py <ffmpeg>

picked-hole.mp4: eight pieces of sound (171 ms) are gone in every second one, the others keep their times.
picked-clock.mp4: the microphone gives 1 % more sound than its clock says; every click still stands at its second by the clock.
"""
import math, os, struct, subprocess, sys

RATE, SECONDS, FAST = 48000, 20, 1.01
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "androidTest", "assets", "latesound")


def sound():
    x = []
    for i in range(round(SECONDS * RATE * FAST)):
        t = i / RATE / FAST
        s, into = int(t), t % 1
        v = 0.02 * math.sin(2 * math.pi * 200 * t)
        if s >= 1 and into < 0.03:
            v += 0.5 * math.sin(2 * math.pi * (1000 + 150 * s) * into)
        x.append(int(32767 * v))
    return struct.pack("<%dh" % len(x), *x)


def main(ffmpeg):
    whole, wav, aac = (os.path.join(OUT, n) for n in ("late-0.mp4", "sound.tmp", "sound.tmp.mp4"))
    plain = ["-fflags", "+bitexact", "-flags", "+bitexact"]
    run = lambda *a: subprocess.run([ffmpeg, "-v", "error", "-y", *a], check=True)
    try:
        run("-i", whole, "-map", "0", "-c", "copy", "-bsf:a", "noise=amount=0:drop='between(mod(pts*tb,2),0.3,0.47)'", *plain, os.path.join(OUT, "picked-hole.mp4"))
        with open(wav, "wb") as f:
            f.write(sound())
        run("-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", wav, "-c:a", "aac", "-b:a", "64k", *plain, aac)
        run("-i", whole, "-i", aac, "-map", "0:v", "-map", "1:a", "-c", "copy", "-bsf:a", f"setts=ts=(N-1)*1024/{FAST}:duration=1024/{FAST}", *plain,
            os.path.join(OUT, "picked-clock.mp4"))
    finally:
        for f in (wav, aac):
            if os.path.exists(f):
                os.remove(f)


main(sys.argv[1])