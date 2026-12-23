# The open Studio bugs of 12-06 (thread "Fix the open Studio bugs"): one run that shows each on the emulator.
#  1. The lobby crashing when the window changes size under it (TAB-1 note, 12-05).
#  2. A sound-only project drawing no timeline (STU-4, Note 9 12-05).
#  3. A big shared-in file never showing how far its copy has got (FILE-1, Note 9 12-05).
# Every step leaves a picture; crashes are read from logcat. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

# show <name>: a picture, and a small copy of it in the log (IMG <name> <base64 jpeg>), for sessions that cannot
# download the run's pictures
show() {
    shot "$1"
    local f; f=$(ls -t "$OUT"/*.png | head -1)
    if command -v convert >/dev/null 2>&1; then
        echo "IMG $1 $(convert "$f" -resize 300x -quality 55 jpg:- | base64 -w0)"
    fi
}

crashes() {   # crashes <label>: any app crash since the last clear, with its first lines
    echo "-- crashes after $1:"
    adb logcat -d -b crash 2>/dev/null | grep -A14 "FATAL EXCEPTION" | head -40 || true
    adb logcat -d | grep -A14 "AndroidRuntime: FATAL" | head -40 || true
}

# ── 1. Lobby and a window resize ─────────────────────────────────────────────
through_intro
settle 4
shot lobby_before_resize
read -r W H < <(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //; s/x/ /')
adb logcat -c; adb logcat -b crash -c 2>/dev/null || true
for SIZE in "$((W * 2))x$H" "${W}x${H}" "$((W * 2))x$((H * 2 / 3))" "${W}x${H}"; do
    adb shell wm size "$SIZE"; settle 5
done
show lobby_after_resize
crashes resize
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
adb shell pidof "$PKG" >/dev/null && echo "RESIZE: app still running" || echo "RESIZE: app process gone"
adb shell wm size "${W}x${H}"; settle 3
launch_app; settle 6

# ── 2. A sound-only project ──────────────────────────────────────────────────
python3 - <<'PY'
import math, struct, wave
w = wave.open('/tmp/sound_only.wav', 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(44100)
fr = [int(12000 * math.sin(2 * math.pi * 440 * i / 44100.0)) if (i // 22050) % 2 == 0 else 0 for i in range(44100 * 15)]
w.writeframes(struct.pack('<%dh' % len(fr), *fr)); w.close()
PY
adb push /tmp/sound_only.wav /sdcard/Download/sound_only.wav >/dev/null
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
if tap_text "Blank audio project" >/dev/null 2>&1; then
    settle 10
    tap_text "=Add" >/dev/null 2>&1; settle 3
    tap_text "Music or sound" >/dev/null 2>&1; settle 5
    dump audio_picker
    if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "sound_only" | grep -qv '^0$'; then
        tap_text "Show roots" >/dev/null 2>&1; settle 2
        tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
    fi
    tap_text "sound_only" >/dev/null 2>&1 || shot sound_not_found
    settle 6
    # the "Analyze audio waveforms" question comes up a little after the sound lands: answer it when it does
    for i in 1 2 3 4 5 6; do tap_text "Right away" >/dev/null 2>&1 && break; settle 2; done
    settle 6
    show sound_only_timeline
    dump sound_only_timeline
    # drag the timeline (a scrub) and look again: the ruler and playhead should move over the sound
    swipe 800 1750 300 1750 600; settle 2
    show sound_only_after_scrub
    crashes sound_only
    # back to the lobby without saving questions mattering
    key 4; settle 2; tap_text "Close & Save" >/dev/null 2>&1; settle 4; key 4; settle 2
else
    shot no_blank_audio
fi
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true

# ── 3. A big shared-in file ──────────────────────────────────────────────────
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
# as big as the emulator's card allows (the copy of 600 MB was over before the first look): up to 3 GB
FREE_MB=$(adb shell df -m /sdcard | tail -1 | awk '{print $4}' | tr -dc 0-9)
BIG_MB=$(( FREE_MB > 1200 ? (FREE_MB - 600 > 3000 ? 3000 : FREE_MB - 600) : 600 ))
echo "card free ${FREE_MB} MB; share-in file ${BIG_MB} MB"
ADB_TIMEOUT=300 adb shell "dd if=/dev/zero of=/sdcard/Download/big_share.mp4 bs=1048576 count=$BIG_MB" 2>&1 | tail -1
share() {
    adb shell am start -a android.intent.action.SEND -t video/mp4 \
        --eu android.intent.extra.STREAM file:///sdcard/Download/big_share.mp4 \
        -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null
    settle 5
}
adb logcat -c
share
dump share_card
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Choose my folder" | grep -qv '^0$'; then
    # the share card asks for the Joy Creator folder first: make it in Documents/JoyCreatorTest, then share again
    adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true
    tap_text "Choose my folder" >/dev/null 2>&1; settle 6
    tap_text "Make my Joy Creator folder" >/dev/null 2>&1 && settle 6
    tap_text "=Documents" >/dev/null 2>&1 || tap_text "Documents" >/dev/null 2>&1
    settle 3
    tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
    tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "Allow access to" >/dev/null 2>&1; settle 3
    tap_text "=ALLOW" >/dev/null 2>&1 || tap_text "ALLOW" >/dev/null 2>&1; settle 5
    show share_folder_chosen
    dump share_after_folder
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -12
    if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Copy into my folder" | grep -qv '^0$'; then
        key 4; settle 2; share; dump share_card2
    fi
fi
show share_card
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -14
tap_text "Copy into my folder" >/dev/null 2>&1 || echo "no Copy button"
for i in 1 2 3 4 5 6 7 8; do
    [ "$i" = 1 ] && show share_copying_first
    dump "share_copying_$i"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "sav|MB|GB| of " | head -4 | sed "s/^/   $i: /"
    [ "$i" = 2 ] && show share_copying
done
show share_after
crashes share

# ── 4. A project with no film: its preview's shape (DOOR-4 limit: previewed square, exported 9:16) ──────────
key 4; settle 2; key 3; settle 2
if seed_picture_project; then
    settle 4
    show no_film_preview
    adb logcat -d | grep -i -E "applyCanvasFrame|canvas aspect" | tail -5
fi
crashes no_film
