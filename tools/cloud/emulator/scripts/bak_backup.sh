# BAK-1 (12-18): back up the Joy Creator folder as one zip and restore it without replacing anything; pack a Studio project
# as one .joy and open it again as another app's "Open with" would. The real screens through the debug doors backup-to,
# restore-from, pack-send and open-with (no save picker, no share target). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
D=/sdcard/Android/data/$PKG/files
door() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" "$@" >/dev/null; }
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-24}; }
ok=0; bad=0
pass() { ok=$((ok + 1)); echo "PASS $*"; }
fail() { bad=$((bad + 1)); echo "FAIL $*"; }

adb shell mkdir -p $F
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

echo "######## 1: back up"
adb shell "printf 'gone before restore' > $F/TEST_bak_gone.md; printf 'kept as it was' > $F/TEST_bak_same.md; printf 'backup copy' > $F/TEST_bak_newer.md; printf 'backup copy of older' > $F/TEST_bak_older.md; mkdir -p $F/Assets; printf 'a clip' > $F/Assets/TEST_clip.mp4"
adb shell am force-stop "$PKG"; settle 2
door -e room backup-to --es name TEST_bak.zip
wait_for "Backed up" 120 && pass "1 the backup finished" || fail "1 no Backed up"
shot backed_up; list backed_up
adb pull $D/backup-test/TEST_bak.zip /tmp/TEST_bak.zip >/dev/null 2>&1
python3 - <<'PY' && pass "1 the zip: its list first, the TEST notes and the clip in it, no Trash or temp files" || fail "1 the zip's contents"
import zipfile, json, sys
z = zipfile.ZipFile("/tmp/TEST_bak.zip"); n = z.namelist()
print("entries:", n[:12])
m = json.loads(z.read(n[0])) if n and n[0] == "joycreator-backup.json" else None
want = ["TEST_bak_gone.md", "TEST_bak_same.md", "TEST_bak_newer.md", "TEST_bak_older.md", "Assets/TEST_clip.mp4"]
bad = [x for x in n if x.startswith(".joycreator/Trash/") or x.endswith(".joytmp") or x == ".joycreator/index.json"]
sys.exit(0 if m and all(w in n for w in want) and not bad and len(m["items"]) == len(n) - 1 else 1)
PY

echo "######## 2: change the folder after the backup"
adb shell "rm $F/TEST_bak_gone.md; sleep 2; printf 'changed here after the backup' > $F/TEST_bak_newer.md; printf 'older here' > $F/TEST_bak_older.md; touch -t 202001010000 $F/TEST_bak_older.md"

echo "######## 3: restore"
adb shell am force-stop "$PKG"; settle 2
door -e room restore-from --es name TEST_bak.zip
wait_for "Restore the backup" 60 && pass "3 the plan screen" || fail "3 no plan screen"
shot plan; list plan 30
tap_text "=Restore" >/dev/null 2>&1 || tap_text "Restore" 1
wait_for "Restored" 60 && pass "3 restored" || fail "3 not restored"
shot restored; list restored
[ "$(adb shell cat $F/TEST_bak_gone.md | tr -d '\r')" = "gone before restore" ] && pass "3 the deleted note came back" || fail "3 deleted note"
[ "$(adb shell cat $F/TEST_bak_newer.md | tr -d '\r')" = "changed here after the backup" ] && pass "3 a note changed since was not replaced" || fail "3 changed note replaced"
[ "$(adb shell cat $F/TEST_bak_older.md | tr -d '\r')" = "older here" ] && pass "3 a note older here was not replaced" || fail "3 older note replaced"
B=$(adb shell ls $F | tr -d '\r' | grep 'TEST_bak_older (backup')
echo "beside: $B"
[ -n "$B" ] && [ "$(adb shell cat "'$F/$B'" | tr -d '\r')" = "backup copy of older" ] && pass "3 the backup's newer copy came back beside it" || fail "3 nothing beside"
adb shell ls $F | tr -d '\r' | grep -q 'TEST_bak_newer (backup' && pass "3 a note changed since: the backup's comes back beside it (12-22)" || fail "3 the backup's copy of a changed note was skipped"
[ "$(adb shell ls $F | tr -d '\r' | grep -c '(backup')" = "2" ] && pass "3 nothing else copied beside" || fail "3 extra copies beside"

echo "######## 4: send a project as one .joy and open it again"
key KEYCODE_BACK; settle 1; adb shell am force-stop "$PKG"; settle 2   # the Restored card closed first
door -e room studio --es seed_test "TEST_bak_send"; settle 10; key KEYCODE_HOME; settle 2
door -e room library --ez all true --es q "TEST_bak_send" --ez sheet true; settle 8
shot project_sheet; list project_sheet 30
find_ui "Share" | grep -q . && pass "4 the project's Library sheet offers Share" || fail "4 no Share on the project sheet"
key KEYCODE_BACK; settle 1; key KEYCODE_HOME; settle 2
door -e room pack-send --es project "TEST_bak_send"; settle 12
adb shell ls -l "$D/send-test/" | tr -d '\r'
adb pull "$D/send-test/TEST_bak_send.joy" /tmp/send.joy >/dev/null 2>&1
python3 - <<'PY' && pass "4 one .joy file with the project and its picture inside" || fail "4 the .joy file"
import zipfile, json, sys
z = zipfile.ZipFile("/tmp/send.joy"); n = z.namelist(); print("joy:", n[:10])
m = json.loads(z.read("manifest.json"))
sys.exit(0 if "project.json" in n and m.get("projectName") == "TEST_bak_send" and any(x.startswith("media/") for x in n) else 1)
PY
n_before=$(adb shell "run-as $PKG sh -c 'grep -l \"TEST_bak_send\" files/faditor/projects/*/project.json 2>/dev/null | wc -l'" | tr -d '\r ')
adb shell mkdir -p $D/inbox
adb push /tmp/send.joy "$D/inbox/TEST_bak_send.joy" >/dev/null 2>&1
adb shell am force-stop "$PKG"; settle 2
door -e room open-with --es name "TEST_bak_send.joy"
wait_for "is in your projects" 40 && pass "4 Open with on the .joy brought the project in" || fail "4 not brought in"
shot received; list received
n_after=$(adb shell "run-as $PKG sh -c 'grep -l \"TEST_bak_send\" files/faditor/projects/*/project.json 2>/dev/null | wc -l'" | tr -d '\r ')
echo "projects named TEST_bak_send: $n_before -> $n_after"
[ "$n_after" = "$((n_before + 1))" ] && pass "4 a new project was added, the one there untouched" || fail "4 project count $n_before -> $n_after"
tap_text "Open in Studio" >/dev/null 2>&1; settle 10; shot opened
adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | grep -q FaditorEditorActivity && pass "4 Open in Studio opened it" || fail "4 Studio not open"
door -e room studio-cleanup-test --es project "TEST_bak_send"; settle 4
adb logcat -d -s AndroidRuntime:E | tail -20
echo "RESULT bak_backup: $ok passed, $bad failed"
echo "script done"
