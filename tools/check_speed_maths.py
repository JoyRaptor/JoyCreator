#!/usr/bin/env python3
"""STU-8e: speed maths go through PreviewClock, and play goes through the player manager.

Two kinds of line are counted in Studio's code:

  speed   a time multiplied or divided by a clip's speed by hand ("pos / speed", "ms * clip.getSpeedMultiplier()").
          Each one is a place where film time and timeline time can be mixed up: STU-8e found three (a sped-up loop's
          playhead two seconds ahead, its stored time half the playhead, a layer move resuming half-way). The one
          home for these conversions is model/PreviewClock (editorMs, clipMediaMs, seekMediaMs).
  play    a player told to play directly (".play()" or "setPlayWhenReady(true)" on anything but playerManager).
          STU-8d: players that played on after the user's pause (the old player under the engine, a transition's
          second player). The one owner of play is the player manager and its PlayIntent.

Many counted lines were older than this rule, so it is a RATCHET: each file keeps its count in
tools/speed_maths_baseline.json and may only go down. A new file starts at 0. Since 12-17 every count is 0.

Not counted, each for a reason written below: the TIME AUTHORITIES (the classes that define a clip's, a sound clip's
or the export's clock, where the maths has to live), the PLAY OWNERS (the player classes themselves), RATES (a frame
rate, pixels per ms or a playback rate scaled by a speed, which is not a time changing clocks), and a line marked
"// lint: own clock (<why>)" for a player that is not the film's (a count-in tick).

    python -B tools/check_speed_maths.py             # fails if a file has more than its baseline
    python -B tools/check_speed_maths.py --list      # every counted line, file:line
    python -B tools/check_speed_maths.py --update    # after you REMOVED some: lower the baseline
    python -B tools/check_speed_maths.py --selftest  # a planted line of each kind is caught
"""
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
BASE = os.path.join(ROOT, "tools", "speed_maths_baseline.json")
ROOM = "app/src/main/java/com/fadcam/ui/faditor"
HOME = {"app/src/main/java/com/fadcam/ui/faditor/model/PreviewClock.java",
        "app/src/main/java/com/fadcam/ui/faditor/model/SpeedSpan.java"}
F = "app/src/main/java/com/fadcam/ui/faditor/"
# Time authorities: the speed maths of these classes IS the definition every other line must call.
AUTHORITY = {
    F + "model/Clip.java": "a clip's own source/visual time (loop passes, trimmed length)",
    F + "model/AudioClip.java": "a sound clip's own source/timeline time",
    F + "model/TimeMap.java": "the export's time map (STU-5)",
    F + "model/FootageSpans.java": "footage spans for motion blur, in source and editor microseconds",
    F + "model/SplitPoint.java": "where a split lands, the one split rule",
    F + "model/ItemOps.java": "a lane item's own in/out at its speed (trim, split, slip)",
    F + "model/LinkedPairMirror.java": "a linked pair's edit mirrored at each partner's speed",
    F + "model/WaveformOverlayInstance.java": "a visualiser's own runtime source clock",
    F + "timeline/FrameGrid.java": "the timeline's frame grid in source frames",
    F + "compositor/PreviewDecoderClock.java": "the preview decoder's source-to-editor clock",
    F + "compositor/MasterPlaybackEngine.java": "the gapless engine's clock (its positions are source ms)",
    F + "motion/flow/FastFootagePreviewOwner.java": "motion flow's own source-pair fraction",
}
# Play owners: the player classes; everyone else plays through playerManager.
PLAY_OWNER = {
    F + "player/FaditorPlayerManager.java": "the film's player manager (PlayIntent)",
    F + "player/NextClipPlayer.java": "the next clip's player, started only by the player manager (rollNext)",
    F + "compositor/MasterPlaybackEngine.java": "the gapless engine the manager drives",
    F + "compositor/AudioClipPreviewPlayer.java": "the sound lanes' player",
    F + "audio/live/LaneOutput.java": "the sound lanes' one output (AUD-live), which follows the film",
    F + "compositor/PipSoundTier.java": "a picture-in-picture's sound player",
    F + "compositor/OverlayVideoPreviewView.java": "a picture-in-picture's picture player",
    F + "audio/ScrubEngine.java": "the scrub sound's own AudioTrack",
    F + "compositor/DecoderBudgetProbeActivity.java": "a decoder probe screen, no film",
}
RATE = re.compile(r"framesPerSecond|[fF]ps\b|\bpx[A-Z]\w*|\w*Px\b|PlaybackParameters|particleSpeed")
OWN_CLOCK = re.compile(r"//\s*lint: own clock \(.+\)")

SPEEDISH = r"(?:\w+\.)*(?:getSpeedMultiplier\(\)|getSpeed\(\)|\w*[sS]peed\w*)"
SPEED = re.compile(r"[*/]\s*\(?\s*(?:\(\s*(?:double|float|long)\s*\)\s*)?" + SPEEDISH + r"(?![\w(])"
                   r"|" + SPEEDISH + r"\s*\)?\s*\*\s*\(?\s*\w*(?:[mM]s|[uU]s|[pP]os|[tT]ime)\w*\b")
