# SH2-g: draft Play store phone screenshots, one per room, on made-up content only (never anyone's media).
# Run with:  tools/cloud-build.ps1 emulator <ref> store_shots phone33
# Content: two generated colour clips (assets/store: ffmpeg gradients and a Mandelbrot zoom) and the computer-voice clip
# (assets/sh1b/TEST_speech.mp4) shared into Studio; MusicScape, TitleScreen and Avatar as they open; a few strokes in
# a new JoyBrush drawing; Joybot's chat with no key. The status bar is put in Android's demo mode (full battery,
# 12:00, no notifications). Raw screens land as store_<n>_<room>.png; tools/show/compose_store_shots.py frames them.
# Drafts: the owner and the art lane pick and redo; the shots follow tasks/show/STORE_SHOTS.md. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
door() { adb shell am force-stop "$PKG"; settle 3; adb shell am start -W -n "$DOOR" -e room "$@" >/dev/null 2>&1; }
crash_offer_off() { find_ui "Send this crash report" | grep -q . && { tap_text "=Not now" >/dev/null 2>&1; settle 2; }; }
top() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | sed 's/.*{//; s/}.*//'; }
# never "Close" here: it is the X of TitleScreen and Joybot's chat (run 51053732083 shut both and shot the home screen)
calm() { crash_offer_off; local g; for g in "Got it" "Not now" "Skip" "Maybe later" "No thanks" "Later"; do tap_text "=$g" >/dev/null 2>&1 && settle 2; done; }
snap() {   # snap <n> <room> <activity word>
    settle "${4:-10}"; calm; clean_bar; settle 2
    shot "store_$1_$2"
    if top | grep -q "$3"; then say "PASS shot $1 $2 ($(top))"; else say "FAIL shot $1 $2: not in front ($(top))"; fi
}

for p in CAMERA RECORD_AUDIO READ_EXTERNAL_STORAGE READ_MEDIA_VIDEO READ_MEDIA_IMAGES POST_NOTIFICATIONS; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || say "INFO choose_folder stopped early"

# A clean status bar (Android's demo mode)
adb shell settings put global sysui_demo_allowed 1
dm() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null 2>&1; }
clean_bar() {   # again before every shot: the demo bar drops out along the way
    dm enter; dm clock -e hhmm 1200; dm battery -e level 100 -e plugged false; dm network -e wifi show -e level 4 -e mobile hide
    dm notifications -e visible false
}
clean_bar


# 2 Studio: three made-up clips shared in as a new project
adb shell mkdir -p /sdcard/Movies
for f in Sunset_Sky.mp4 Deep_Zoom.mp4; do adb push "$HERE_LIB/assets/store/$f" "/sdcard/Movies/$f" >/dev/null; done
adb push "$HERE_LIB/assets/sh1b/TEST_speech.mp4" /sdcard/Movies/Purple_Elephant.mp4 >/dev/null
for f in Sunset_Sky Deep_Zoom Purple_Elephant; do
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Movies/$f.mp4" >/dev/null 2>&1
done
settle 5
Q=$(adb shell content query --uri content://media/external/video/media --projection _id:_display_name 2>/dev/null | tr -d '\r')
ids=""
# a shared clip lands at the playhead (the start), so the last one shared comes first: voice clip first, sunset last
for f in Purple_Elephant Deep_Zoom Sunset_Sky; do
    i=$(echo "$Q" | grep "$f" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | tail -1)
    [ -n "$i" ] && ids="$ids${ids:+,}content://media/external/video/media/$i"
done
say "INFO shared clips: $ids"
# am cannot hand over a list of addresses: share one to start the project, then each of the others into it
first=$(echo "$ids" | cut -d, -f1)
adb shell am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission \
    --eu android.intent.extra.STREAM "$first" -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null 2>&1
settle 6; tap_text "Start a project with it" >/dev/null 2>&1; settle 12; calm
for u in $(echo "$ids" | cut -d, -f2- | tr ',' ' '); do
    adb shell am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission \
        --eu android.intent.extra.STREAM "$u" -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null 2>&1
    settle 6; tap_text "Add to" >/dev/null 2>&1; settle 10; calm
    find_ui "Transcribe this video" | grep -q . && { key 4; settle 2; }
done
# rewind: drag the timeline right so the first (colour) clip sits under the playhead
find_ui "editor_timeline_view" >/dev/null; TL=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "editor_timeline_view" | head -1)
if [ -n "$TL" ]; then set -- $TL; for k in 1 2 3; do swipe 150 "$2" 1000 "$2" 300; settle 1; done; fi
snap 2 studio FaditorEditorActivity 6

