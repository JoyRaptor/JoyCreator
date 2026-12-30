"""Host check (STYLE-1): the palette cyan (#22D3EE) and pink (#F43F8E) may be typed only in the
shared palette files. Anywhere else a code line must say Studio.ARMED / Studio.LIVE.
Comments are ignored. Files still owed (JoyBrush/Avatar/STU-7 are claimed, see the STYLE-1 card)
are listed in OWED and only shrink. ALLOWED holds single lines, each with why. KNOWN holds faults of the app that
are still there: each is told and passes, and fails the day it is mended, so that its line comes off. Run: python -B tools/check_palette_hex.py"""
import re, sys, pathlib
ROOT = pathlib.Path(__file__).resolve().parent.parent
PAT = re.compile(r'(0x(ff)?(22d3ee|f43f8e)\b|"#(ff)?(22d3ee|f43f8e)")', re.I)
PALETTE = {"studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java",
           "joybrush-android/src/main/res/values/jb_tokens.xml"}
OWED = {  # (12-22, STY-b: the JoyBrush board and selection views now read the palette)
    # editor colour-chip lists and web scene scripts: swatches the user picks, not accents
    "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java",
    "app/src/main/java/com/fadcam/ui/faditor/slides/SlideDesigns.java",
    "app/src/main/java/com/fadcam/ui/faditor/layers/ObjectPalette.java",
}
# (file, the line's own words) -> why it may stay
ALLOWED = {
    ("app/src/main/java/com/fadcam/fadrec/ui/fan/FanButton.java", "private static final int[] RAINBOW = {"):
        "the hover widget's rainbow: a wheel of every hue, which nobody edits; the cyan in it stands for itself, not for an accent",
}
# (file, the line's own words) -> the fault
KNOWN = {
    ("app/src/main/java/com/fadcam/ui/library/StoryBoardCardView.java", "tag = LibraryViews.line(c, 10f, 0xFF22D3EE, true, Type.MEDIUM);"):
        "a Story Board card's small tag types the cyan by hand, where it should say Studio.ARMED",
}
bad, seen = [], set()
for base in ("app/src/main/java", "joybrush-android/src/main", "joybrush/androidkit/src/main"):
    for p in (ROOT / base).rglob("*"):
        if p.suffix not in (".java", ".kt"): continue
        rel = p.relative_to(ROOT).as_posix()
        if rel in PALETTE or rel in OWED: continue
        for n, line in enumerate(p.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            s = line.strip()
            if s.startswith(("//", "*", "/*")): continue
            if not PAT.search(line): continue
            named = [k for k in (*ALLOWED, *KNOWN) if k[0] == rel and s.startswith(k[1])]
            seen.update(named)
            for k in named:
                if k in KNOWN: print(f"KNOWN FAULT, still there: {KNOWN[k]} ({rel}:{n})")
            if not named: bad.append(f"{rel}:{n}: {s[:100]}")
gone = [k for k in (*ALLOWED, *KNOWN) if k not in seen]
if gone:
    print("FAIL: mended or moved; take it off the list in tools/check_palette_hex.py:")
    print("\n".join(f"{f}: {w}" for f, w in gone))
if bad:
    print("FAIL: palette colour typed outside the palette:"); print("\n".join(bad))
if bad or gone: sys.exit(1)
print(f"ok: no stray cyan/pink hex outside the palette files ({len(ALLOWED)} line allowed, {len(KNOWN)} known fault)")
