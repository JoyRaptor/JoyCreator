"""FACE-2: prove the face mask checks catch what they claim to.

Each plant copies MaskModel / MaskPoses (or the pilot's al-mask.js / al-mask-poses.js) into a scratch folder, breaks it the way
a real regression would, runs run-avatar-mask.sh against it, and expects at least one FAIL. A plant whose text is not found
(the code moved on) is reported, never silently skipped.

Usage:  python -B tools/jvm-harness/mask_plants.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MM = "app/src/main/java/cc/joycreator/avatar/face/MaskModel.java"
MP = "app/src/main/java/cc/joycreator/avatar/face/MaskPoses.java"
JS = "tools/avatarlab/al-mask.js"
JSP = "tools/avatarlab/al-mask-poses.js"

PLANTS = [
    ("a placed point is moved by the guess", [(MM, 'if (isMine(set, id, i) && cur != null) { x = cur.optDouble(0); y = cur.optDouble(1); how = "mine"; }',
                                               'if (false) { how = "mine"; }')]),
    ("Snap to parts ignores the named slices", [(MM, 'if ((b = partOf(P, "lefteye", "leftpupil")) != null && vis.test("eyeL")) t.put("eyeL", mid(b));', '')]),
    ("the turn search never looks up or down", [(MM, "for (int p = -45; p <= 45; p += 5) {", "for (int p = 0; p <= 0; p += 5) {")]),
    ("depth is never learned from two turned drawings", [(MM, "if (rs.size() >= 2 && spread >= 15) {", "if (false) {")]),
    ("the leftover bend is dropped", [(MM, "x += wx / ws * 0.85; y += wy / ws * 0.85;", "")]),
    ("Hidden is forgotten", [(MM, 't.state = st != null ? st : (auto ? "behind" : "here");', 't.state = auto ? "behind" : "here";')]),
    ("face.fit sizes not rounded as the pilot", [(MM, "Math.round(A.map[0] * 100) / 100.0", "A.map[0]")]),
    ("removing a point leaves the places numbered wrong", [(MM, "if (j != i) n.put(j > i ? j - 1 : j);", "if (j != i) n.put(j);")]),
    ("a pose is carried without turning it", [(MP, "double[] v = MaskModel.fwd(rb, MaskModel.back(ra, new double[]{d.optDouble(0) / fa.optDouble(2), d.optDouble(1) / fa.optDouble(3), 0}));",
                                               "double[] v = {d.optDouble(0) / fa.optDouble(2), d.optDouble(1) / fa.optDouble(3), 0};")]),
    ("a swap is not carried to the other drawings", [(MP, "if (sB != null && kB != null) MaskModel.put(sw, sB.optString(\"id\"), kB.optString(\"id\"));", "")]),
    ("the pilot keeps no fine turn search (pilot and phone disagree)",
     [(JS, "for (y = b0.yaw - 3; y <= b0.yaw + 3; y++) for (p = b0.pitch - 5; p <= b0.pitch + 5; p++)", "for (y = b0.yaw; y <= b0.yaw; y++) for (p = b0.pitch; p <= b0.pitch; p++)")]),
    ("the pilot's poses carry from the farthest drawing (pilot and phone disagree)",
     [(JSP, "return tdist(fit[x], t) - tdist(fit[y], t);", "return tdist(fit[y], t) - tdist(fit[x], t);")]),
]


def main():
    caught, broken = 0, []
    bash = shutil.which("bash") or "bash"
    for name, edits in PLANTS:
        tmp = tempfile.mkdtemp(prefix="mask_plant_")
        try:
            ok, env_extra = True, {}
            for path, old, new in edits:
                src = os.path.join(ROOT, path)
                dst = os.path.join(tmp, os.path.basename(path))
                if path == JS:
                    env_extra["MASK_PILOT_JS"] = dst
                elif path == JSP:
                    env_extra["MASK_POSES_PILOT_JS"] = dst
                text = open(dst if os.path.exists(dst) else src, encoding="utf-8").read()
                if text.count(old) != 1:
                    ok = False
                    break
                open(dst, "w", encoding="utf-8", newline="").write(text.replace(old, new))
            if not ok:
                broken.append(name)
                print("BROKEN PLANT (text not found once): " + name)
                continue
            env = dict(os.environ, MASK_PLANT_DIR=tmp.replace("\\", "/"), MASK_OUT=os.path.join(tmp, "out").replace("\\", "/"), **env_extra)
            r = subprocess.run([bash, "tools/jvm-harness/run-avatar-mask.sh"], cwd=ROOT, env=env,
                               capture_output=True, text=True, encoding="utf-8", errors="replace")
            fails = [l[6:] for l in r.stdout.splitlines() if l.startswith("FAIL  ")]
            if r.returncode == 1 and fails:
                caught += 1
                print("CAUGHT  %-62s by: %s" % (name, fails[0][:110]))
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
