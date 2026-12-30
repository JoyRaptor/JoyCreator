#!/usr/bin/env python3
"""Collects the English words a person can see and flags the ones that read badly.

    python -B tools/check_visible_words.py             # the hard rules; exit 1 on any hit
    python -B tools/check_visible_words.py --dump F    # also write every word found (where, key, text) to file F
    python -B tools/check_visible_words.py --soft      # also list what needs a person's judgement

Reads the English resources of every module and the literals handed straight to screens in Java/Kotlin (setText, toasts,
dialog titles, hover labels). Hard rules, which must stay at zero:
  OLDNAME  FadCam, FadRec, Faditor, VisLab, TextLab: the final names are Joy Creator, Studio, MusicScape and TitleScreen
           (credit lines and names of real old folders are listed in ALLOWED)
  JARGON   words only a programmer knows
  VAGUE    an error that is only "Error" / "Failed" / "Something went wrong"
  SPELL    a known misspelling, a doubled word, or a space before a comma or full stop
A fault of the app that is still there stands in KNOWN: it is told and passes, and fails the day it is mended, so that its line
comes off.
Standard library only.
"""
import argparse
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SRC = ["app/src/main", "app/src/play", "joybrush/androidkit/src/main", "joybrush/core/src/commonMain", "joybrush-android/src/main", "studiokit/src/main"]

OLD = re.compile(r"fad\s?cam|fad\s?rec\b|faditor|fad\s?shot|fad\s?mic|fad\s?drive|vis\s?lab|text\s?lab", re.I)
JARGON = re.compile(
    r"\b(null|exception|stack ?trace|uri|json|codec|muxer|demuxer|encoder|decoder|bitrate|keyframe interval|gop|opengl|egl|"
    r"shader|gpu|cpu|ndk|jni|native library|intent|activity|fragment|bitmap|buffer|cache|metadata|sidecar|manifest|"
    r"parse|parser|payload|endpoint|localhost|http \d+|timeout|init(ialize|ialise)?d?|instance|invalid|illegal|unsupported|"
    r"saf|pcm|ffmpeg|mediapipe|vosk|whisper|onnx|webview|regex|boolean|debug|runtime|ui thread|render(er)?|rasteri[sz]e|z-order|"
    r"rider|playhead|spine|bone|ik|parent(ed|ing)?|easing|bezier|lut|alpha|chroma|hdr|hevc|h\.?26[45]|vbr|cbr|fps)\b", re.I)
HARD_JARGON = re.compile(
    r"\b(null|exception|stack ?trace|uri|muxer|demuxer|egl|jni|ndk|native library|intent|saf|pcm|ffmpeg|onnx|webview|regex|"
    r"boolean|payload|sidecar|ui thread|parser)\b", re.I)
VAGUE = re.compile(r"^\W*(error|failed|failure|unknown error|an error occurred|something went wrong|operation failed|oops)\W*$", re.I)
SPELL = re.compile(
    r"\b(?!Xx\b)([a-z]+) \1\b|\w ,|\w \.(?=\s|$)|\b(recieve|seperate|occured|succesful|successfull|definately|wich|teh|alot|untill|lenght|heigth|"
    r"transparancy|adress|availible|avaliable|begining|enviroment|existance|preferance|refered|sucess|writting|dont|cant|wont|doesnt|isnt)\b", re.I)
DOUBLE_OK = {"that", "had", "bye", "no", "yes", "blah", "la", "ha"}

# (resource key or file name, why it may keep the word)
ALLOWED = {
    "aboutjoy_based_on": "credit line",
    "HelpBook.java": "credit line",
    "AboutFragment.java": "credit line",
    "FadCamFolderMove.java": "names the real old folders",
    "LegacyFolderMove.java": "names the real old folders",
    "aboutjoy_deepfilternet": "licence line",
    "aboutjoy_ffmpeg": "licence line: it must name the software it speaks of",
    "aboutjoy_ffmpeg_read": "the button that opens those licences",
    "aboutjoy_ffmpeg_hint": "that button's hover label",
    "debug_log_older": "names the real old folder in Downloads, so that a person can find it",
    "watermark_options": "a reference and a stored value, not words",
    "watermark_values": "a reference and a stored value, not words",
    "nav_names_new_words": "search words: old names must still find the room",
    "settingshub_editor_names": "search words",
    "settingshub_screen_recording_names": "search words",
    "settingshub_classic_names": "search words",
    "easter_eggs_array": "tap tap tap is on purpose",
    "VisualizerActions.java": "read by an AI, not a person",
    "McpCore.java": "read by an AI, not a person",
}

# (kind of hit, resource key) -> the fault
KNOWN = {
    ("OLDNAME", "screen_page_waves_look"): "the sound waves page says VisLab, where the room's name is MusicScape",
    ("OLDNAME", "screen_page_waves_looks"): "the sound waves page's button and heading say VisLab looks, where the room's name is MusicScape",
}

UI_CALL = re.compile(
    r"(?:\.(?:setText|setTitle|setMessage|setHint|setContentDescription|setTooltipText|setSubtitle|setError|setLabel|setSummary|"
    r"setPositiveButton|setNegativeButton|setNeutralButton|setContentTitle|setContentText)|JoyToast\.\w+|Toast\.makeText|\btoast|"
    r"\bsay|\btip|\bhint|\blabel|\bbutton|\bpill|\bchip|\bwarn|\bnotice|\bshowMessage|\bshowError|\bheading|\bcaption|\bheader|\brow|\btile|\bText)"
    r"\s*\(", re.I)
