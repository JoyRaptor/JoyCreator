# ROTATE-SWEEP (job 18): every room and screen we can reach, turned sideways and back. Shots only; the report is by eye.
# For each room: <room>_1_up.png (upright), <room>_2_side.png (landscape), <room>_3_up_again.png (upright again).
# Rooms that cannot be reached are written to reached.txt as NOT REACHED (never silently skipped).
# Labels for rooms no other script uses (SpriteLab, VisLab, TextLab, Avatar Studio) are guesses: check reached.txt.
. "$HERE_LIB/lib_app.sh"

REACHED="$OUT/reached.txt"
: > "$REACHED"

# Remember the phone's rotation settings and put them back at the end (this is an emulator).
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT

# snap <file-stem>: a PNG named exactly <stem>.png in $OUT (same empty-picture check as shot)
snap() {
    local f="$OUT/$1.png"
    adb exec-out screencap -p > "$f"
    echo "snap $f ($(stat -c %s "$f") bytes)"
    [ -s "$f" ] || { rm -f "$f"; dead_device "snap $1"; }
}

# rot <0|1>: 0 = upright, 1 = landscape (accelerometer off so the phone stays where we put it)
rot() {
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "$1"
    settle 6
}

# clear_popups: close any hint or sheet that sits over the screen
clear_popups() {
    for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
}

# go_home: back to the lobby (the app reopens in the last room, so use the Home control, then Back as a fallback)
go_home() {
    tap_text "Home" >/dev/null 2>&1 || { key KEYCODE_BACK; settle 2; key KEYCODE_BACK; }
    settle 4
}

# sweep <room> <label>...: reach the room by the first label that matches, then the three shots.
sweep() {
    local room="$1"; shift
    local label hit=""
    for label in "$@"; do
        if tap_text "$label" >/dev/null 2>&1; then hit="$label"; break; fi
    done
    if [ -z "$hit" ]; then
        echo "NOT REACHED: $room (tried: $*)" | tee -a "$REACHED"
        shot "unreached_$room" >/dev/null 2>&1
        go_home
        return 0
    fi
    echo "reached $room via '$hit'" | tee -a "$REACHED"
    settle 6; clear_popups
    rot 0;  snap "${room}_1_up"
    rot 1;  snap "${room}_2_side"
    rot 0;  snap "${room}_3_up_again"
    go_home
}

# --- start: intro, then the lobby ---
through_intro
settle 3
go_home
clear_popups
rot 0; snap "lobby_1_up"; rot 1; snap "lobby_2_side"; rot 0; snap "lobby_3_up_again"

sweep library   "LIBRARY" "Library" "Open the library"
sweep settings  "Setup"
sweep capture   "CAPTURE"
sweep trash     "Trash" "Recently deleted"
sweep studio    "Start one" "New" "demo project"
sweep joybot    "Joybot"
sweep joybrush  "JOY BRUSH" "Joy Brush" "JoyBrush" "Drawing or painting"
sweep spritelab "SPRITE LAB" "SpriteLab" "Sprite Lab"
sweep vislab    "MUSICSCAPE" "MusicScape" "VIS LAB" "VisLab" "Vis Lab"
sweep textlab   "TITLESCREEN" "TitleScreen" "TEXT LAB" "TextLab" "Text Lab"
sweep avatar    "AVATAR" "Avatar Studio" "Avatar"

# Studio editor and its drawers: only if a project opened above (the editor shows "editor_title").
if tap_text "demo project" >/dev/null 2>&1 || tap_text "Start one" >/dev/null 2>&1; then
    settle 12; clear_popups
    rot 0; snap "studio_editor_1_up"; rot 1; snap "studio_editor_2_side"; rot 0; snap "studio_editor_3_up_again"
    for drawer in "Audio" "Effects" "Layers" "Export"; do
        if tap_text "$drawer" >/dev/null 2>&1; then
            settle 3; rot 0; snap "studio_${drawer}_1_up"; rot 1; snap "studio_${drawer}_2_side"; rot 0; snap "studio_${drawer}_3_up_again"
            echo "drawer $drawer shot" | tee -a "$REACHED"
            key KEYCODE_BACK; settle 2
        else
            echo "NOT REACHED: studio drawer $drawer" | tee -a "$REACHED"
        fi
    done
    go_home
fi

restore_rotation
trap - EXIT
echo "rotate sweep done; see reached.txt"
