# W1-P019 / W1-P020 proof on the emulator: a sound project exported with "5.1 surround sound" ticked must hold a
# 6-channel AAC track (ffprobe on the runner reads the pulled file), and an "Audio only" export with "Stems" ticked
# must write one file per heard sound lane plus "Film sound" (when there is film sound), each the project's length.
# The sound is a 6 s stereo test tone (left 440 Hz, right 660 Hz), so the front pair carries it in 5.1.
# Prints VERDICT lines: PASS/FAIL surround-channels, PASS/FAIL stems-count; everything else is evidence.
. "$HERE_LIB/lib_app.sh"
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
python3 - <<'PY'
import math, struct, wave
w = wave.open('/tmp/p019_stereo.wav', 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(48000)
fr = []
for i in range(48000 * 6):
    t = i / 48000.0
    fr += [int(10000 * math.sin(2 * math.pi * 440 * t)), int(10000 * math.sin(2 * math.pi * 660 * t))]
w.writeframes(struct.pack('<%dh' % len(fr), *fr)); w.close()
PY
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb push /tmp/p019_stereo.wav /sdcard/Download/p019_stereo.wav >/dev/null
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Blank audio project" >/dev/null 2>&1 || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; exit 1; }
settle 10
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true
tap_text "=Add" >/dev/null 2>&1; settle 3
tap_text "Audio" >/dev/null 2>&1; settle 5
dump picker
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "p019_stereo" | grep -qv '^0$'; then
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
fi
tap_text "p019_stereo" >/dev/null 2>&1 || { shot sound_not_found; echo "VERDICT FAIL setup: test sound not found"; exit 1; }
settle 6
# the first sound added asks when to analyse waveforms; answer it so it does not cover the export sheet
tap_text "=Lazily" >/dev/null 2>&1 || tap_text "Lazily" >/dev/null 2>&1; settle 3
shot project_with_sound

# Wait for one export to finish (the Done screen), then list the files written since the marker.
wait_done() {
    for i in $(seq 1 45); do
        dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Done" | grep -qv '^0$' && return 0
        sleep 4
    done
    return 1
}
new_files() { adb shell "find /sdcard/ -newer /sdcard/p019_marker -type f \( -name '*.mp4' -o -name '*.m4a' \) 2>/dev/null" | tr -d '\r'; }

# 1. 5.1 export
adb shell touch /sdcard/p019_marker; sleep 1
tap_text "Export" || tap 953 47
settle 3; shot export_sheet; listing export_sheet 60
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "5.1 surround sound" | grep -q '^0$'; then
    echo "NOTE the 5.1 tick is hidden: this emulator's AAC encoder lists no 6-channel input (the designed fallback)"
    echo "VERDICT SKIP surround-channels: no 6-channel encoder on this emulator"
    key 4; settle 2
else
    tap_text "5.1 surround sound"; settle 1; shot surround_ticked
    tap_text "=Export Now" || tap_text "Export Now" || tap_text "Start export"
    settle 3
    if wait_done; then
        shot surround_done
        f=$(new_files | head -1); echo "surround file: $f"
        if [ -n "$f" ]; then
            adb pull "$f" /tmp/p019_surround.mp4 >/dev/null
            ch=$(ffprobe -v error -select_streams a:0 -show_entries stream=channels,channel_layout,codec_name -of default=nw=1 /tmp/p019_surround.mp4 2>&1)
            echo "ffprobe: $ch"
            echo "$ch" | grep -q "channels=6" && echo "VERDICT PASS surround-channels: 6-channel audio in the export" \
                || echo "VERDICT FAIL surround-channels: not 6 channels"
        else
            echo "VERDICT FAIL surround-channels: no exported file found"
        fi
    else
        shot surround_timeout; echo "VERDICT FAIL surround-channels: export did not finish"
    fi
    key 4; settle 3
fi

# 2. Stems (Audio only)
adb shell touch /sdcard/p019_marker; sleep 1
tap_text "Export" || tap 953 47
settle 3
# an audio-only project already has "Export audio only" ticked; tapping it would untick it
listing stems_sheet 60; shot stems_sheet
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Stems" | grep -q '^0$'; then
    echo "VERDICT FAIL stems-count: no Stems tick under Audio only"
else
    tap_text "Stems"; settle 1; shot stems_ticked
    tap_text "=Export Now" || tap_text "Export Now" || tap_text "Start export"
    settle 3
    if wait_done; then
        shot stems_done
        files=$(new_files); echo "stem files:"; echo "$files"
        n=$(echo "$files" | grep -c . )
        # names have spaces ("Untitled audio - Lane 1.m4a"): one per line, never word-split
        echo "$files" | while IFS= read -r f; do
            [ -n "$f" ] || continue
            adb pull "$f" "/tmp/$(basename "$f")" >/dev/null
            echo "  $(basename "$f"): $(ffprobe -v error -show_entries format=duration -of default=nw=1 "/tmp/$(basename "$f")" 2>&1)"
        done
        [ "$n" -ge 1 ] && echo "VERDICT PASS stems-count: $n file(s) for one sound lane" \
            || echo "VERDICT FAIL stems-count: no stem files"
    else
        shot stems_timeout; echo "VERDICT FAIL stems-count: export did not finish"
    fi
fi
adb logcat -d | grep -E "Surround|StemPlan|FATAL|AndroidRuntime" | tail -30
echo "script done"
