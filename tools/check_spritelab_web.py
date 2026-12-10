#!/usr/bin/env python3
"""P062 check: the web SpriteLab on the site is the real tool, loads nothing from outside, and its pickup
instructions name buttons that really exist.  Run after tools/make_site.py.

  python -B tools/check_spritelab_web.py                    (exit 0 = fine)
  python -B tools/check_spritelab_web.py --fault <name>     plants a mistake in memory; the check MUST then fail
Faults: outside-link, fetch-call, stale-copy, wrong-button, no-link, missing-page
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"


def read(p):
    p = pathlib.Path(p)
    return p.read_text(encoding="utf-8") if p.is_file() else None


def run(fault=None):
    problems = []
    app = read(DOCS / "spritelab-app.html")
    guide = read(DOCS / "spritelab-web.html")
    wing = read(DOCS / "spritelab.html")
    source = read(ROOT / "tools/spritelab/SpriteLab.html")
    phone = read(ROOT / "app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java")

    if fault == "missing-page":
        guide = None
    if fault == "outside-link" and app:
        app = app.replace("<head>", '<head><link href="https://fonts.googleapis.com/css2?family=Outfit" rel="stylesheet">', 1)
    if fault == "fetch-call" and app:
        app = app.replace("<script>", "<script>fetch('https://example.com/x');", 1)
    if fault == "stale-copy" and app:
        app = app.replace("function buildJson(", "function buildJsonOLD(", 1)
    if fault == "wrong-button" and guide:
        guide = guide.replace("Import .sprite.json", "Open sprite file")
    if fault == "no-link" and wing:
        wing = wing.replace("spritelab-web.html", "")

    if app is None or guide is None or wing is None:
        return ["docs/spritelab-app.html, docs/spritelab-web.html or docs/spritelab.html is missing (run tools/make_site.py)"]
    if source is None or phone is None:
        return ["the SpriteLab sources are missing"]

    # 1. Nothing loads from outside the site.
    for m in re.finditer(r'(?:src|href)\s*=\s*["\'](https?:)?//[^"\']+', app):
        problems.append("spritelab-app.html loads from outside: " + m.group(0)[:80])
    for m in re.finditer(r"fetch\(|XMLHttpRequest|sendBeacon|WebSocket|@import\s+url", app):
        problems.append("spritelab-app.html makes or may make a network request: " + m.group(0))

    # 2. It is the real tool: the published page keeps the exporter and the file names the phone reads.
    for needle in ("function buildJson(", ".sprite.json", "spriteSchemaVersion", "Bake sheet + JSON"):
        if needle not in app:
            problems.append("spritelab-app.html no longer contains: " + needle)
    stripped = re.sub(r'<link[^>]*fonts\.(?:googleapis|gstatic)\.com[^>]*>[ \t]*\r?\n?', "", source)
    if app.replace("\r\n", "\n") != stripped.replace("\r\n", "\n"):
        problems.append("docs/spritelab-app.html is out of date with tools/spritelab/SpriteLab.html (run tools/make_site.py)")

    # 3. The pickup words match real buttons.
    if "Import .sprite.json" not in guide or 'chip("Import .sprite.json")' not in phone:
        problems.append("the guide's 'Import .sprite.json' step does not match the phone editor's button")
    if "Bake sheet + JSON" not in guide:
        problems.append("the guide does not name the 'Bake sheet + JSON' button")
    if "Bake sheet + JSON" not in source:
        problems.append("SpriteLab.html has no 'Bake sheet + JSON' button, so the guide names one that does not exist")
    if 'showSection("out")' not in phone:
        problems.append("the phone editor has no Out section for the guide to point at")

    # 4. The SpriteLab page links to the guide, the guide links to the tool.
    if 'href="spritelab-web.html"' not in wing:
        problems.append("docs/spritelab.html does not link to spritelab-web.html")
    if 'href="spritelab-app.html"' not in guide:
        problems.append("the guide does not link to the tool")
    return [p for p in problems if p]


def main(argv):
    fault = argv[argv.index("--fault") + 1] if "--fault" in argv else None
    problems = run(fault)
    for p in problems:
        print("FAIL", p)
    print(("FAILED" if problems else "PASS") + " check_spritelab_web" + (" (fault: %s)" % fault if fault else ""))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
