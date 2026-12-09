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
for _ in 1 2 3 4; do
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "com.fadcam.MainActivity" \
        && python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Library" | grep -qv '^0$' && break
    key KEYCODE_BACK; settle 4; dump back_step
done
tap_text "Home" >/dev/null 2>&1; settle 5
both_ways lobby_project

adb shell service check activity | grep -q ": found" || dead_device "end"
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
