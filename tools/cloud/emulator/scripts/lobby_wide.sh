# DOOR-2 (DR2-c, DR2-d): the lobby upright and sideways, empty and then with one project in it. Shots only; the
# lobby has no text nodes for the hero or the strip, so the report is by eye. Also dumps the New row's labels
# (contentDescription) so a missing Drawing / Music visual chip shows in the log. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT

# rot <0|1>: 0 = the device's natural way up, 1 = turned a quarter (accelerometer off so it stays)
rot() {
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "$1"
    settle 7
}

# both_ways <stem>: a shot each way round, and the New row's labels
both_ways() {
    rot 0
    shot "${1}_rot0"
    dump "${1}_rot0"
    echo "-- labels ${1}_rot0"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "new|drawing|music|visual|sheet|character|recent|look" | head -30
    rot 1
    shot "${1}_rot1"
    dump "${1}_rot1"
    echo "-- labels ${1}_rot1"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "new|drawing|music|visual|sheet|character|recent|look" | head -30
    rot 0
}

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
both_ways lobby_empty

# One project, so the hero has a name and the recents row has a card.
seed_picture_project || echo "seed did not finish (shots above say where)"
# The seed turned the system file picker back on; with it on, the app asks for its Joy Creator folder again on the way
# out (JoyFolderSetupActivity). Off again, as run.sh left it, so the app returns to the lobby.
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true
# Back out of the editor (and the Library it was opened from) until the lobby's own words are on screen.
# The Library opens over the lobby, so the lobby's words stay in the tree; the Library's sort button means "not yet".
in_lobby() { dump back_step; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "carry on with" | grep -qv '^0$' \
    && python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "library_sort" | grep -qx '0'; }
for step in 1 2 3 4 5 6 7 8; do
    in_lobby && break
    echo "back step $step: $(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity' | tr -d '\r')"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -6
    if ! adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$PKG"; then
        launch_app; settle 12; continue         # backed out of the app: open it again (it opens on the lobby)
    fi
    # the editor's own way out first (its system Back is taken by the selection), then Back
    # ("Close Editor?" asks first: Close & Save)
    # A shot each step: on the tablet (run 48447518963) "Close & Save" was tapped and the editor stayed open,
    # while the phone left; the shot shows what was over the button.
    shot "back_step_$step"
    tap_text "Close & Save" >/dev/null 2>&1 || tap_text "Back to your projects" >/dev/null 2>&1 || key KEYCODE_BACK
    settle 5
done
in_lobby || echo "NOT BACK IN THE LOBBY (see back_step dump)"
settle 4
both_ways lobby_project
# What the lobby's hero and card read for a picture-only project: its saved clips and layers (first 3000 bytes).
echo "-- seeded project.json"
for f in $(adb shell run-as "$PKG" find files -name project.json 2>/dev/null | tr -d '\r'); do
    echo "== $f"
    adb shell run-as "$PKG" cat "$f" 2>&1 | head -c 3000; echo
    adb shell run-as "$PKG" ls -la "$(dirname "$f")" 2>&1 | head -20
done

# The New row's two new chips open their rooms (DR2-c): tap each by its spoken label, shot, come back.
for label in "Start a new drawing" "Make a new music visual"; do
    rot 0
    if tap_text "$label" >/dev/null 2>&1; then
        settle 10
        shot "chip_$(echo "$label" | tr ' ' '_')"
        adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
        key KEYCODE_BACK; settle 4
        in_lobby || { key KEYCODE_BACK; settle 4; }
        in_lobby || { launch_app; settle 8; }
    else
        echo "NO CHIP: $label"
    fi
done

adb shell service check activity | grep -q ": found" || dead_device "end"
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
