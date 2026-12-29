"""P105: the hard FFmpeg calls the app makes today, run and measured on the PC (tasks/audits/FFMPEG_REPLACEMENT_PLAN.md).

  python -B tools/ffmpeg-plan/calls.py films            make the test films in app/src/androidTest/assets/ffmpegplan
  python -B tools/ffmpeg-plan/calls.py run <folder>     today's commands with the PC's ffmpeg, results into <folder>
  python -B tools/ffmpeg-plan/calls.py measure <file..> what a film holds: frames in order, length, size, sound

The film counts its own frames: two grey blocks at the left say the frame's number, so an order, a lost frame or a
doubled one can be read back after any encoder. Its sound is 440 Hz (quiet) for 3 s, then 880 Hz (loud): where it changes
shows a shift of the sound against the picture to the sample. Needs ffmpeg and ffprobe on PATH; no other package.
The commands are the app's own, copied from the files named beside them.
"""
from pathlib import Path
import array
import math
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
FILMS = ROOT / "app/src/androidTest/assets/ffmpegplan"
W, H, FPS, FRAMES, RATE = 640, 360, 30, 180, 48000


def ff(*args, tool="ffmpeg"):
    head = [tool, "-v", "error"] + (["-nostdin", "-y"] if tool == "ffmpeg" else [])
    p = subprocess.run(head + [str(a) for a in args], capture_output=True)
    if p.returncode:
        raise SystemExit("%s failed: %s\n%s" % (tool, " ".join(map(str, args)), p.stderr.decode(errors="replace")[-800:]))
    return p.stdout


def films():
    FILMS.mkdir(parents=True, exist_ok=True)
    blocks = "nullsrc=s=320x%d:r=%d,geq=lum='if(lt(X,160),20+5*mod(N,40),20+40*floor(N/40))':cb=128:cr=128" % (H, FPS)
    picture = ["-f", "lavfi", "-i", "testsrc2=s=%dx%d:r=%d" % (W, H, FPS), "-f", "lavfi", "-i", blocks]
    tone = "if(lt(t,3),0.1*sin(2*PI*440*t),0.4*sin(2*PI*880*t))"
    sound = ["-f", "lavfi", "-i", "aevalsrc='%s|%s':s=%d:d=6" % (tone, tone, RATE)]
    x264 = ["-c:v", "libx264", "-preset", "veryfast", "-crf", 28, "-g", 30, "-pix_fmt", "yuv420p"]
    aac = ["-c:a", "aac", "-b:a", "128k"]
    # film: as the recorder writes it (fragments, no index, no B-frames). bfilm: as a film from elsewhere (B-frames, an
    # edit list), its index at the end
    for name, b, flags in (("film", 0, ["-movflags", "frag_keyframe+empty_moov+default_base_moof"]), ("bfilm", 2, [])):
        ff(*picture, *sound, "-filter_complex", "[0][1]overlay=0:0[v]", "-map", "[v]", "-map", "2:a", "-frames:v", FRAMES,
           *x264, "-bf", b, *aac, *flags, FILMS / (name + ".mp4"))
    # as a long export makes them: parts with a silent sound of their own, and the whole sound beside them
    for name, first in (("part1", 0), ("part2", 90)):
        ff(*picture, "-f", "lavfi", "-i", "anullsrc=r=%d:cl=stereo" % RATE, "-filter_complex",
           "[0][1]overlay=0:0,trim=start_frame=%d:end_frame=%d,setpts=PTS-STARTPTS[v]" % (first, first + 90),
           "-map", "[v]", "-map", "2:a", "-t", 3, *x264, "-bf", 0, *aac, FILMS / (name + ".mp4"))
    ff(*sound, *aac, FILMS / "sound.m4a")
    for f in sorted(FILMS.iterdir()):
        print(f.name, f.stat().st_size, "bytes")


