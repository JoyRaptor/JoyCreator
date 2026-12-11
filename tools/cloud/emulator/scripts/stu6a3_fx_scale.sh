# STU-6a round 3: does an effect look the same in the smaller PLAYBACK preview as at full size, and does the EXPORT
# still render it at full clip resolution?
# For each effect, a TEST project (a 1920x1080 3 s clip with one effect card) is
#  1. opened in the editor (paused at 0 ms) with the debug-only size-pair check (fx_size_pair_delay_ms): the held
#     frame's finished chain is read back at the source's size and at the size a playing frame works at
#     (fx_pair_source_0.png / fx_pair_shown_0.png, pulled as pair-<fx>-source.png / pair-<fx>-shown.png);
#  2. exported through ExportDebugActivity; the file's size (ffprobe) and three frames (0.5, 1.5, 2.5 s, as PNG) and
#     every frame's md5 (framemd5) are kept, so a run of joy-creator and a run of this branch can be compared.
# The comparison (mean difference per effect, export frames base vs branch) is done on the PC from the artifacts.
# A build without the size-pair hook (joy-creator) simply leaves no pair files. Touches only what it makes.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS=3
DUR=$((SECS * 1000))
FXS="${STU6A3_FXS:-caustics stained_glass steamed_glass gaussian_blur glow film noise zoom_blur}"

through_intro; settle 2
adb shell am force-stop "$PKG"
make_clip "$SECS" 1920x1080
ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 /tmp/stu_clip.mp4 | tee "$OUT/source_size.txt"
for fx in $FXS; do seed_project "TEST-stu6a3-$fx" "TEST stu6a3 $fx" "$DUR" 0 "$fx" "TEST_stu6a3_$fx" >/dev/null; done
: > "$OUT/export_names.txt"

for fx in $FXS; do
    # ── 1. the size pair in the editor ──
    name="pair-$fx"
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG rm -f cache/fx_pair_source_0.png cache/fx_pair_shown_0.png"
    adb logcat -c
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "TEST-stu6a3-$fx" --ez open_preview true \
        --el fx_size_pair_delay_ms 7000 >/dev/null
    settle 14
    tap_text "Got it" >/dev/null 2>&1 && settle 2
    shot "${name}_editor"
    got=""
    for i in $(seq 1 10); do
        n=$(adb shell "run-as $PKG ls cache" 2>/dev/null | tr -d '\r' | grep -c '^fx_pair_.*_0\.png$')
        [ "$n" = 2 ] && { got=1; break; }
        sleep 2
    done
    adb logcat -d -v epoch | grep -E "FX_SIZE_PAIR|MotionPreviewReadback|preview draw failed" > "$OUT/${name}_log.txt"
    if [ -n "$got" ]; then
        sleep 2   # the second file may still be being written
        adb exec-out run-as "$PKG" cat cache/fx_pair_source_0.png > "$OUT/${name}-source.png"
        adb exec-out run-as "$PKG" cat cache/fx_pair_shown_0.png > "$OUT/${name}-shown.png"
        s1=$(ffprobe -v error -show_entries stream=width,height -of csv=p=0 "$OUT/${name}-source.png")
        s2=$(ffprobe -v error -show_entries stream=width,height -of csv=p=0 "$OUT/${name}-shown.png")
        add_result "PASS $name source $s1 shown $s2"
    else
        add_result "SKIP $name: no size-pair files (a build without the hook, or the chain did not draw; ${name}_log.txt)"
    fi
    adb shell "run-as $PKG rm -f cache/fx_pair_source_0.png cache/fx_pair_shown_0.png"

    # ── 2. the export ──
    name="export-$fx"
    adb shell am force-stop "$PKG"; settle 2
    adb logcat -c
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "TEST-stu6a3-$fx" --ez keep_awake true >/dev/null
    end=""
    for i in $(seq 1 120); do
        adb logcat -d -v epoch -s ExportService:* > /tmp/exp.txt
        end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
        [ -n "$end" ] && break
        sleep 3
    done
    adb logcat -d -v epoch > /tmp/exp_full.txt
    grep -E "ExportService|ExportManager|ExportDebug" /tmp/exp_full.txt | tail -80 > "$OUT/${name}_lines.txt"
    if ! echo "$end" | grep -q "completed"; then add_result "FAIL $name: ${end:-no end within 6 min}"; continue; fi
    fname=$(grep -oE "TRACE_COMMIT .* \([0-9]+ bytes\)|Exported into the Joy Creator folder: .*" /tmp/exp_full.txt | sed -E 's/^TRACE_COMMIT //; s/ \([0-9]+ bytes\)$//; s/^Exported into the Joy Creator folder: //; s#.*/##' | grep -E "^(TEST|JoyCreator_[0-9]{8}_[0-9]{6})" | tail -1)
    echo "$fname" >> "$OUT/export_names.txt"
    path=$(adb shell "find /sdcard/ /storage/ -name '$fname' -type f 2>/dev/null" | tr -d '\r' | head -1)
    if [ -z "$fname" ] || [ -z "$path" ]; then add_result "FAIL $name: exported file not found ($fname)"; continue; fi
    adb pull "$path" "/tmp/$fx.mp4" >/dev/null
    size=$(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "/tmp/$fx.mp4")
    ffmpeg -loglevel error -i "/tmp/$fx.mp4" -map 0:v:0 -f framemd5 "$OUT/${name}.framemd5"
    for t in 0.5 1.5 2.5; do
        ffmpeg -loglevel error -y -ss "$t" -i "/tmp/$fx.mp4" -frames:v 1 "$OUT/${name}-t$t.png"
    done
    frames=$(grep -vc '^#' "$OUT/${name}.framemd5")
    add_result "PASS $name size $size frames $frames (source $(cat "$OUT/source_size.txt"))"
    for i in $(seq 1 20); do
        adb shell dumpsys activity activities | grep -q "ExportDebugActivity" || break
        sleep 2
    done
done

adb shell am force-stop "$PKG"
for fx in $FXS; do remove_project "TEST-stu6a3-$fx"; done
sort -u "$OUT/export_names.txt" | while read -r f; do
    [ -n "$f" ] || continue
    adb shell "find /sdcard/ /storage/ -name '$f' -type f 2>/dev/null" | tr -d '\r' | sort -u | while read -r g; do
        [ -n "$g" ] && { echo "removing export $g"; adb shell rm -f "'$g'"; }
    done
done
adb shell rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png
adb shell "run-as $PKG ls files/faditor/projects" > "$OUT/projects_after.txt"
grep -q TEST-stu6a3 "$OUT/projects_after.txt" && add_result "FAIL cleanup: a TEST-stu6a3 project is still there" || add_result "PASS cleanup"
key 3
cat "$RESULT"
echo "script done"
