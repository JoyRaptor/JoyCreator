#!/usr/bin/env python3
"""DUMP-1a guard: the debug-only view-tree dump hook must never reach a release build.

Android merges src/main into every build and src/debug only into debug variants. So the hook's classes may exist only
under app/src/debug, and no manifest other than the debug one may name them. Exit 1 on a violation.
"""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src"
NAMES = ("ViewTreeDump",)


def violations():
    bad = []
    for flavour in SRC.iterdir():
        if not flavour.is_dir() or flavour.name == "debug":
            continue
        for path in flavour.rglob("*"):
            if not path.is_file() or path.suffix not in (".java", ".kt", ".xml", ".gradle", ".kts"):
                continue
            if any(n in path.name for n in NAMES):
                bad.append(f"{path.relative_to(ROOT)}: a debug-only hook file outside src/debug")
                continue
            try:
                text = path.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            if any(n in text for n in NAMES):
                bad.append(f"{path.relative_to(ROOT)}: names a debug-only hook")
    debug = SRC / "debug"
    if not (debug / "java" / "com" / "fadcam" / "debug" / "ViewTreeDump.java").exists():
        bad.append("app/src/debug: the ViewTreeDump hook is missing (DUMP-1a)")
    manifest = debug / "AndroidManifest.xml"
    if not manifest.exists() or "ViewTreeDumpReceiver" not in manifest.read_text(encoding="utf-8"):
        bad.append("app/src/debug/AndroidManifest.xml does not declare the hook")
    return bad


if __name__ == "__main__":
    found = violations()
    for line in found:
        print("FAIL", line)
    print("check_debug_only_hooks:", "FAILED" if found else "ok (the view-tree dump hook lives only in app/src/debug)")
    sys.exit(1 if found else 0)