def run(folder):
    out = Path(folder)
    out.mkdir(parents=True, exist_ok=True)
    film = FILMS / "film.mp4"
    print(ff("-version").decode().splitlines()[0])
    # playback/FragmentedMp4Remuxer.java:431
    ff("-i", film, "-c", "copy", "-movflags", "+faststart", out / "standard-pc.mp4")
    ff("-i", FILMS / "bfilm.mp4", "-c", "copy", "-movflags", "+faststart", out / "standard-b-pc.mp4")
    # ui/faditor/export/ExportManager.java:3282 (the list as JoinList writes it)
    parts = out / "concat_list.txt"
    parts.write_text("ffconcat version 1.0\nfile '%s'\nduration 3.000\nfile '%s'\n" % (
        (FILMS / "part1.mp4").as_posix(), (FILMS / "part2.mp4").as_posix()), encoding="utf-8")
    ff("-f", "concat", "-safe", 0, "-i", parts, "-i", FILMS / "sound.m4a", "-map", "0:v:0", "-map", "1:a:0", "-c", "copy",
       "-f", "mp4", "-movflags", "+faststart", out / "joined-pc.mp4")
    # ui/faditor/export/ReversePieces.java: pieceArgs, joinList, joinArgs, finishArgs, with ReversedSegmentCache's libx264
    times = sorted(float(t) for t in ff("-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", film,
                                        tool="ffprobe").decode().replace(",", " ").split())
    pieces = []
    for k in range(3):
        a, b = times[k * 60] - 1e-4, times[k * 60 + 59] + 1e-4
        seek = max(0.0, a - 0.5)
        ff("-copyts", "-ss", "%.6f" % seek, "-t", "%.6f" % (b - seek + 0.5), "-i", film, "-an", "-vf",
           "select='between(t,%.6f,%.6f)',reverse,setpts=PTS-STARTPTS" % (a, b), "-c:v", "libx264", "-preset", "veryfast",
           "-crf", 23, "-profile:v", "high", "-level", "4.0", "-maxrate", "12M", "-bufsize", "24M", "-pix_fmt", "yuv420p",
           "-g", 30, "-bf", 0, "-fps_mode", "passthrough", out / ("piece%d.mp4" % k))
        pieces.append(out / ("piece%d.mp4" % k))
    lst = out / "pieces.txt"
    lst.write_text("".join("file '%s'\nduration 2.000000\n" % p.resolve().as_posix() for p in reversed(pieces)), encoding="utf-8")
    ff("-f", "concat", "-safe", 0, "-i", lst, "-c", "copy", out / "pieces-joined.mp4")
    ff("-i", out / "pieces-joined.mp4", "-ss", "0.000", "-to", "6.000", "-i", film, "-map", "0:v", "-map", "1:a?", "-af",
       "areverse,asetpts=PTS-STARTPTS", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart",
       out / "reversed-pc.mp4")
    for f in pieces + [lst, parts, out / "pieces-joined.mp4"]:
        f.unlink()
    # ui/faditor/audio/LoudnessAnalyzer.java:94
    p = subprocess.run(["ffmpeg", "-hide_banner", "-nostdin", "-y", "-i", str(film), "-filter:a", "ebur128=framelog=verbose",
                        "-f", "null", "-"], capture_output=True)
    print("loudness of film.mp4:", [l.strip() for l in p.stderr.decode(errors="replace").splitlines() if l.strip().startswith("I:")][-1])
    measure([out / n for n in ("standard-pc.mp4", "standard-b-pc.mp4", "joined-pc.mp4", "reversed-pc.mp4")])


def atoms(path):
    names, at, data = [], 0, Path(path).read_bytes()
    while at + 8 <= len(data):
        size = int.from_bytes(data[at:at + 4], "big")
        if size == 1:
            size = int.from_bytes(data[at + 8:at + 16], "big")
        names.append(data[at + 4:at + 8].decode("latin1"))
        if size < 8:
            break
        at += size
    return names


def numbers(path):
    """The number each shown frame carries, in the order shown."""
    # the Y values as they are stored: a scaler would stretch them
    raw = ff("-i", path, "-map", "0:v:0", "-fps_mode", "passthrough", "-vf", "extractplanes=y,crop=320:1:0:180", "-f", "rawvideo", "-")
    out = []
    for i in range(0, len(raw) - 319, 320):
        fine, coarse = sum(raw[i + 40:i + 120]) / 80, sum(raw[i + 200:i + 280]) / 80
        out.append(round((fine - 20) / 5) + 40 * round((coarse - 20) / 40))
    return out


def sound(path):
    """Seconds of sound, where it changes loudness (s), and each half's level (dB)."""
    s = array.array("f", ff("-i", path, "-map", "0:a:0", "-ac", 1, "-ar", RATE, "-f", "f32le", "-"))
    n, win = len(s), 48
    level = [max(abs(v) for v in s[i:i + win * 3]) for i in range(0, n - win * 3, win)]
    up = level[len(level) // 4] < level[3 * len(level) // 4]
    hits = [i for i, v in enumerate(level) if v > 0.2]
    change = (hits[0] + 2 if up else hits[-1] + 1) * win / RATE if hits else float("nan")
    def db(part):
        return 20 * math.log10(max(1e-9, math.sqrt(sum(v * v for v in part) / max(1, len(part)))))
    return n / RATE, change, db(s[n // 8:3 * n // 8]), db(s[5 * n // 8:7 * n // 8])


def measure(paths):
    for p in map(Path, paths):
        nums = numbers(p)
        want = list(range(FRAMES))
        order = "0..179" if nums == want else "179..0" if nums == want[::-1] else "WRONG %s" % nums
        info = ff("-show_entries", "format=duration:stream=codec_type,codec_name,duration,start_time,width,height", "-of", "compact=nk=0:p=0", p,
                  tool="ffprobe").decode().split()
        length, change, a, b = sound(p)
        kinds = atoms(p)
        shown = sorted(float(t) for t in ff("-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", p,
                                            tool="ffprobe").decode().replace(",", " ").split())
        print("%s: %d bytes, %d frames in order %s; sound %.3f s, %.1f ms late against the picture, halves %.1f / %.1f dB; index %s" % (
            p.name, p.stat().st_size, len(nums), order, length, (change - shown[90]) * 1000, a, b,
            "first" if "moov" in kinds and kinds.index("moov") < kinds.index("mdat") else "last"))
        print("   " + " ; ".join(info))


if __name__ == "__main__":
    what = sys.argv[1] if len(sys.argv) > 1 else ""
    if what == "films":
        films()
    elif what == "run" and len(sys.argv) == 3:
        run(sys.argv[2])
    elif what == "measure" and len(sys.argv) > 2:
        measure(sys.argv[2:])
    else:
        raise SystemExit(__doc__)
