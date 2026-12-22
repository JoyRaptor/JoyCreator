# After a new title's drawer is closed, is the screen really drawn again? Pictures were identical while the views had changed (12-22).
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-empty '{}'
proj TEST-film '{"clips":[c("wide",4000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
fresh() { adb shell rm -f /sdcard/ui.xml; dump "$1"; }
frames() { adb shell dumpsys gfxinfo $PKG | grep -m1 "Total frames"; }
sum() { md5sum "$(ls "$OUT"/*_$1.png | tail -1)" | cut -c1-8; }
for P in empty film; do
    open_studio TEST-$P; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
    for i in 1 2 3 4; do has tool_text_icon && break; swipe 918 2120 300 2120 300; settle 2; done
    tap_text tool_text_icon >/dev/null 2>&1; settle 5; shot ${P}_typing; frames
    key 4; settle 2; shot ${P}_keys_away; frames
    tap 1033 38; settle 3; shot ${P}_closed; frames
    settle 6; shot ${P}_closed_later; frames; fresh ${P}_closed
    [ "$(sum ${P}_closed_later)" != "$(sum ${P}_keys_away)" ] && r=1 || r=0; yes_no "$P: closing the title's drawer is drawn" $r
    adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp"; adb shell dumpsys SurfaceFlinger --list | grep -i fadcam
    tap_text btn_undo >/dev/null 2>&1; settle 3; shot ${P}_undone; frames; fresh ${P}_undone
    [ "$(sum ${P}_undone)" != "$(sum ${P}_closed_later)" ] && r=1 || r=0; yes_no "$P: Undo is drawn" $r
    adb shell input keyevent 3; settle 2; adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id TEST-$P >/dev/null; settle 6; shot ${P}_after_home
done
adb logcat -d | grep -E "Skipped|Choreographer|HWUI|OpenGLRenderer|EGL_|BufferQueue|FATAL" | tail -40
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
