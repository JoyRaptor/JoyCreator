"""AVA-i, the first-run door and Joybot's walk-through: prove FirstRunWalkTest catches what it claims to.

Each plant copies the class into a scratch folder (run-avatar-firstrun.sh compiles it instead), breaks it the way a real regression
would, and expects at least one FAIL. A plant whose text is not found (the code moved on) is reported.

Usage:  python -B tools/jvm-harness/avatar_firstrun_plants.py      (or run-avatar-firstrun.sh --proof)
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
F = "app/src/main/java/cc/joycreator/avatar/file/"
R, W, S, O = F + "FirstRunRule.java", F + "GuidedWalk.java", F + "StarterSet.java", F + "StarterOps.java"

PLANTS = [
    ("the door shows on every visit", [(R, "&& !shownBefore ", "")]),
    ("the door shows over a character of your own", [(R, " && ownCount == 0", "")]),
    ("the door shows for the older tests' launcher start", [(R, "&& !launcherDoor ", "")]),
    ("a question can be answered out of order", [(W, "if (!open() || s != at) return false;", "if (!open()) return false;")]),
    ("Stop here does not stop", [(W, "        stopped = true;\n", "")]),
    ("the face comes before the body", [(W, "case BODY: return Step.FACE;\n            case FACE: return hair ? Step.HAIR : Step.COLOURS;",
                                         "case BODY: return Step.COLOURS;\n            case FACE: return Step.DONE;")]),
    ("the owner's dropped-in character is not the default", [(S, "        all.addAll(own);\n        add(GuidedWalk.Step.BODY, list == null ? null : list.optJSONArray(\"characters\"));\n", "        add(GuidedWalk.Step.BODY, list == null ? null : list.optJSONArray(\"characters\"));\n        all.addAll(own);\n")]),
    ("10 sorts before 2 (as text)", [(S, "int c = Integer.compare(number(b), number(a));", "int c = 0;")]),
    ("hair turns with the clothes", [(O, "if (!k && hair == n.has(HAIR) && ", "if (!k && (hair ? n.has(HAIR) : true) && ")]),
    ("the hair tie is dyed too", [(O, "            if (off > 30 + 400.0 / a) continue;", "            if (false) continue;")]),
    ("the new face loses its fine sizes (drawn twice as big)", [(O, "        for (String img : imgs) fineAs(doc, src.optJSONObject(FINE), img, img);\n", "")]),
    ("a dyed drawing is twice as big", [(O, "                n.put(\"img\", id);\n                fineAs(doc, doc.optJSONObject(FINE), base, id);\n                changed++;\n            }\n        }\n        doc.put(PICTURES, pictures);\n        starter(doc).put(\"hair\"", "                n.put(\"img\", id);\n                changed++;\n            }\n        }\n        doc.put(PICTURES, pictures);\n        starter(doc).put(\"hair\"")]),
    ("a saved character carries the one it replaced", [(O, "            if (!used.contains(JSONObject.quote(id))) ids.put(id);", "")]),
    ("a body forgets the old pictures (Undo shows a broken Topps)",
     [(O, "JSONObject pictures = picturesCopy(doc);\n        JSONObject from", "JSONObject pictures = new JSONObject();\n        JSONObject from")]),
    ("a body grows the old pictures object (the stage keeps old textures)",
     [(O, "JSONObject pictures = picturesCopy(doc);\n        JSONObject from", "JSONObject pictures = doc.optJSONObject(PICTURES);\n        JSONObject from")]),
    ("a body drops the character's own uid", [(O, '        if (uid != null) doc.put("uid", uid);\n', "")]),
    ("the new face is not moved to the neck", [(O, "        shift(made, dx, dy);\n", "")]),
    ("the new face loses the head's id", [(O, '        made.put("id", head.optString("id"));\n', "")]),
    ("the new face's pictures are not brought in",
     [(O, "if (!pictures.has(img) && srcPics != null && srcPics.has(img)) pictures.put(img, srcPics.get(img));", "")]),
    ("colours stack (a turn of a turn)",
     [(O, "String base = baseOf(img, pictures), id = idFor(base, hue);\n            if (!pictures.has(id) && pictures.has(base)",
       "String base = img, id = idFor(base, hue);\n            if (!pictures.has(id) && pictures.has(base)")]),
    ("Keeps its own colours is ignored", [(O, 'boolean k = keeps || n.optBoolean("noTone", false);', "boolean k = false;")]),
    ("the hue turns the wrong way", [(O, "h = ((h + turn) % 360 + 360) % 360;", "h = ((h - turn) % 360 + 360) % 360;")]),
    ("greys are tinted", [(O, "            if (max - min < 3) continue;", "            if (false) continue;")]),
    ("save drops no unused turned picture (AVA-i3)", [(O, "            pictures.remove(id);\n", "            if (false) pictures.remove(id);\n")]),
    ("save drops a turned picture the file still uses (AVA-i3)", [(O, "            if (used.contains(JSONObject.quote(id))) continue;\n", "")]),
    ("save drops pictures that are not turned copies (AVA-i3)", [(O, "            if (!baseOf(id, pictures).equals(id)) turned.add(id);", "            turned.add(id);")]),
    ("a character that does not breathe or idle still counts as moving",
     [(O, 'return s != null && (s.optBoolean("idle") || s.optBoolean("breathe") || s.optBoolean("blinkAuto"));', "return true;")]),
]


def main():
    caught, broken = 0, []
    bash = shutil.which("bash") or "bash"
    for name, edits in PLANTS:
        tmp = tempfile.mkdtemp(prefix="firstrun_plant_")
        try:
            ok = True
            for path, old, new in edits:
                dst = os.path.join(tmp, "plant", os.path.basename(path))
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                text = open(dst if os.path.exists(dst) else os.path.join(ROOT, path), encoding="utf-8").read().replace("\r\n", "\n")
                if text.count(old) != 1:
                    ok = False
                    break
                open(dst, "w", encoding="utf-8", newline="").write(text.replace(old, new))
            if not ok:
                broken.append(name)
                print("BROKEN PLANT (text not found once): " + name)
                continue
            env = dict(os.environ, FIRSTRUN_PLANT_DIR=os.path.join(tmp, "plant").replace("\\", "/"),
                       FIRSTRUN_OUT=os.path.join(tmp, "out").replace("\\", "/"))
            r = subprocess.run([bash, "tools/jvm-harness/run-avatar-firstrun.sh"], cwd=ROOT, env=env, capture_output=True, text=True,
                               encoding="utf-8", errors="replace")
            fails = [l[5:] for l in r.stdout.splitlines() if l.startswith("FAIL ")]
            if r.returncode == 1 and fails:
                caught += 1
                print("CAUGHT  %-62s by: %s" % (name, fails[0][:80]))
            elif r.returncode == 2:
                broken.append(name)
                print("BROKEN PLANT (does not compile): " + name + "\n" + r.stdout[-600:] + r.stderr[-600:])
            else:
                print("MISSED  " + name)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    total = len(PLANTS)
    print("%d of %d planted faults caught%s" % (caught, total, "" if not broken else "; %d plants broken" % len(broken)))
    sys.exit(0 if caught == total else 1)


if __name__ == "__main__":
    main()
