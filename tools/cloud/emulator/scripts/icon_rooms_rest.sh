# ICON-a rest (12-10): room art on the floor fan (Setup: Recording, Studio; Packs: Sheets, Characters; Remote: Record),
# the Settings hub's Studio and Recording sections (chip, header, Editor / Camera video / Audio rows) and the search
# palette's Settings rows. Shots only; judge them by eye.
. "$HERE_LIB/lib_app.sh"
centre() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
hold_shot() {
    adb shell input swipe "$1" "$2" "$1" "$2" "$3" &
    local p=$!
    sleep 1.8
    shot "$4"
    wait "$p"
}
fan() {   # fan <floor word> <shot name>
    local XY
    XY=$(centre "=$1"); [ -z "$XY" ] && XY=$(centre "$1.")
    if [ -n "$XY" ]; then set -- $XY "$2"; hold_shot "$1" "$2" 3500 "$3"; settle 2; else echo "no $1 floor word"; fi
}

through_intro
settle 5
shot lobby
fan Setup fan_setup
fan Packs fan_packs
fan Remote fan_remote

# Search palette: type a Settings row that wears art.
swipe 540 620 540 1450 350
settle 3
adb shell input text "editor"
settle 2
shot palette_editor
adb shell input keyevent KEYCODE_BACK; settle 1
adb shell input keyevent KEYCODE_BACK; settle 2

# Settings hub: a plain tap on Setup.
tap_text "=Setup" || tap_text "Setup."
settle 4
shot hub_top
tap_text "Studio" >/dev/null 2>&1; settle 3
shot hub_studio
tap_text "Recording" >/dev/null 2>&1; settle 3
shot hub_recording
dump hub_recording; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40

adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -30
echo "script done"
