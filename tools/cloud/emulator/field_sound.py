"""The test sound for the field checks (FLD-a, FLD-c, FLD-g): field_sound.py <speech clip> <out.raw>

Raw 44.1 kHz mono 16-bit, 56 s: a room that hums at -44 dB (what the Note 9 measured in a living room), somebody talking from
12 to 19 s and again from 34 to 41 s, with one bang at 37 s. Played INTO the recorder (FieldTakeProbe), never out loud.
"""
import array
import math
import random
import subprocess
import sys

RATE = 44100
TALKS = (12.0, 34.0)
BANG = 37.0


def main(clip, out):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", clip, "-ac", "1", "-ar", str(RATE), "-f", "s16le", "-"],
                         stdout=subprocess.PIPE, check=True).stdout
    talk = array.array("h", raw[: len(raw) // 2 * 2])[: 7 * RATE]
    top = max(abs(v) for v in talk)
    rnd = random.Random(9)
    hum = 32767 * 10 ** (-44 / 20)
    s = [hum * (0.9 * math.sqrt(2) * math.sin(2 * math.pi * 110 * i / RATE) + 0.4 * rnd.uniform(-1, 1)) for i in range(56 * RATE)]
    for at in TALKS:
        a = int(at * RATE)
        for i, v in enumerate(talk):
            s[a + i] += v / top * 0.2 * 32767
    for i in range(int(0.08 * RATE)):
        s[int(BANG * RATE) + i] += 0.95 * 32767 * math.exp(-i / (0.02 * RATE)) * math.sin(2 * math.pi * 180 * i / RATE)
    with open(out, "wb") as f:
        array.array("h", (max(-32768, min(32767, int(v))) for v in s)).tofile(f)
    rms = math.sqrt(sum(v * v for v in s[: 10 * RATE]) / (10 * RATE)) / 32767
    says = math.sqrt(sum(v * v for v in s[12 * RATE: 19 * RATE]) / (7 * RATE)) / 32767
    print("room %.1f dB, talk %.1f dB, %d bytes" % (20 * math.log10(rms), 20 * math.log10(says), 2 * len(s)))


main(sys.argv[1], sys.argv[2])
