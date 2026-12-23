#!/usr/bin/env python3
"""LOB-DEMO: makes a room's lobby clip from any video, in the shape the app wants, with no jump where it loops.

  python tools/lobby-demos/make_clip.py studio "D:/clips/studio scene.mp4" --start 3 --seconds 8
  python tools/lobby-demos/make_clip.py joybrush "phone.mp4" --focus 0.35        a tall phone film: which part to keep
                                                                                 (0 = top or left, 1 = bottom or right)

It cuts the piece, fills 1280 x 720 without stretching, melts the end into the beginning, drops the sound, keeps it under
the size limit, and writes app/src/main/assets/lobby_demos/<room>.mp4. Needs ffmpeg.
"""
import argparse
import os
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
import check_lobby_demos as rules_of   # noqa: E402


def run(args):
    p = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, universal_newlines=True, errors="replace")
    if p.returncode:
        sys.exit("ffmpeg could not do it:\n" + p.stdout[-1500:])
    return p.stdout


def main():
    n, names = rules_of.rules()
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("room", choices=[x[:-4] for x in names])
    a.add_argument("video")
    a.add_argument("--start", type=float, default=0, help="where the piece begins, in seconds")
    a.add_argument("--seconds", type=float, default=8, help="how long the loop is (%g to %g)" % (n["CLIP_MIN_MS"] / 1000, n["CLIP_MAX_MS"] / 1000))
    a.add_argument("--melt", type=float, default=0.6, help="how long the end melts into the beginning, in seconds")
    a.add_argument("--focus", type=float, default=0.5, help="which part to keep when the video is another shape")
    a.add_argument("--out", default=rules_of.CLIPS, help="another folder to write to")
    o = a.parse_args()

    length = float(run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", o.video]).strip())
    need = o.seconds + o.melt
    if o.start + need > length + 0.05:
        sys.exit("The video is %.1f s long; %.1f s are needed from %.1f s on. Try --start or --seconds." % (length, need, o.start))

    w, h, m, t = n["CLIP_W"], n["CLIP_H"], o.melt, o.seconds
    # The loop starts m seconds in and ends by fading into those first m seconds: its last picture is followed by its first.
    graph = ("[0:v]fps=30,scale=%d:%d:force_original_aspect_ratio=increase:flags=lanczos,"
             "crop=%d:%d:(iw-ow)*%g:(ih-oh)*%g,setsar=1,format=yuv420p,split[x][y];"
             "[x]trim=%g:%g,setpts=PTS-STARTPTS,fps=30[body];[y]trim=0:%g,setpts=PTS-STARTPTS,fps=30[head];"
             "[body][head]xfade=transition=fade:duration=%g:offset=%g,format=yuv420p[v]"
             % (w, h, w, h, o.focus, o.focus, m, m + t, m, m, t - m))
    os.makedirs(o.out, exist_ok=True)
    out = os.path.join(o.out, o.room + ".mp4")
    base = ["ffmpeg", "-y", "-v", "error", "-ss", str(o.start), "-t", str(need + 0.1), "-i", o.video, "-filter_complex", graph,
            "-map", "[v]", "-an", "-map_metadata", "-1", "-c:v", "libx264", "-profile:v", "high", "-preset", "slow", "-g", "60"]
    with tempfile.TemporaryDirectory() as tmp:
        made = os.path.join(tmp, "clip.mp4")
        run(base + ["-crf", "22", "-movflags", "+faststart", made])
        want, log = n["CLIP_MAX_BYTES"] * 8 / t * 0.93, os.path.join(tmp, "two")
        for _ in range(4):                       # grainy film overshoots: ask for less until it fits
            size = os.path.getsize(made)
            if size <= n["CLIP_MAX_BYTES"]:
                break
            rate = str(int(want))
            want *= 0.7
            run(base + ["-b:v", rate, "-maxrate", rate, "-bufsize", rate, "-pass", "1", "-passlogfile", log, "-f", "null", os.devnull])
            run(base + ["-b:v", rate, "-maxrate", rate, "-bufsize", rate, "-pass", "2", "-passlogfile", log, "-movflags", "+faststart", made])
        data = open(made, "rb").read()
    with open(out, "wb") as f:
        f.write(data)
    print("%s: %.2f MB" % (out, len(data) / 1048576))
    if len(data) > n["CLIP_MAX_BYTES"]:
        print("Still too big: try fewer --seconds, or a piece with less grain and movement.")
    return rules_of.main([o.out])


if __name__ == "__main__":
    sys.exit(main())
