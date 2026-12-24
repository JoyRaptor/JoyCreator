# SH1-b in the Play build (play flavour, release, R8): speech with words and face tracking run, no crash.
# Run with:  tools/cloud-build.ps1 emulator <ref> capture_sh1b_play phone "" playRelease
# (the capture_ name gives the emulator its own moving test camera, back and front.)
#
# Speech: a 7 s clip with a computer voice saying known words (assets/sh1b/TEST_speech.mp4, made with Windows'
# speech voice and ffmpeg; nobody's real voice or picture) is shared into the app, "Start a project with it", then
# Studio's Transcript > Fast timing (the Vosk model, downloaded on first use). Pass: at least 3 of the spoken words are
# in the app's saved project. This is the R8 risk: the release build's speech code must load and run.
# Face: the face bench (FaceBenchActivity, the same FaceCapture as the Avatar room) on the emulator's front camera.
# There is no face in the test picture, so the honest pass is "Looking for your face" with the model timing a frame:
# MediaPipe's face landmarker started and ran in the shrunk build (the 12-05 FluentLogger fault stopped it at start).
# "Starting the camera" after 40 s means the model never answered. A real face finding the character stays a person's
# check on a phone. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

# has_lib <name>: is the native library inside the installed app? ffmpeg-kit and MediaPipe publish no x86_64 build, so on the
# x86_64 emulator speech and faces cannot run whatever the app does (runs 51052747665 and 51058438196). The app's own log
# line cannot tell: R8 strips it from the release build.
has_lib() { adb shell "for a in \$(pm path $PKG | cut -d: -f2); do unzip -l \$a; done" 2>/dev/null | grep -q "$1"; }

RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
alive() { [ -n "$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')" ]; }
crashes() { { adb logcat -d -b crash 2>/dev/null | grep -E "FATAL|$PKG"; adb logcat -d 2>/dev/null | grep -E "ANR in $PKG|FluentLogger|Failed to initialize"; } | grep -c .; }
top() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | sed 's/.*{//; s/}.*//'; }
start_act() {   # the test emulator's shell may open an activity the app does not export
    adb shell am start -n "$PKG/$1" "${@:2}" >/dev/null 2>&1
    settle 4
    top | grep -q "${1##*.}" || { adb shell su 0 am start -n "$PKG/$1" "${@:2}" >/dev/null 2>&1; settle 4; }
}

say "INFO package $PKG"
adb shell dumpsys package "$PKG" | grep -m1 versionName | sed 's/^ */INFO /' | tee -a "$RES"
case "$PKG" in *.beta) say "FAIL this is the debug app ($PKG), not the Play build";; esac

F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
for p in CAMERA RECORD_AUDIO READ_EXTERNAL_STORAGE READ_MEDIA_VIDEO POST_NOTIFICATIONS; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
through_intro
settle 3
choose_folder || say "INFO choose_folder stopped early"
adb logcat -c; adb logcat -b crash -c 2>/dev/null

# ---- speech ----
CLIP=/sdcard/Movies/TEST_speech.mp4
adb shell mkdir -p /sdcard/Movies
adb push "$HERE_LIB/assets/sh1b/TEST_speech.mp4" "$CLIP" >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$CLIP" >/dev/null 2>&1
settle 5
ID=$(adb shell content query --uri content://media/external/video/media --projection _id:_display_name 2>/dev/null \
    | tr -d '\r' | grep "TEST_speech" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | tail -1)
say "INFO media id of the clip: ${ID:-none}"
if [ -z "$ID" ]; then
    say "FAIL speech: the test clip did not reach the media store"
