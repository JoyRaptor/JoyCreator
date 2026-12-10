"""A further body angle by picture: prove BodyViewsTest catches what it claims to.

Each plant copies BodyViews.java into a scratch folder (run-avatar-bodyviews.sh compiles it instead), breaks it the way a real regression
would, and expects at least one FAIL. A plant whose text is not found (the code moved on) is reported.

Usage:  python -B tools/jvm-harness/avatar_bodyviews_plants.py      (or run-avatar-bodyviews.sh --proof)
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
V = "app/src/main/java/cc/joycreator/avatar/file/BodyViews.java"

PLANTS = [
    ("left sits on the right", [(V, 'case "left": return new double[]{-0.6, 0};', 'case "left": return new double[]{0.6, 0};')]),
    ("three-quarter lands on the side", [(V, 'case "left34": return new double[]{-0.3, 0};', 'case "left34": return new double[]{-0.6, 0};')]),
    ("two views share a name", [(V, 'case "right": return "Right side";', 'case "right": return "Left side";')]),
    ("a taken view is overwritten", [(V, "if (drawingAt(set, view, false) != null) return null;", "")]),
    ("a mirror blocks a real drawing", [(V, 'if ("mirror".equals(k.optString("type")) && !orMirror) continue;', "")]),
    ("the mirror stays after the real one is added", [(V, 'set.put("kids", ks = keep);', "")]),
    ("a plain drawing is turned into angles", [(V, "!BodyAngles.hasAngles(set) || ", "")]),
    ("an empty picture is accepted", [(V, " || w <= 0 || h <= 0", "")]),
    ("the new picture is not stored", [(V, "pics.put(img, dataUrl);", "")]),
    ("the new picture is not scaled to the first", [(V, "nw = Math.round(w * (rh / h));", "nw = w;")]),
    ("the new picture keeps its own height", [(V, "nh = rh;", "nh = h;")]),
    ("not centred on the first drawing", [(V, 'x = ref.optDouble("x", 0) + rw / 2 - nw / 2;', 'x = ref.optDouble("x", 0);')]),
    ("the size it takes up is not recorded", [(V, "fine.put(img, new JSONArray().put(Math.round(nw)).put(Math.round(nh)));", "")]),
    ("the new id may already be in use", [(V, "while (used.contains(id));", "while (false);")]),
    ("the name given is thrown away", [(V, 'name == null || name.isEmpty() ? defaultName(view) : name', "defaultName(view)")]),
    ("the size is read from the wrong picture", [(V, 'fine.optJSONArray(ref.optString("img"))', 'fine.optJSONArray("i2")')]),
    ("the resting picture is the wrong one", [(V, 'if (rest.equals(k.optString("id"))) return k;', "")]),
]


def main():
    caught, broken = 0, []
    bash = shutil.which("bash") or "bash"
    for name, edits in PLANTS:
        tmp = tempfile.mkdtemp(prefix="bodyviews_plant_")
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
            env = dict(os.environ, BODYVIEWS_PLANT_DIR=os.path.join(tmp, "plant").replace("\\", "/"), BODYVIEWS_OUT=os.path.join(tmp, "out").replace("\\", "/"))
            r = subprocess.run([bash, "tools/jvm-harness/run-avatar-bodyviews.sh"], cwd=ROOT, env=env, capture_output=True, text=True, encoding="utf-8", errors="replace")
            fails = [l[6:] for l in r.stdout.splitlines() if l.startswith("FAIL: ")]
            if r.returncode == 1 and fails:
                caught += 1
                print("CAUGHT  %-52s by: %s" % (name, fails[0][:90]))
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
