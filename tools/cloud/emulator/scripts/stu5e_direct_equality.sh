# STU-5e: an export into the Joy Creator folder is now muxed straight there and moved into place instead of being
# copied after the encode. Same file? One TEST project (a 4 s clip with 3 layers) exported twice into a real Joy
# Creator folder: once the old way (debug extra copy_after: temporary folder, then a copy) and once the new way.
# PASS needs: the new export logs EXPORT_DIRECT and no copy, the old one does not; both files decode to the same
# frames and the same sound (ffmpeg framemd5 of every video frame and audio packet); nothing left in .joycreator/Writing.
# Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS=4
DUR=$((SECS * 1000))
FOLDER=/sdcard/Documents/JoyCreatorTest

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
shot folder
adb shell am force-stop "$PKG"
make_clip "$SECS" 640x360
seed_project "TEST-stu5e-eq" "TEST stu5e equality" "$DUR" 3 none "TEST_stu5eq_clip"

# export_once <label> <extra args...>: one debug export, waits for its end; its logcat in $OUT/<label>_logcat.txt
export_once() {
    local label="$1"; shift
    adb logcat -c
    # "logcat -c" does not always clear on the emulator, and the wait below then read the PREVIOUS export's
    # "Export completed" and judged this one at 17 %. So: only lines from this export's start onward count.
    local t0; t0=$(adb shell date +%s | tr -d '\r')
    adb shell am start -n "$EXPORT_DEBUG" -e project_id TEST-stu5e-eq --ez keep_awake true "$@" >/dev/null
    local end="" i
    for i in $(seq 1 150); do
        sleep 4
        adb logcat -d -v epoch -s ExportService:* | awk -v t0="${t0:-0}" '$1 + 0 >= t0' > /tmp/exp.txt
        end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
        [ -n "$end" ] && break
    done
    adb logcat -d -v epoch | awk -v t0="${t0:-0}" '$1 + 0 >= t0' > "$OUT/${label}_logcat.txt"
    grep -E "ExportService|ExportManager|ExportDebug|DirectFolderOutput" "$OUT/${label}_logcat.txt" | tail -120 > "$OUT/${label}_export_lines.txt"
    for i in $(seq 1 30); do
        adb shell dumpsys activity activities | grep -q "ExportDebugActivity" || break
        sleep 2
    done
    echo "$end" | grep -q "completed" || { add_result "FAIL $label: ${end:-no end of export within 10 min}"; return 1; }
    local f
    f=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/${label}_logcat.txt" | sed -E 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
    [ -n "$f" ] || { add_result "FAIL $label: the export did not land in the Joy Creator folder"; return 1; }
    echo "$f" > "$OUT/${label}_name.txt"
    adb pull "$FOLDER/$f" "$OUT/${label}.mp4" >/dev/null || { add_result "FAIL $label: could not pull $FOLDER/$f"; return 1; }
    add_result "PASS $label exported: $f ($(stat -c %s "$OUT/${label}.mp4") bytes)"
}

export_once before --ez copy_after true
export_once after
if [ -f "$OUT/before.mp4" ] && [ -f "$OUT/after.mp4" ]; then
    grep -q "EXPORT_DIRECT writing into the folder" "$OUT/after_logcat.txt" && ! grep -q "Joy export: temp file deleted" "$OUT/after_logcat.txt" \
        && add_result "PASS the new export was written in the folder, no copy after" \
        || add_result "FAIL the new export did not take the in-folder route (after_export_lines.txt)"
    grep -q "EXPORT_DIRECT writing" "$OUT/before_logcat.txt" \
        && add_result "FAIL the copy_after export took the new route" \
        || add_result "PASS the copy_after export took the old route (temporary folder + copy)"
    command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
    for k in before after; do
        ffmpeg -loglevel error -i "$OUT/$k.mp4" -map 0:v -f framemd5 "$OUT/${k}_video.md5"
        ffmpeg -loglevel error -i "$OUT/$k.mp4" -map 0:a -c copy -f framemd5 "$OUT/${k}_audio.md5"
        ffprobe -v error -show_entries stream=codec_name,width,height,nb_frames,duration -of compact "$OUT/$k.mp4" > "$OUT/${k}_probe.txt"
    done
    nv=$(grep -vc '^#' "$OUT/after_video.md5")
    if [ "$nv" -gt 0 ] && cmp -s <(grep -v '^#' "$OUT/before_video.md5") <(grep -v '^#' "$OUT/after_video.md5"); then
        add_result "PASS same picture: all $nv decoded frames identical (framemd5)"
    else
        add_result "FAIL the pictures differ (before_video.md5 vs after_video.md5, $nv frames)"
    fi
    if cmp -s <(grep -v '^#' "$OUT/before_audio.md5") <(grep -v '^#' "$OUT/after_audio.md5"); then
        add_result "PASS same sound: every audio packet identical"
    else
        add_result "FAIL the sound differs (before_audio.md5 vs after_audio.md5)"
    fi
fi
left=$(adb shell "ls $FOLDER/.joycreator/Writing 2>/dev/null" | tr -d '\r' | grep -v '^$' | wc -l)
[ "$left" -eq 0 ] && add_result "PASS nothing left in .joycreator/Writing" || add_result "FAIL $left file(s) left in .joycreator/Writing"
adb shell "ls -la $FOLDER $FOLDER/.joycreator" > "$OUT/folder_after.txt" 2>&1

# clean up only what this run made
remove_project TEST-stu5e-eq
for k in before after; do
    [ -f "$OUT/${k}_name.txt" ] && adb shell rm -f "'$FOLDER/$(cat "$OUT/${k}_name.txt")'"
done
adb shell rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png
key 3
cat "$RESULT"
echo "script done"
