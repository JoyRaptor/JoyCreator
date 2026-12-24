# Studio edge hunt: a trim, a picked set and the push tab, each cut short with the finger still down (Back, Home, a turn of
# the phone, the app killed). What is saved must be the film as it was, or the finished edit with
# everything after it moved along and one Undo that takes it back: never something in between.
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
# grab <kind>: finger down on it and along, not lifted
grab() {
    local a b c d
    fresh
    case $1 in
        titles) tap_text btn_select_mode >/dev/null; settle 2; tap $((R_B + 170)) $((FILM_Y - 120)); settle 1; tap 540 $((FILM_Y - 120)); settle 1
                echo "$(picked)"; GX=540; GY=$((FILM_Y - 120)); D=130 ;;
        trim) GX=$((R_B + 8)); GY=$FILM_Y; D=-150 ;;
        picked) tap_text btn_select_mode >/dev/null; settle 2; tap "$X_C" "$FILM_Y"; settle 1; tap "$X_B" "$FILM_Y"; settle 1
                GX=$X_B; GY=$FILM_Y; D=200 ;;
        push) read -r a b c d <<< "$(bounds "Drag to slide everything")"
              if [ -n "${c:-}" ]; then GX=$(((a + c) / 2)); GY=$(((b + d) / 2)); else GX=640; GY=$((TT + 57)); fi; D=150 ;;
    esac
    adb shell "input motionevent DOWN $GX $GY; input motionevent MOVE $((GX + D / 4)) $GY; input motionevent MOVE $((GX + D / 2)) $GY; input motionevent MOVE $((GX + D)) $GY"
    settle 1
}
up() { adb shell input motionevent UP $((GX + D)) $GY; settle 2; }
judge() {   # <what>: the saved film against START and DONE, now, and after opening again and one Undo
    local s; s=$(lens); echo "$1: $s"
    if [ "$s" = "$START" ]; then pass "$1: nothing changed"
    elif [ "$s" = "$DONE" ]; then
        open_studio $P; tap_text btn_undo >/dev/null; settle 3; s=$(lens)
        if [ "$s" = "$START" ]; then pass "$1: finished, and one Undo takes it back"
        else shot "undo_${1// /_}"; fail "$1: finished, but Undo gives [$s]"; fi
    else shot "wrong_${1// /_}"; fail "$1: half done [$s]"; fi
}
for kind in trim picked titles push; do
    grab $kind; shot "${kind}_held"; echo "$kind held, saved so far: $(lens)"; up; DONE=$(lens); shot "${kind}_done"
    echo "$kind finished: $DONE"; [ "$DONE" != "$START" ] || { fail "$kind: the drag did nothing"; continue; }
    judge "$kind lifted"
    grab $kind; key 4; settle 2; shot "${kind}_back"; up; judge "$kind and Back"
    grab $kind; key 3; settle 3; up; judge "$kind and Home"
    grab $kind; key 3; settle 2; adb shell am force-stop "$PKG"; up; judge "$kind then Home and killed"
    grab $kind; adb shell settings put system user_rotation 1; settle 4; up; shot "${kind}_turned"
    adb shell settings put system user_rotation 0; settle 3; judge "$kind and a turn"
done

no_crash
echo "script done"
