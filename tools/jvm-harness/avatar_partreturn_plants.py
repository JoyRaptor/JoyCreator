"""AVA-k, a part sent to JoyBrush and back: prove PartReturnSwapTest catches what it claims to.

Each plant copies the class into a scratch folder (run-avatar-partreturn.sh compiles it instead), breaks it the way a real regression
would, and expects at least one FAIL. A plant whose text is not found (the code moved on) is reported.

Usage:  python -B tools/jvm-harness/avatar_partreturn_plants.py      (or run-avatar-partreturn.sh --proof)
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
S = "app/src/main/java/cc/joycreator/avatar/intake/PartReturnSwap.java"
P = "app/src/main/java/cc/joycreator/avatar/intake/PngPeek.java"

PLANTS = [
    ("a blank picture is accepted", [(S, "if (in.visible < Math.max(1L, (long) in.w * in.h / 2000)) return Problem.BLANK;", "")]),
    ("a picture with no transparency is accepted", [(S, "if (!in.hasAlpha) return Problem.NO_ALPHA;", "")]),
    ("rubbish is accepted", [(S, "case NOT_PNG: case CORRUPT: case UNSUPPORTED: return Problem.UNREADABLE;", "")]),
    ("too big is accepted", [(S, "case TOO_BIG: return Problem.TOO_BIG;", "")]),
    ("another shape is accepted", [(S, "if (Math.abs(now - was) / was > SHAPE_SLACK) return Problem.SHAPE;", "")]),
    ("the wrong part is swapped", [(S, 'artOf(find(doc.optJSONObject("root"), token.part));', 'artOf(find(doc.optJSONObject("root"), "arm"));')]),
    ("a changed part is swapped anyway", [(S, "if (!img.equals(token.img)) return Problem.PART_CHANGED;", "")]),
    ("the old picture is overwritten in place", [(S, 'art.put("img", fresh);', ""), (S, "pics.put(fresh, ", "pics.put(img, ")]),
    ("the part does not point at the new picture", [(S, 'art.put("img", fresh);', "")]),
    ("the size it takes up is forgotten", [(S, "fine.put(fresh, new JSONArray().put(old[0]).put(old[1]));", "")]),
    ("a refused picture is still swapped", [(S, "if (p != Problem.NONE) return p;", "")]),
    ("two undo steps", [(S, "        return said[0];\n    }\n}", '        edit.apply(stepName, d -> d.json.put("touched", 1));\n        return said[0];\n    }\n}')]),
    ("a set's picture is not found", [(S, "JSONObject a = artOf(k);", "JSONObject a = null;")]),
    ("the token drops the part id", [(S, 'new JSONObject().put("c", character).put("p", part).put("i", img)', 'new JSONObject().put("c", character).put("p", "").put("i", img)')]),
    ("a token with a missing piece is accepted", [(S, "return c.isEmpty() || p.isEmpty() || i.isEmpty() ? null : new Token(c, p, i);", "return new Token(c, p, i);")]),
    ("a palette's clear entry counts as seen", [(P, "return trns != null && i < trns.length ? trns[i] & 255 : 255;", "return 255;")]),
    ("the Paeth filter is read wrong", [(P, "add = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;", "add = a;")]),
    ("a cut-off PNG is read as whole", [(P, "if (n < 0) { info.status = Status.CORRUPT; return info; }", "if (n < 0) break;")]),
]


def main():
    caught, broken = 0, []
    bash = shutil.which("bash") or "bash"
    for name, edits in PLANTS:
        tmp = tempfile.mkdtemp(prefix="partreturn_plant_")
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
            env = dict(os.environ, PARTRETURN_PLANT_DIR=os.path.join(tmp, "plant").replace("\\", "/"), PARTRETURN_OUT=os.path.join(tmp, "out").replace("\\", "/"))
            r = subprocess.run([bash, "tools/jvm-harness/run-avatar-partreturn.sh"], cwd=ROOT, env=env, capture_output=True, text=True, encoding="utf-8", errors="replace")
            fails = [l[6:] for l in r.stdout.splitlines() if l.startswith("FAIL: ")]
            if r.returncode == 1 and fails:
                caught += 1
                print("CAUGHT  %-46s by: %s" % (name, fails[0][:90]))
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