PLAY = re.compile(r"(\w+)\s*\.\s*(?:play\(\)|setPlayWhenReady\(\s*true\s*\))")
OWNER = {"playerManager", "this", "super"}


def code_of(line):
    s = line.split("//")[0]
    t = s.strip()
    if t.startswith(("*", "/*")):
        return ""
    return re.sub(r'"(?:[^"\\]|\\.)*"', '""', s)


def counted(text, rel=""):
    out = []
    for n, line in enumerate(text.split("\n"), 1):
        c = code_of(line)
        if not c or OWN_CLOCK.search(line):
            continue
        if SPEED.search(c) and rel not in AUTHORITY and not RATE.search(c):
            out.append(("speed", n, line.strip()))
        if rel not in PLAY_OWNER:
            for m in PLAY.finditer(c):
                if m.group(1) not in OWNER:
                    out.append(("play", n, line.strip()))
    return out


def scan():
    res = {}
    for d, _, files in os.walk(os.path.join(ROOT, ROOM)):
        for f in files:
            if not f.endswith(".java"):
                continue
            p = os.path.join(d, f)
            rel = os.path.relpath(p, ROOT).replace("\\", "/")
            if rel in HOME:
                continue
            hits = counted(open(p, encoding="utf-8", errors="replace").read(), rel)
            if hits:
                res[rel] = hits
    return res


def selftest():
    base = "class A {\n  long f(Clip c, long pos) {\n    return pos;\n  }\n}\n"
    planted = {
        "speed": "class A {\n  long f(Clip c, long pos) {\n    float speed = c.getSpeedMultiplier();\n    return (long) (pos / speed);\n  }\n}\n",
        "speed2": "class A {\n  long f(Clip c, long ms) {\n    return (long) (ms * c.getSpeedMultiplier());\n  }\n}\n",
        "play": "class A {\n  void f() {\n    player.play();\n  }\n}\n",
        "play2": "class A {\n  void f() {\n    exo.setPlayWhenReady(true);\n  }\n}\n",
    }
    allowed = ("class A {\n  void f() {\n    playerManager.play();\n    // pos / speed in a comment\n    String s = \"x / speed\";\n"
               "    float pxPerSrcMs = pxPerEffMs / sd.speed;\n    int r = env.framesPerSecond * kc.getSpeed();\n"
               "    at.play();   // lint: own clock (a tick)\n  }\n}\n")
    authority = "class A {\n  long f(Clip c, long pos) {\n    return (long) (pos / c.getSpeedMultiplier());\n  }\n}\n"
    ok_auth = len(counted(authority, F + "model/Clip.java")) == 0 and len(counted(authority, F + "X.java")) == 1
    print("selftest: a time authority's own maths is not counted, the same line elsewhere is: %s" % ok_auth)
    ok = ok_auth and len(counted(base)) == 0 and len(counted(allowed)) == 0
    for k, t in planted.items():
        got = counted(t)
        print("selftest %-6s caught %d" % (k, len(got)))
        ok = ok and len(got) == 1
    print("selftest: clean code 0, allowed code %d" % len(counted(allowed)))
    print("SELFTEST " + ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


def main():
    if "--selftest" in sys.argv:
        return selftest()
    res = scan()
    counts = {k: len(v) for k, v in sorted(res.items())}
    if "--list" in sys.argv:
        for f, hits in sorted(res.items()):
            for kind, n, line in hits:
                print("%s:%d [%s] %s" % (f, n, kind, line[:140]))
        print("%d lines in %d files" % (sum(counts.values()), len(counts)))
        return 0
    base = json.load(open(BASE, encoding="utf-8")) if os.path.exists(BASE) else {}
    if "--update" in sys.argv:
        new = {f: min(c, base.get(f, c)) if f in base else c for f, c in counts.items()}
        if os.path.exists(BASE) and any(c > base.get(f, 0) for f, c in counts.items()):
            print("refused: a file is OVER its baseline; remove the new lines instead of raising it")
            return 1
        json.dump(new, open(BASE, "w", encoding="utf-8", newline="\n"), indent=1, sort_keys=True)
        open(BASE, "a", encoding="utf-8", newline="\n").write("\n")
        print("baseline: %d lines in %d files" % (sum(new.values()), len(new)))
        return 0
    over = [(f, c, base.get(f, 0)) for f, c in counts.items() if c > base.get(f, 0)]
    for f, c, b in over:
        print("FAIL %s: %d hand speed-maths / direct play lines, baseline %d" % (f, c, b))
        for kind, n, line in res[f]:
            print("   %s:%d [%s] %s" % (f, n, kind, line[:140]))
    print("speed maths lint: %d lines in %d files (baseline %d); %s"
          % (sum(counts.values()), len(counts), sum(base.values()), "FAIL" if over else "PASS"))
    print("Use PreviewClock (editorMs, clipMediaMs, seekMediaMs) for film/timeline time, and playerManager to play.")
    return 1 if over else 0


if __name__ == "__main__":
    sys.exit(main())
