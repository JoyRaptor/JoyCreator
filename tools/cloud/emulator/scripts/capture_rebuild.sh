# REB-CAM (12-10): the new Capture screen, all three modes (owner's picks A2 J2 B2-as-3-way C2 D2 E3 F2 G3 H3 I3 K1).
# Named capture_* so emulator.yml turns the emulated camera on. The mic is silent (-noaudio), so the voice take is quiet.
# Checks (PASS/FAIL/LOOK lines in result.txt):
#   Camera: the new screen is tab 0 (title Capture, the 3-way toggle, Joybot's record button, torch/flip/photo, the
#           eye); a take starts (pause appears, the magenta time pill), stops, and leaves one new file.
#   Screen: the toggle switches to it and says what it records (the system consent prompt is not tapped).
#   Audio:  the voice recorder shows (reels, look pill, bookmark); a take records, takes a bookmark, stops and saves a
#           recording folder with its parts and voice.json.
#   Playback (step 5): the saved view plays it back.
#   Overwrite (step 6): "Record from here" on the bookmark's row shows the warning card; yes records over for 2 s;
#           voice.json's segments change; one Undo puts the segments back exactly.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8; }
dismiss() { for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done; }
CAM="/sdcard/Android/data/$PKG/files/FadCam/Camera"
files() { adb shell "ls $CAM 2>/dev/null | wc -l" | tr -d '\r '; }
# The live camera picture (and a running take) never lets the screen reader in, so buttons are found while the screen
# is still and tapped by place later: at <label> taps the centre of the first match in the last saved dump <name>.
at() { local b; b=$(python3 "$HERE_LIB/uia.py" list "$OUT/ui_$1.xml" 2>/dev/null | grep -m1 -F "$2" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),'); [ -n "$b" ] || return 1; set -- $b; tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); }
svc() { adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -c "$1"; }

through_intro
settle 2
open_capture; dismiss
# Hide the picture first (eye) so the camera screen can be read; Joybot sleeps on it.
tap_text "Hide the picture" >/dev/null 2>&1; settle 3
shot cap_camera
if has_soon cap_camera "=Capture"; then say "PASS the new Capture screen is tab 0 (title Capture)"; else say "FAIL no new Capture screen (cap_camera.png; front $(front))"; fi
ok=1; for d in "Record with the camera" "Record the screen" "Record sound only"; do has cap_camera "$d" || { ok=0; echo "missing mode: $d"; }; done
[ $ok = 1 ] && say "PASS the 3-way toggle: Camera, Screen, Audio" || say "FAIL the 3-way toggle is missing a mode (cap_camera.png)"
ok=1; for d in "Start recording" "Torch" "Switch camera" "Take a photo" "Show the picture"; do has cap_camera "$d" || { ok=0; echo "missing button: $d"; }; done
[ $ok = 1 ] && say "PASS record, torch, flip, photo and the eye are there" || say "FAIL a camera button is missing (cap_camera.png)"
ok=1; for d in "Camera" "Time left" "Elapsed"; do has cap_camera "$d" || { ok=0; echo "missing fact: $d"; }; done
[ $ok = 1 ] && say "PASS the three facts: camera, time left, elapsed" || say "LOOK a fact label not found (cap_camera.png)"

# A camera take: start, pause shows, stop, one new file.
before=$(files)
tap_text "Show the picture" >/dev/null 2>&1; settle 2
at cap_camera "Start recording"; settle 8
shot cap_recording
if [ "$(svc RecordingService)" != "0" ] && adb logcat -d 2>/dev/null | grep -q "RECORDING_STARTED\|Recording started\|onRecordingStarted"; then say "PASS a camera take starts (the recorder runs)"
elif [ "$(svc RecordingService)" != "0" ]; then say "PASS a camera take starts (the recorder service runs)"
else say "FAIL the take did not start (cap_recording.png; front $(front))"; fi
at cap_camera "Start recording"; settle 6
after=$(files)
echo "camera files: $before -> $after"
if [ "${after:-0}" -gt "${before:-0}" ]; then say "PASS the take left a new file"; else say "FAIL no new file after the take ($before -> $after)"; fi
shot cap_stopped

# Screen mode: the note, no consent tapped.
tap_text "Record the screen" >/dev/null; settle 3
shot cap_screen
if has cap_screen "Records everything on your screen"; then say "PASS Screen mode says what it records"; else say "FAIL Screen mode note missing (cap_screen.png)"; fi

# Audio mode: the voice recorder; record, bookmark, stop.
tap_text "Record sound only" >/dev/null; settle 3
shot cap_audio
ok=1; for d in "Tape reels" "Choose the visualizer look" "Bookmark"; do has cap_audio "$d" || { ok=0; echo "missing voice part: $d"; }; done
[ $ok = 1 ] && say "PASS the voice recorder shows (reels, look pill, bookmark)" || say "FAIL a voice recorder part is missing (cap_audio.png)"
at cap_audio "| Record |"; settle 4
at cap_audio "Bookmark (hold"; settle 2
shot cap_audio_rec
[ "$(svc VoiceRecordService)" != "0" ] && say "PASS a voice take records (its service runs)" || say "FAIL the voice take did not start (cap_audio_rec.png)"
# Pause (the centre button), so the still screen can be read, then Stop and save.
at cap_audio "| Record |"; settle 3
if has_soon cap_audio_paused "Stop and save"; then tap_text "Stop and save" >/dev/null; say "PASS pause shows Stop and save"; else say "FAIL no Stop and save after pausing (cap_audio_paused.png)"; fi
settle 4
shot cap_audio_saved
voice=$(adb shell "run-as $PKG sh -c 'ls -R files/voice 2>/dev/null'" | tr -d '\r')
echo "$voice" | head -12
if echo "$voice" | grep -q "voice.json" && echo "$voice" | grep -q "part-"; then say "PASS the voice take saved its parts and voice.json"; else say "FAIL no saved voice recording in files/voice"; fi
json=$(adb shell "run-as $PKG sh -c 'cat files/voice/*/voice.json 2>/dev/null'" | tr -d '\r' | head -c 600)
echo "voice.json: $json"
echo "$json" | grep -q '"bookmarks":\[{' && say "PASS the bookmark is in the saved recording" || say "LOOK no bookmark in voice.json"

# Step 5: after Stop and save the Audio pane plays the recording back.
ok=1; for d in "=Play" "Back 3 s" "Back 1 s" "Forward 1 s" "Forward 3 s" "Skip silences" "Record more"; do
    has_soon cap_play "$d" || { ok=0; echo "missing playback part: $d"; }
done
[ $ok = 1 ] && say "PASS the playback view shows (play, -3/-1/+1/+3, skip silences, record more)" || say "FAIL a playback part is missing (cap_play.png)"
has cap_play "Repeat a part" && has cap_play "Playback speed" && say "PASS A-B and speed are there" || say "FAIL A-B or speed missing (cap_play.png)"
has cap_play "Show the bookmarks as a list" || has cap_play "Show the bookmarks as pills" && say "PASS the list/bookmarks toggle is there" || say "FAIL no list/bookmarks toggle (cap_play.png)"
tap_text "=Play" >/dev/null; settle 3
shot cap_playing
if adb logcat -d 2>/dev/null | grep -qi "VoicePlayer.*\(READY\|playing\)\|isPlaying.*true"; then say "PASS the recording plays back"
elif [ "$(count cap_playing "Pause playback")" != "0" ]; then say "PASS the recording plays back (Pause shows)"
else say "LOOK no sign of playback (cap_playing.png)"; fi
tap_text "Pause playback" >/dev/null 2>&1; settle 1

# Step 6: the guarded overwrite from the bookmark's row (list view); one Undo brings the old sound back.
json_now() { adb shell "run-as $PKG sh -c 'cat files/voice/*/voice.json 2>/dev/null'" | tr -d '\r'; }
segs() { echo "$1" | grep -o '"segments":\[[^]]*\]'; }
segs_before=$(segs "$(json_now)")
echo "segments before: $segs_before"
tap_text "Show the bookmarks as a list" >/dev/null; settle 2
if has_soon cap_list "Record over from the bookmark"; then say "PASS the bookmark's row has Record from here"; else say "FAIL no Record from here on the bookmark row (cap_list.png)"; fi
shot cap_list
tap_text "Record over from the bookmark" >/dev/null; settle 3
shot cap_over_card
if has_soon cap_over_card "One Undo brings it back"; then say "PASS the warning card says what gets replaced"; else say "FAIL no warning card after Record from here (cap_over_card.png)"; fi
[ "$(svc VoiceRecordService)" = "0" ] && say "PASS nothing records before the card's yes" || say "FAIL recording started before the yes"
tap_text "=Record over" >/dev/null; settle 2
shot cap_overwriting
[ "$(svc VoiceRecordService)" != "0" ] && say "PASS yes on the card records over (its service runs)" || say "FAIL the overwrite did not start (cap_overwriting.png)"
# Pause (the centre button, by its place in the idle dump) so the screen can be read, then Stop and save.
at cap_audio "| Record |"; settle 3
if has_soon cap_over_paused "Recording over from"; then say "PASS the recording view says it is recording over"; else say "FAIL no recording-over label (cap_over_paused.png)"; fi
shot cap_over_paused
tap_text "Stop and save" >/dev/null; settle 4
segs_over=$(segs "$(json_now)")
echo "segments after the overwrite: $segs_over"
if [ -n "$segs_over" ] && [ "$segs_over" != "$segs_before" ]; then say "PASS voice.json shows the overwrite (segments changed)"; else say "FAIL voice.json segments did not change after the overwrite"; fi
shot cap_over_saved
tap_text "=Undo" >/dev/null; settle 3
segs_undone=$(segs "$(json_now)")
echo "segments after Undo: $segs_undone"
if [ -n "$segs_undone" ] && [ "$segs_undone" = "$segs_before" ]; then say "PASS one Undo puts the old segments back exactly"; else say "FAIL Undo did not restore the earlier segments"; fi
shot cap_over_undone

tap_text "Record with the camera" >/dev/null; settle 3
shot cap_back_to_camera
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi

# No camera permission: the picture says so and offers "Allow the camera" (it was an empty black box, phone sweep 260).
# Taking the permission away stops the app; it is opened again, then the permission is given back.
adb shell pm revoke "$PKG" android.permission.CAMERA >/dev/null 2>&1; settle 2
open_capture
tap_text "Record with the camera" >/dev/null 2>&1; settle 2
if has_soon cap_no_camera "Allow the camera"; then say "PASS without the camera permission Capture asks for it"; else say "FAIL no camera ask without the permission (cap_no_camera.png)"; fi
shot cap_no_camera
adb shell pm grant "$PKG" android.permission.CAMERA >/dev/null 2>&1
adb shell "run-as $PKG sh -c 'rm -rf files/voice'" >/dev/null 2>&1
