# Studio edge hunt: Undo by a second finger while a trim is held: the film is cut first, so Undo takes away the very piece being trimmed.
# Two fingers need the real touch screen (sendevent); the emulator has one per possible display, so each is tried.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
P=TEST-cut
TLJ="$(pick_timeline 0)"
lens() {   # the film's lengths, then every other thing's start (to the nearest 50 ms)
    settle 2; project_json $P > /tmp/state.json
    python3 - <<'PY'
import json
t = json.load(open("/tmp/state.json"))["timeline"]
r = lambda v: round(v / 50) * 50
film = ["%s:%d" % (c["id"][-1] if c["id"].startswith("TEST") else "gap", r(c["outPointMs"] - c["inPointMs"])) for c in t["clips"]]
rest = [(o["id"][5:], o["startMs"]) for o in t["textOverlays"]] + [(a["id"][5:], a["offsetMs"]) for a in t["audioClips"]]
print(" ".join(film), " ".join("%s=%d" % (i, r(s)) for i, s in sorted(rest)))
PY
}
START="A:3000 B:3000 C:3000 D:3000 s=6200 t2=3500 t3=6500"
fresh() { adb shell am force-stop "$PKG"; adb shell "run-as $PKG rm -rf files/faditor/projects/$P"; seed_project $P "TEST cut" "$TLJ"; park $P; }
adb shell getevent -pl 2>/dev/null | tr -d '\r' > /tmp/touch_list
cat > /tmp/fingers.py <<'PY'
import re, struct, sys
f, dev = sys.argv[1:3]; gx, gy, d, ux, uy, sw, sh = map(int, sys.argv[3:])
block = next(b for b in open(f).read().split("add device")[1:] if b.split("\n")[0].split()[-1] == dev)
top = lambda n: int((re.search(n + r"\b.*?max (\d+)", block) or [0, 0])[1])
ev = lambda t, c, v: struct.pack("<qqHHi", 0, 0, t, c, v)
def at(slot, x, y, new):
    s = ev(3, 47, slot) + (ev(3, 57, 70 + slot) if new else b"")
    s += ev(3, 53, x * top("ABS_MT_POSITION_X") // sw) + ev(3, 54, y * top("ABS_MT_POSITION_Y") // sh)
    if new and top("ABS_MT_TOUCH_MAJOR"): s += ev(3, 48, max(1, top("ABS_MT_TOUCH_MAJOR") // 8))
    if new and top("ABS_MT_PRESSURE"): s += ev(3, 58, top("ABS_MT_PRESSURE") // 2 + 1)
    return s
end = ev(0, 0, 0); lift = lambda slot: ev(3, 47, slot) + ev(3, 57, -1)
steps = [at(0, gx, gy, True) + ev(1, 330, 1) + end] + [at(0, gx + d * i // 6, gy, False) + end for i in range(1, 7)]
steps += [at(1, ux, uy, True) + end, lift(1) + end, at(0, gx + d + 1, gy, False) + end, lift(0) + ev(1, 330, 0) + end]
for i, s in enumerate(steps): open("/tmp/f_%02d.bin" % i, "wb").write(s)
PY
fingers() {   # <device>
    local i
    python3 /tmp/fingers.py /tmp/touch_list "$1" "$GX" "$GY" "$D" "$UX" "$UY" $(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: //; s/x/ /')
    for i in /tmp/f_*.bin; do adb push "$i" /data/local/tmp/ >/dev/null; done
    adb shell "cd /data/local/tmp; for i in f_*.bin; do cat \$i > $1; sleep 0.25; done"
}
for d in $(awk '/^add device/ {d=$4} /ABS_MT_POSITION_X/ {print d}' /tmp/touch_list | sort -u -V); do
    fresh; tool_tap tool_split; settle 3; cut=$(lens)
    timeline_box; find_film; tap $((R_B - 40)) "$FILM_Y"; settle 2; find_film; shot two_fingers_cut
    [ "$cut" != "$START" ] || { fail "Split did nothing"; break; }
    read -r a b c e <<< "$(bounds btn_undo)"
    [ -n "${e:-}" ] || { fail "no Undo button found"; break; }
    # the second half was tapped, so its right handle is at B's end
    UX=$(((a + c) / 2)); UY=$(((b + e) / 2)); GX=$((R_B + 8)); GY=$FILM_Y; D=-90; echo "Undo at $UX,$UY; handle at $GX"
    adb logcat -c; fingers "$d"; settle 3; shot two_fingers_after; s=$(lens); echo "$d: cut [$cut] then [$s]"
    did=$(adb logcat -d | grep -oE "Undone \([a-z]+\): .*" | head -1); echo "undone: ${did:-nothing}"
    [ -z "$did" ] && [ "$s" = "$cut" ] && continue      # that screen's fingers never reached the app
    # the held trim is finished as a step of its own, and it is that step Undo takes back
    if [ "$s" = "$cut" ]; then case "$did" in *Trim*) pass "Undo during a trim takes back the trim, nothing else";; *) fail "Undo took back [$did]";; esac
    else fail "Undo during a trim: [$s]"; shot wrong; tap_text btn_undo >/dev/null; settle 3; echo "after one more Undo: $(lens)"; fi
    reached=1; break
done
[ -n "${reached:-}" ] || fail "no touch screen reached the app"
no_crash
echo "script done"
