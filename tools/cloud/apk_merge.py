"""Rebuild a full release APK from an earlier full one plus a new code part (see apk_split.py).

Usage:  python -I tools/cloud/apk_merge.py <old full apk> <play-code.zip> <fixed-parts.json> <out apk>

Takes assets/, lib/ and joybrush/ from the old APK (refusing if any differs from the fingerprints of the new build)
and everything else from the new code part. The result is unsigned and not page-aligned: run zipalign (-P 16) and
apksigner on it afterwards.
"""
import json
import sys
import zipfile

FIXED = ("assets/", "lib/", "joybrush/")


def main(old, code, fixed_json, out):
    with open(fixed_json) as f:
        fixed = json.load(f)
    with zipfile.ZipFile(old) as o, zipfile.ZipFile(code) as c, zipfile.ZipFile(out, "w") as w:
        old_fixed = {i.filename: [i.CRC, i.file_size] for i in o.infolist() if i.filename.startswith(FIXED)}
        if old_fixed != fixed:
            diff = sorted(set(old_fixed) ^ set(fixed)) + [k for k in old_fixed if k in fixed and old_fixed[k] != fixed[k]]
            sys.exit(f"the old APK's big parts differ from the new build's ({len(diff)} entries, e.g. {diff[:3]}): not merging")
        for info in c.infolist():
            w.writestr(info, c.read(info), compress_type=info.compress_type)
        for info in o.infolist():
            if info.filename in old_fixed:
                w.writestr(info, o.read(info), compress_type=info.compress_type)
    print("merged:", out)


if __name__ == "__main__":
    main(*sys.argv[1:5])
