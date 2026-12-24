# SH1-d: storage works on the Play build, which has no all-files access. With Android's folder picker on (emulator only),
# a real Joy Creator folder is picked; a Studio project is made, the app is closed and opened again, and the project is
# in the folder and in the Library; a JoyBrush drawing (one finger stroke) exports as a JPEG straight into the folder.
# Run with:  tools/cloud-build.ps1 emulator <ref> sh1d_play_storage phone "" playRelease      Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
words() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-60}"; }
inside() { adb shell "find /sdcard/Documents/JoyCreatorTest -type f 2>/dev/null" | tr -d '\r' | sort; }

say "INFO package $PKG"
adb shell dumpsys package "$PKG" | grep -q "android.permission.MANAGE_EXTERNAL_STORAGE" \
    && say "FAIL the Play build asks for all-files access" || say "PASS the Play build does not ask for all-files access"
adb shell appops get "$PKG" MANAGE_EXTERNAL_STORAGE | tee -a "$RES"

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
shot lobby_after_folder
inside > "$OUT/folder_0.txt"; cat "$OUT/folder_0.txt"
[ -s "$OUT/folder_0.txt" ] && say "PASS the folder step wrote into the picked folder ($(wc -l < "$OUT/folder_0.txt") files)" \
    || say "FAIL nothing was written into the picked folder"

# 1. a Studio project, kept across a close and open
# the lobby's own Start one (navigate_to_tab 0 opens Remote, and a loose "New" match is not the button: 50220211384)
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 10
for g in "Got it" "Not now" "Skip" "Close" "Maybe later"; do tap_text "=$g" >/dev/null 2>&1 && settle 2; done
tap_text "=Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 14
shot project_made
adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | grep -q FaditorEditorActivity \
    && say "PASS the Studio editor opened on a new project" || say "FAIL the Studio editor did not open (project_made)"
key 4; settle 4
adb shell am force-stop "$PKG"; settle 3
inside > "$OUT/folder_1.txt"
NEWP=$(comm -13 "$OUT/folder_0.txt" "$OUT/folder_1.txt"); echo "$NEWP" > "$OUT/project_files.txt"; cat "$OUT/project_files.txt"
[ -n "$NEWP" ] && say "PASS the Studio project is saved in the picked folder ($(echo "$NEWP" | wc -l) new files)" \
    || say "FAIL the Studio project left no file in the picked folder"
launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1 || adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay library >/dev/null 2>&1
settle 6; shot library_after_reopen
words library_after_reopen 80 > "$OUT/library_words.txt"
# "0 projects" and "nothing in it yet" are the empty lobby (the old loose match passed on them)
if grep -qE "(^|[^0-9])[1-9][0-9]* projects?" "$OUT/library_words.txt" && ! grep -q "nothing in it yet" "$OUT/library_words.txt"; then
    say "PASS after closing and opening the app, the project is still there ($(grep -oE '[1-9][0-9]* projects?' "$OUT/library_words.txt" | head -1))"
else say "FAIL after closing and opening the app, no project is listed (library_after_reopen)"; fi

# 2. a JoyBrush drawing exported into the folder
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null 2>&1; settle 14
for g in "Got it" "Not now" "Skip"; do tap_text "=$g" >/dev/null 2>&1 && settle 2; done
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); X=${W%x*}; Y=${W#*x}
swipe $((X / 4)) $((Y / 2)) $((X * 3 / 4)) $((Y / 2 + 80)) 700; settle 2
swipe $((X / 3)) $((Y * 2 / 5)) $((X * 2 / 3)) $((Y * 3 / 5)) 700; settle 3
shot drawing
inside > "$OUT/folder_2.txt"
tap_text "Joybot" >/dev/null 2>&1; settle 3; tap_text "Files:" >/dev/null 2>&1 || tap_text "Files" >/dev/null 2>&1; settle 2
tap_text "Export…" >/dev/null 2>&1; settle 3
shot export_menu
tap_text "Export as JPEG" >/dev/null 2>&1; settle 10
shot after_export
inside > "$OUT/folder_3.txt"
NEWJ=$(comm -13 "$OUT/folder_2.txt" "$OUT/folder_3.txt" | grep -i '\.jpe\?g$'); echo "$NEWJ" > "$OUT/jpg_files.txt"; cat "$OUT/jpg_files.txt"
[ -n "$NEWJ" ] && say "PASS a JoyBrush JPEG export lands in the picked folder ($NEWJ)" \
    || say "FAIL no JPEG reached the picked folder after Export as JPEG"

adb logcat -d -b crash > "$OUT/crash-buffer.txt" 2>&1
[ -s "$OUT/crash-buffer.txt" ] && grep -q "$PKG" "$OUT/crash-buffer.txt" && say "FAIL the app crashed (crash-buffer.txt)" || say "PASS no crash"
adb logcat -d | grep -iE "SecurityException|EACCES|Permission denied|FileNotFoundException" | grep -v "uiautomator" | tail -40 > "$OUT/storage_errors.txt"
[ -s "$OUT/storage_errors.txt" ] && say "LOOK storage errors in the log (storage_errors.txt)" || say "PASS no storage permission errors in the log"
inside > "$OUT/folder_final.txt"
echo "script done"