else
    adb shell am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission \
        --eu android.intent.extra.STREAM "content://media/external/video/media/$ID" \
        -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null 2>&1
    settle 6; shot speech_share_in; dump speech_share_in
    tap_text "Start a project with it" >/dev/null 2>&1 || tap_text "Start a project" >/dev/null 2>&1
    settle 12
    for g in "Got it" "Not now" "Close"; do tap_text "=$g" >/dev/null 2>&1 && settle 2; done
    shot speech_editor
    top | grep -q FaditorEditorActivity && say "PASS speech: the shared clip opened as a Studio project" \
        || say "FAIL speech: Studio did not open (top: $(top))"
    # The "Transcribe this video?" prompt, when it shows, starts the same engine; otherwise Transcript > Fast timing.
    if find_ui "Transcribe this video" | grep -q .; then
        tap_text "Fast timing" >/dev/null 2>&1; settle 1; tap_text "=OK" >/dev/null 2>&1
        say "INFO speech: started from the add-clip prompt"
    else
        # Transcript sits past Split/Delete in the clip tool row: slide the row left until it shows
        for k in 1 2 3 4 5; do
            find_ui "tool_transcript" | grep -q . && break
            RY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_split" | awk '{print $2}' | head -1)
            [ -z "$RY" ] && RY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_crop" | awk '{print $2}' | head -1)
            [ -z "$RY" ] && break
            SW=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${SW%x*}
            swipe $(( SW * 85 / 100 )) "$RY" $(( SW * 15 / 100 )) "$RY" 400; settle 2
        done
        tap_text "tool_transcript" >/dev/null 2>&1; settle 3
        if ! find_ui "transcript_model_fast" | grep -q .; then
            # nothing selected yet: select the clip on the timeline (its centre), then ask again
            tap_text "editor_timeline_view" >/dev/null 2>&1; settle 2
            tap_text "tool_transcript" >/dev/null 2>&1; settle 3
        fi
        # first use asks "Add a transcript source": OK shows the model choice (run 51052747665 stopped here)
        find_ui "Add a transcript source" | grep -q . && { tap_text "=OK" >/dev/null 2>&1; settle 3; }
        shot speech_model_choice; dump speech_model_choice
        tap_text "transcript_model_fast" >/dev/null 2>&1 || tap_text "Fast timing" >/dev/null 2>&1
    fi
    WORDS="purple elephant garden record voice movie paint"
    found=0; got=""
    for i in $(seq 1 36); do    # up to 6 minutes: the model download, then the clip
        settle 10
        # only Studio's own project files (a transcript is saved inline in its project); words a brush file or a
        # setting might hold would make a false pass anywhere wider
        P=$(adb shell su 0 sh -c "\"grep -rhoiE 'purple|elephant|garden|record|voice|movie|paint' /data/data/$PKG/files/faditor/projects 2>/dev/null\"" | tr -d '\r' | tr 'A-Z' 'a-z' | sort -u | tr '\n' ' ')
        found=0; got=""
        for w in $WORDS; do case " $P " in *" $w "*) found=$((found + 1)); got="$got $w";; esac; done
        [ "$found" -ge 3 ] && break
    done
    shot speech_after; dump speech_after
    if [ "$found" -ge 3 ]; then say "PASS speech: $found of 7 spoken words saved in the project:$got"
    elif ! has_lib libffmpegkit.so; then say "SKIP speech: this build has no ffmpeg library (ffmpeg-kit ships none for x86_64), so no clip's sound can be read here; check on an arm64 phone"
    else say "FAIL speech: only $found of 7 spoken words found ($got) after 6 minutes"; fi
fi
alive && say "PASS speech: the app is still running" || say "FAIL speech: the app is not running"
N=$(crashes); [ "$N" -eq 0 ] && say "PASS speech: no crash, freeze or MediaPipe start-up fault logged" \
    || { say "FAIL speech: $N crash/fault lines"; adb logcat -d -b crash | tail -60 > "$OUT/crash_speech.txt"; }

# ---- face tracking ----
adb logcat -c; adb logcat -b crash -c 2>/dev/null
start_act com.fadcam.ui.faditor.avatar.face.FaceBenchActivity
for g in "While using the app" "Allow" "Only this time"; do tap_text "$g" >/dev/null 2>&1 && settle 2; done
top | grep -q FaceBenchActivity && say "PASS face: the face bench opened" || say "FAIL face: the face bench did not open (top: $(top))"
state=""
for i in $(seq 1 8); do
    settle 5
    dump
    line=$(grep -oE "(Looking for your face|Face found|Starting the camera|Camera not allowed|Camera off)[^\"]*" /tmp/ui.xml | head -1)
    case "$line" in *"Looking for your face"*|*"Face found"*) state="$line"; case "$line" in *"model "[0-9]*" ms"*) break;; esac;; *) state="$line";; esac
done
shot face_bench; dump face_bench
say "INFO face status: $state"
case "$state" in
    *"model "[0-9]*" ms"*) say "PASS face: MediaPipe's face landmarker started and timed frames in the Play build";;
    *) if ! has_lib libmediapipe_tasks_vision_jni.so; then
           say "SKIP face: this emulator's processor has no MediaPipe library (x86_64); the face model is checked on an arm64 phone"
       else say "FAIL face: the face model never answered ($state)"; fi;;
esac
alive && say "PASS face: the app is still running" || say "FAIL face: the app is not running"
N=$(crashes); [ "$N" -eq 0 ] && say "PASS face: no crash, freeze or MediaPipe start-up fault logged" \
    || { say "FAIL face: $N crash/fault lines"; adb logcat -d -b crash | tail -60 > "$OUT/crash_face.txt"; }
key 4; settle 2
grep -q '^FAIL' "$RES" && say "RESULT FAIL" || say "RESULT PASS"
