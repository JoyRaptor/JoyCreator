"""STU-latesound: the films of SoundWalkLateSoundTest, made with FFmpeg as an edited film comes from elsewhere.

    python tools/late-films.py <ffmpeg>

20 s: each second begins with 30 ms of a pitch of its own (1000 + 150 x second Hz), and the picture's block stands right for its first
0.2 s. In late-<ms>.mp4 the sound begins that much after the picture, as a microphone switched on late; hum.mp4 has no such pitches.
"""
import math, os, struct, subprocess, sys

W, H, FPS, SECONDS, RATE = 320, 180, 20, 20, 48000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "androidTest", "assets", "latesound")


def picture(right):
    y, u, v = bytearray([90]) * (W * H), bytearray([128]) * (W * H // 4), bytearray([128]) * (W * H // 4)
    left = 230 if right else 10
    for row in range(40, 140):
        y[row * W + left:row * W + left + 60] = bytes([160]) * 60
        if row % 2 == 0:
            at = row // 2 * (W // 2) + left // 2
            u[at:at + 30], v[at:at + 30] = bytes([60]) * 30, bytes([190]) * 30
    return bytes(y + u + v)


def sound(clicks, first):
    x = []
    for i in range(round(first * RATE), SECONDS * RATE):
        s, into = i // RATE, i % RATE / RATE
        v = 0.02 * math.sin(2 * math.pi * 200 * i / RATE)
        if clicks and s >= 1 and into < 0.03:
            v += 0.5 * math.sin(2 * math.pi * (1000 + 150 * s) * into)
        x.append(int(32767 * v))
    return struct.pack("<%dh" % len(x), *x)


def main(ffmpeg):
    os.makedirs(OUT, exist_ok=True)
    raw, wav = os.path.join(OUT, "raw.tmp"), os.path.join(OUT, "sound.tmp")
    shown = {r: picture(r) for r in (False, True)}
    with open(raw, "wb") as f:
        for n in range(SECONDS * FPS):
            f.write(shown[n >= FPS and n % FPS < FPS // 5])
    try:
        for name, clicks, late in [("hum", False, 0)] + [("late-%d" % ms, True, ms / 1000) for ms in (0, 170, 340, 500, 2500)]:
            with open(wav, "wb") as f:
                f.write(sound(clicks, late))
            subprocess.run([ffmpeg, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "yuv420p", "-s", f"{W}x{H}", "-r", str(FPS), "-i", raw,
                            "-itsoffset", str(late), "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", wav, "-map", "0:v", "-map", "1:a",
                            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "26", "-g", str(FPS), "-c:a", "aac", "-b:a", "64k",
                            "-fflags", "+bitexact", "-flags", "+bitexact", os.path.join(OUT, name + ".mp4")], check=True)
    finally:
        os.remove(raw)
        os.remove(wav)
    for f in sorted(os.listdir(OUT)):
        print(f, os.path.getsize(os.path.join(OUT, f)))


main(sys.argv[1])