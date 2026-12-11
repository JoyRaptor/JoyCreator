# HYG5-b, STATE row "Headless apply over adb": ApplyEditsActivity (a dev tool, exported in debug/default builds and
# switched off in the Play build) applies an EditScript to a saved project with no screen. A TEST project is seeded
# straight into the app's files (one clip, one title); a two-step script (add a title, set the clip's speed) is sent
# with am start; project.json is read back. A script with an unknown step and a project id that does not exist must
# change nothing. The TEST project is removed at the end.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
PASS=0; FAIL=0
ok() { echo "PASS $1"; PASS=$((PASS + 1)); }
bad() { echo "FAIL $1"; FAIL=$((FAIL + 1)); }
PID=TEST-stuhyg5b-apply
APPLY="$PKG/com.fadcam.ui.faditor.ai.ApplyEditsActivity"
pj() { adb shell "run-as $PKG cat files/faditor/projects/$PID/project.json" 2>/dev/null | tr -d '\r'; }
# apply <project id> <script json without single quotes>
apply() { adb logcat -c; adb shell "am start -W -n $APPLY --es project_id $1 --es edit_script '$2'" >/dev/null; settle 3; }

adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
adb shell am force-stop "$PKG"
make_clip 4 320x180
seed_project "$PID" "TEST hyg5b apply" 4000 1 none "TEST_stuhyg5b_apply"
pj | python3 -c 'import json,sys; p=json.load(sys.stdin); print("seeded: titles", len(p["timeline"]["textOverlays"]), "speed", p["timeline"]["clips"][0]["speedMultiplier"])'

GOOD='{"version":1,"description":"TEST headless","operations":[{"type":"ADD_TEXT_OVERLAY","text":"TEST headless title","centerX":0.5,"centerY":0.3,"sizeFraction":0.08,"startMs":0,"endMs":4000},{"type":"SET_CLIP_SPEED","clipId":"'"$PID"'-clip","speed":2.0}]}'
apply "$PID" "$GOOD"
adb logcat -d -s ApplyEdits | tail -2
adb logcat -d -s ApplyEdits | grep -q "EditScript applied: 2 ops to project $PID" && ok "the activity applied 2 ops" || bad "no 'applied: 2 ops' in the log"
J="$(pj)"
echo "$J" | python3 -c 'import json,sys; p=json.load(sys.stdin); t=[o["text"] for o in p["timeline"]["textOverlays"]]; sys.exit(0 if "TEST headless title" in t and len(t)==2 else 1)' \
    && ok "project.json holds the new title beside the old one" || bad "titles after apply: $(echo "$J" | head -c 400)"
echo "$J" | python3 -c 'import json,sys; p=json.load(sys.stdin); sys.exit(0 if abs(p["timeline"]["clips"][0]["speedMultiplier"]-2.0)<1e-6 else 1)' \
    && ok "the clip's speed is 2x in project.json" || bad "speed after apply"

BEFORE="$(pj | md5sum)"
apply "$PID" '{"version":1,"operations":[{"type":"ADD_TEXT_OVERLAY","text":"never"},{"type":"NO_SUCH_STEP"}]}'
adb logcat -d -s ApplyEdits | grep -q "ApplyEdits failed: EditScript parse error" && ok "an unknown step is refused with a reason" || bad "unknown step: $(adb logcat -d -s ApplyEdits | tail -1)"
[ "$(pj | md5sum)" = "$BEFORE" ] && ok "a refused script changes nothing (not even its good first step)" || bad "project.json changed after a refused script"
apply "TEST-stuhyg5b-nosuch" "$GOOD"
adb logcat -d -s ApplyEdits | grep -q "Project not found: TEST-stuhyg5b-nosuch" && ok "a missing project is refused by name" || bad "missing project: $(adb logcat -d -s ApplyEdits | tail -1)"
[ -z "$(adb shell "run-as $PKG ls files/faditor/projects" 2>/dev/null | tr -d '\r' | grep nosuch)" ] && ok "no project is made for the missing id" || bad "a folder was made for the missing id"
adb logcat -d -b crash | grep -q "$PKG" && bad "a crash was logged" || ok "no crash"

remove_project "$PID"
[ -z "$(adb shell "run-as $PKG ls files/faditor/projects" 2>/dev/null | tr -d '\r' | grep stuhyg5b)" ] && ok "the TEST project is gone" || bad "TEST project left"
echo "apply_edits_adb: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
