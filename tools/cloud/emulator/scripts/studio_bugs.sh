# The open Studio bugs of 12-06 (thread "Fix the open Studio bugs"): one run that shows each on the emulator.
#  1. The lobby crashing when the window changes size under it (TAB-1 note, 12-05).
#  2. A sound-only project drawing no timeline (STU-4, Note 9 12-05).
#  3. A big shared-in file never showing how far its copy has got (FILE-1, Note 9 12-05).
# Every step leaves a picture; crashes are read from logcat. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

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
shot lobby_after_resize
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
    tap_text "Audio" >/dev/null 2>&1; settle 5
    dump audio_picker
    if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "sound_only" | grep -qv '^0$'; then
        tap_text "Show roots" >/dev/null 2>&1; settle 2
        tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
    fi
    tap_text "sound_only" >/dev/null 2>&1 || shot sound_not_found
    settle 6
    tap_text "Eagerly" >/dev/null 2>&1; tap 789 1218; settle 8
    shot sound_only_timeline
    adb shell input keyevent 62 >/dev/null 2>&1   # nothing; the picture above is the check
    crashes sound_only
    # back to the lobby without saving questions mattering
    key 4; settle 2; tap_text "Close & Save" >/dev/null 2>&1; settle 4; key 4; settle 2
else
    shot no_blank_audio
fi
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true

# ── 3. A big shared-in file ──────────────────────────────────────────────────
adb shell "dd if=/dev/urandom of=/sdcard/Download/big_share.mp4 bs=1048576 count=600" 2>&1 | tail -1
adb logcat -c
adb shell am start -a android.intent.action.SEND -t video/mp4 \
    --eu android.intent.extra.STREAM file:///sdcard/Download/big_share.mp4 \
    -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null
settle 5
shot share_card
dump share_card
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
tap_text "Copy into my folder" >/dev/null 2>&1 || echo "no Copy button"
for i in 1 2 3 4 5 6; do
    sleep 1
    dump "share_copying_$i"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "sav|MB|GB| of " | head -4 | sed "s/^/   $i: /"
done
shot share_after
crashes share
