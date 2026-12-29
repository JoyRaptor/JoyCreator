"""A film into looks: small grey pictures, a few a second, as the camera hands them to the watcher.

For real films from a phone that stood still. They stay OUTSIDE the repository (they show people and rooms); only the
numbers the comparison prints may be kept.

    python -B tools/watch/film_to_looks.py <film or folder of films> <folder for the looks> [looks a second, 6]
    bash tools/jvm-harness/run-watcholdnew.sh <folder for the looks>

A .looks file: one line "LOOKS <width> <height> <looks a second>", then the pictures, one byte a point, row by row.
Needs ffmpeg on the PATH.
"""
import pathlib
import subprocess
import sys

WIDTH, HEIGHT = 320, 180


def looks(film: pathlib.Path, out: pathlib.Path, fps: int) -> int:
    grey = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(film), "-an", "-vf", f"fps={fps},scale={WIDTH}:{HEIGHT},format=gray",
         "-f", "rawvideo", "-"], capture_output=True, check=True).stdout
    count = len(grey) // (WIDTH * HEIGHT)
    with open(out, "wb") as f:
        f.write(f"LOOKS {WIDTH} {HEIGHT} {fps}\n".encode("ascii"))
        f.write(grey[:count * WIDTH * HEIGHT])
    return count


def main() -> int:
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    source, target = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    fps = int(sys.argv[3]) if len(sys.argv) > 3 else 6
    inside = pathlib.Path(__file__).resolve().parents[2]
    if inside in target.resolve().parents or target.resolve() == inside:
        print("the looks of real films stay outside the repository: choose another folder")
        return 2
    target.mkdir(parents=True, exist_ok=True)
    films = sorted(p for p in source.iterdir() if p.suffix.lower() in (".mp4", ".mov", ".mkv", ".webm")) if source.is_dir() else [source]
    for film in films:
        print(f"{film.name}: {looks(film, target / (film.stem + '.looks'), fps)} looks")
    return 0


if __name__ == "__main__":
    sys.exit(main())