LIT = re.compile(r'"((?:[^"\\\n]|\\.)*)"')


def text_of(e):
    s = "".join(e.itertext())
    return re.sub(r"\s+", " ", s.replace("\\n", " ").replace("\\'", "'").replace('\\"', '"').replace("\\u2026", "…")).strip().strip('"')


def used_names():
    """Resource names something still points at. Android only ships what is reachable, so dead FadCam text is not checked."""
    names, dynamic = set(), []
    pat = re.compile(r"(?:R\.(?:string|plurals|array)\.|@(?:string|plurals|array)/)(\w+)")
    for m in SRC:
        for d, _, fs in os.walk(os.path.join(ROOT, m)):
            for n in fs:
                if n.endswith((".java", ".kt", ".xml")) and os.sep + "values-" not in d:
                    s = open(os.path.join(d, n), encoding="utf-8", errors="ignore").read()
                    names.update(pat.findall(s))
                    dynamic += re.findall(r'getIdentifier\(\s*"(\w+)"\s*\+', s)
    return names, dynamic


def resources(used=None):
    for m in SRC:
        for f in sorted(glob.glob(os.path.join(ROOT, m, "res", "values", "*.xml"))):
            try:
                r = ET.parse(f).getroot()
            except ET.ParseError:
                continue
            for e in r:
                if e.tag not in ("string", "plurals", "string-array") or (used is not None and e.get("name") not in used):
                    continue
                for it in ([e] if e.tag == "string" else list(e)):
                    t = text_of(it)
                    if t:
                        yield os.path.relpath(f, ROOT).replace("\\", "/"), e.get("name"), t
        for f in sorted(glob.glob(os.path.join(ROOT, m, "res", "layout*", "*.xml"))):
            s = open(f, encoding="utf-8", errors="ignore").read()
            for a in re.finditer(r'android:(text|hint|contentDescription|tooltipText|title)="([^"@?][^"]*)"', s):
                if re.search(r"[A-Za-z]{2}", a.group(2)) and not re.fullmatch(r"[a-z0-9_]+", a.group(2)):
                    yield os.path.relpath(f, ROOT).replace("\\", "/"), a.group(1), a.group(2)


def code():
    for m in SRC:
        for d, _, fs in os.walk(os.path.join(ROOT, m)):
            for n in fs:
                if not n.endswith((".java", ".kt")):
                    continue
                p = os.path.join(d, n)
                for i, line in enumerate(open(p, encoding="utf-8", errors="ignore"), 1):
                    st = line.strip()
                    if st.startswith(("//", "*", "/*")) or "Log." in line or not UI_CALL.search(line):
                        continue
                    for lit in LIT.findall(re.sub(r"\$\{[^}\"]*(\}|(?=\"))", "Xx", line)[UI_CALL.search(line).end():]):
                        if re.search(r"[A-Za-z]{3}", lit) and not re.fullmatch(r"[a-z0-9_./:%-]+|[A-Z0-9_]+|#\w+", lit):
                            yield os.path.relpath(p, ROOT).replace("\\", "/"), str(i), lit


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dump")
    ap.add_argument("--soft", action="store_true")
    a = ap.parse_args()
    used, dynamic = used_names()
    if dynamic:
        used |= {n for _, n, _ in resources() if n and n.startswith(tuple(dynamic))}
    items = [("res",) + x for x in resources(used)] + [("code",) + x for x in code()]
    if a.dump:
        with open(a.dump, "w", encoding="utf-8") as o:
            last = None
            for _, f, k, t in items:
                if f != last:
                    o.write("\n## %s\n" % f)
                    last = f
                o.write("%s\t%s\n" % (k, t))
    hits, soft = [], []
    for kind, f, k, t in items:
        if k in ALLOWED or os.path.basename(f) in ALLOWED:
            continue
        plain = re.sub(r"%(\d+\$)?[-#+0,(]*\d*(\.\d+)?[a-zA-Z%]", "Xx", t)
        if OLD.search(t):
            hits.append(("OLDNAME", f, k, t))
        if HARD_JARGON.search(plain):
            hits.append(("JARGON", f, k, t))
        elif JARGON.search(plain):
            soft.append(("jargon?", f, k, t))
        if VAGUE.match(plain):
            hits.append(("VAGUE", f, k, t))
        for m in SPELL.finditer(plain):
            if (m.group(1) or "").lower() not in DOUBLE_OK:
                hits.append(("SPELL", f, k, t))
                break
    still = {h[0:1] + h[2:3] for h in hits} & set(KNOWN)
    for h in hits:
        if (h[0], h[2]) in KNOWN:
            print("KNOWN FAULT, still there: %s (%s, %s)" % (KNOWN[h[0], h[2]], h[1], h[2]))
    hits = [h for h in hits if (h[0], h[2]) not in KNOWN]
    hits += [("MENDED", "tools/check_visible_words.py", k[1], "not there any more: take it off KNOWN") for k in sorted(set(KNOWN) - still)]
    for h in hits + (soft if a.soft else []):
        print("%s  %s  [%s]  %s" % h)
    print("visible words: %d checked, %d hard hits, %d known faults, %d to judge" % (len(items), len(hits), len(still), len(soft)))
    return 1 if hits else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
