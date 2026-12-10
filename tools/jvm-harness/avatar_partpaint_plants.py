"""AVA-k: prove PartPaintTest catches what it claims to.

Each plant copies one source into a scratch folder searched first, breaks it the way a real regression would, runs
run-avatar-partpaint.sh against it and expects at least one FAIL. A plant whose text is not found (the code moved on) is
reported, never silently skipped.

Usage:  python -B tools/jvm-harness/avatar_partpaint_plants.py      (or run-avatar-partpaint.sh --proof)
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
P = "app/src/main/java/cc/joycreator/avatar/intake/PartPaint.java"
Q = "app/src/main/java/cc/joycreator/avatar/intake/PartPaintQueue.java"

PLANTS = [
    ("the painting overwrites the old picture in place (Undo shows the painting still)",
     [(P, 'do img = "i" + Integer.toString(rnd.nextInt(Integer.MAX_VALUE), 36); while (pictures.has(img));', 'img = art.optString("img", "");')]),
    ("the old picture is dropped from the file", [(P, "        art.put(\"img\", img);\n", "        art.put(\"img\", img);\n        pictures.remove(old);\n")]),
    ("the pictures object is grown, not new (the puppet does not refresh)", [(P, "        doc.put(\"pictures\", pictures);\n", "        doc.put(\"pictures\", pictures);\n        if (had != null) { had.put(img, dataUrl); doc.put(\"pictures\", had); }\n")]),
    ("a part that is gone drops the painting", [(P, "            NewAvatar.addPictures(doc, one);\n", "")]),
    ("a part with drawings paints its first drawing, not the one tried", [(P, "if (tryingId != null && tryingId.equals(k.optString(\"id\"))) shown = k;", "")]),
    ("a folder of many pictures paints a guess", [(P, "return found.size() == 1 ? found.get(0) : null;", "return found.isEmpty() ? null : found.get(0);")]),
    ("a bigger painting is not centred", [(P, "art.put(\"x\", Math.round(cx - w / 2)).put(\"y\", Math.round(cy - h / 2));", "")]),
    ("the fine size is lost", [(P, "if (oldFine != null) fine.put(img, new JSONArray(oldFine.toString()));", "")]),
    ("any cache folder is read as a stage", [(Q, "!parent.equals(cacheDir.getCanonicalFile()) || !stage.getName().startsWith(STAGE_PREFIX)) return null;\n            File[] files", "!parent.equals(cacheDir.getCanonicalFile())) return null;\n            File[] files")]),
    ("a painting is handed out twice", [(Q, "            if (BUSY.contains(id)) continue;\n", "")]),
    ("newest first", [(Q, "Long.compare(a.at, b.at)", "Long.compare(b.at, a.at)")]),
    ("another character's painting is taken", [(Q, "if (!character.equals(j.optString(\"character\"))) continue;", "")]),
]


def main():
    caught, broken = 0, []
    bash = shutil.which("bash") or "bash"
    for name, edits in PLANTS:
        tmp = tempfile.mkdtemp(prefix="avatar_partpaint_plant_")
        try:
            ok = True
            for path, old, new in edits:
                src = os.path.join(ROOT, path)
                dst = os.path.join(tmp, "plant", path.split("app/src/main/java/")[1])
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                text = open(dst if os.path.exists(dst) else src, encoding="utf-8").read().replace("\r\n", "\n")
                if text.count(old) != 1:
                    ok = False
                    break
                open(dst, "w", encoding="utf-8", newline="").write(text.replace(old, new))
            if not ok:
                broken.append(name)
                print("BROKEN PLANT (text not found once): " + name)
                continue
            env = dict(os.environ, PARTPAINT_PLANT_DIR=os.path.join(tmp, "plant").replace("\\", "/"),
                       PARTPAINT_OUT=os.path.join(tmp, "out").replace("\\", "/"))
            r = subprocess.run([bash, "tools/jvm-harness/run-avatar-partpaint.sh"], cwd=ROOT, env=env,
                               capture_output=True, text=True, encoding="utf-8", errors="replace")
            fails = [l[6:] for l in r.stdout.splitlines() if l.startswith("FAIL  ")]
            if r.returncode == 1 and fails:
                caught += 1
                print("CAUGHT  %-72s by: %s" % (name, fails[0][:90]))
            elif r.returncode == 2:
                broken.append(name)
                print("BROKEN PLANT (does not compile): " + name + "\n" + r.stdout[-800:] + r.stderr[-800:])
            else:
                print("MISSED  " + name)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    total = len(PLANTS)
    print("%d of %d planted faults caught%s" % (caught, total, "" if not broken else "; %d plants broken" % len(broken)))
    sys.exit(0 if caught == total else 1)


if __name__ == "__main__":
    main()
