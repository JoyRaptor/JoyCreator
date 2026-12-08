"""Split a release APK for a small download (variant playReleaseDex of .github/workflows/build.yml).

Usage:  python -I tools/cloud/apk_split.py <apk> <out dir>

Writes into <out dir>:
  play-code.zip         every entry except assets/, lib/ and joybrush/ (the shrinker's code, resources, manifest)
  fixed-parts.json      name -> [crc32, size] of the entries left out

tools/cloud/apk_merge.py puts the two back together beside an earlier full APK of the same app, after checking the
left-out parts are identical in it. Nothing here signs anything.
"""
import json
import os
import sys
import zipfile

FIXED = ("assets/", "lib/", "joybrush/")  # the big parts a shrinker rule change cannot touch


def main(apk, out):
    os.makedirs(out, exist_ok=True)
    fixed = {}
    with zipfile.ZipFile(apk) as src, zipfile.ZipFile(os.path.join(out, "play-code.zip"), "w") as code:
        for info in src.infolist():
            if info.filename.startswith(FIXED):
                fixed[info.filename] = [info.CRC, info.file_size]
                continue
            code.writestr(info, src.read(info), compress_type=info.compress_type)
    with open(os.path.join(out, "fixed-parts.json"), "w") as f:
        json.dump(fixed, f, indent=0, sort_keys=True)
    print(f"{len(fixed)} big entries fingerprinted, the rest kept")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