# 3 captions: Transcript > Fast timing on the voice clip (the last one: drag the timeline back left onto it)
if [ -n "$TL" ]; then set -- $TL; for k in 1 2 3; do swipe 1000 "$2" 150 "$2" 300; settle 1; done; tap "$1" "$2"; settle 2; fi
for k in 1 2 3 4 5; do   # Transcript sits past Split/Delete in the clip tool row
    find_ui "tool_transcript" | grep -q . && break
    RY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_split" | awk '{print $2}' | head -1)
    [ -z "$RY" ] && break
    swipe 900 "$RY" 150 "$RY" 400; settle 2
done
tap_text "tool_transcript" >/dev/null 2>&1; settle 3
find_ui "transcript_model_fast" | grep -q . || { tap_text "editor_timeline_view" >/dev/null 2>&1; settle 2; tap_text "tool_transcript" >/dev/null 2>&1; settle 3; }
# first use asks "Add a transcript source": OK shows the model choice (run 51052747665 stopped here)
find_ui "Add a transcript source" | grep -q . && { tap_text "=OK" >/dev/null 2>&1; settle 3; }
tap_text "transcript_model_fast" >/dev/null 2>&1 || tap_text "Fast timing" >/dev/null 2>&1
for i in $(seq 1 24); do settle 10; find_ui "elephant" | grep -q . && break; done
snap 3 captions FaditorEditorActivity 3

# 4 MusicScape, 5 TitleScreen, 6 Avatar, as they open
door vislab;  snap 4 musicscape VisLabActivity 14
door textlab; snap 5 titlescreen TextLabActivity 12
door avatar;  snap 6 avatar AvatarRoomActivity 14

# 7 JoyBrush: a new drawing with a few strokes
door joybrush-new; settle 8; calm
tap_text "Screen" >/dev/null 2>&1 || tap_text "Blank" >/dev/null 2>&1; settle 6
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${W%x*}; SH=${W#*x}
# a rosette in one go: finger down, a computed curve, finger up (straight swipes look like scratches)
python3 - "$SW" "$SH" > /tmp/rosette.sh <<'PY'
import math, sys
w, h = int(sys.argv[1]), int(sys.argv[2])
for petals, size in ((5, .34), (3, .16)):
    n = 110
    for i in range(n + 1):
        a = 2 * math.pi * i / n
        rad = w * size * (.62 + .38 * math.cos(petals * a))
        x, y = int(w * .54 + rad * math.cos(a)), int(h * .47 + rad * math.sin(a))
        print("input motionevent", "DOWN" if i == 0 else "UP" if i == n else "MOVE", x, y)
PY
adb push /tmp/rosette.sh /data/local/tmp/rosette.sh >/dev/null && adb shell sh /data/local/tmp/rosette.sh; settle 3
snap 7 joybrush JoyBrush 3

# 8 Capture, 9 Joybot, 10 Library
door capture;     snap 8 capture MainActivity 12
door joybot-chat; snap 9 joybot ChatAssistantActivity 10
door library;     settle 8; tap_text "Show everything" >/dev/null 2>&1; snap 10 library MainActivity 12
adb shell am force-stop "$PKG"; launch_app; snap 1 lobby MainActivity 14

dm exit
grep -q '^FAIL' "$RES" && say "RESULT FAIL" || say "RESULT PASS"
