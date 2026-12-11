# AUD-1c: a clean-up copy plays in place of a video clip's own sound, in the export and in the preview's players.
# The test video carries a 440 Hz tone; its "clean copy" is a 1320 Hz tone (22050 Hz mono) on the source's clock.
# Three TEST projects are seeded straight into the app's files, one clip trimmed to 1.0-5.0 s each:
#   on       the copy On                        -> the export's sound is 1320 Hz, its picture identical to "off"
#   off      the same copy parked (card Off)     -> the export's sound is the video's 440 Hz
#   pingpong the copy On, ping-pong loop 3 s     -> 1320 Hz all through, the backward leg included (its reversed copy
#                                                  is made while the export prepares)
# First the debug CleanSoundProbe: a marked item in an ExoPlayer built like the Studio preview's reads its sound from
# the copy (22050 Hz mono) and its picture from the video; a missing copy plays the video's own sound.
# Sound is measured on the runner: band-pass at 440 and at 1320 Hz, RMS level of each (ffmpeg astats).
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS=6
DUR=$((SECS * 1000))
FOLDER=/sdcard/Documents/JoyCreatorTest
FILES="/data/user/0/$PKG/files"

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"
make_clip "$SECS" 320x180
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=1320:sample_rate=22050:duration=$SECS" -ac 1 -c:a aac /tmp/stu_clean.m4a
ls -l /tmp/stu_clean.m4a
adb push /tmp/stu_clean.m4a /data/local/tmp/stu_clean.m4a >/dev/null
adb shell chmod 644 /data/local/tmp/stu_clean.m4a

seed_clean() {   # seed_clean <id> <name> <mode: on|off|pingpong>
    seed_project "$1" "$2" "$DUR" 0 none "TEST_stuaud1c_$3"
    python3 - "$1" "$3" "$FILES/faditor/projects/$1/audio_baked/TEST_stuaud1c_clean.m4a" <<'PY'
import json, sys
pid, mode, path = sys.argv[1], sys.argv[2], sys.argv[3]
p = json.load(open("/tmp/%s.json" % pid))
c = p["timeline"]["clips"][0]
c["inPointMs"], c["outPointMs"] = 1000, 5000
if mode == "off":
    c["parkedCleanSound"] = path
else:
    c["cleanSound"] = path
c["cleanSoundKind"] = "Reduce noise"
if mode == "pingpong":
    c["loopMode"], c["loopAfterMs"] = 2, 3000
json.dump(p, open("/tmp/%s.json" % pid, "w"))
PY
    adb push "/tmp/$1.json" "/data/local/tmp/$1.json" >/dev/null
    local d="files/faditor/projects/$1"
    adb shell "run-as $PKG mkdir -p $d/audio_baked && run-as $PKG cp /data/local/tmp/$1.json $d/project.json && run-as $PKG cp /data/local/tmp/stu_clean.m4a $d/audio_baked/TEST_stuaud1c_clean.m4a"
    adb shell "run-as $PKG ls -l $d $d/audio_baked"
}
seed_clean TEST-stuaud1c-on "TEST aud1c on" on
seed_clean TEST-stuaud1c-off "TEST aud1c off" off
seed_clean TEST-stuaud1c-pp "TEST aud1c pingpong" pingpong

export_once() {   # export_once <label> <project id>
    local label="$1" pid="$2"
    adb logcat -c
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "$pid" --ez keep_awake true >/dev/null
    local end="" i
    for i in $(seq 1 150); do
        sleep 4
        adb logcat -d -v epoch -s ExportService:* > /tmp/exp.txt
        end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
        [ -n "$end" ] && break
    done
    adb logcat -d -v epoch > "$OUT/${label}_logcat.txt"
    grep -E "ExportService|ExportManager|ExportDebug|CleanSound" "$OUT/${label}_logcat.txt" | tail -120 > "$OUT/${label}_export_lines.txt"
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

band_db() {   # band_db <file> <Hz> [from s] [to s]: RMS level (dB) of that band
    local ss="${3:-0}" to="${4:-999}"
    ffmpeg -hide_banner -nostats -ss "$ss" -to "$to" -i "$1" -vn -af "bandpass=f=$2:w=60,bandpass=f=$2:w=60,astats=metadata=0:reset=0" \
        -f null - 2>&1 | grep -m1 "RMS level dB" | awk '{print $NF}'
}
louder() {   # louder <a dB> <b dB> <margin>: a is louder than b by margin
    python3 -c "import sys; a,b,m=sys.argv[1:4]; f=lambda x: -200.0 if x in ('','-inf','inf') else float(x); sys.exit(0 if f(a)-f(b)>=float(m) else 1)" "$1" "$2" "$3"
}
judge() {   # judge <label> <want Hz> <other Hz> [from] [to] <what>
    local hi lo
    hi=$(band_db "$OUT/$1.mp4" "$2" "${4:-0}" "${5:-999}"); lo=$(band_db "$OUT/$1.mp4" "$3" "${4:-0}" "${5:-999}")
    if louder "$hi" "$lo" 20; then add_result "PASS $6 ($2 Hz $hi dB, $3 Hz $lo dB)"
    else add_result "FAIL $6 ($2 Hz $hi dB, $3 Hz $lo dB)"; fi
}

# the preview's players
adb shell "run-as $PKG mkdir -p files/aud1c && run-as $PKG cp /data/local/tmp/stu_clip.mp4 files/aud1c/TEST_clip.mp4 && run-as $PKG cp /data/local/tmp/stu_clean.m4a files/aud1c/TEST_clean.m4a"
adb logcat -c
adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.audio.CleanSoundProbe" \
    -e video "$FILES/aud1c/TEST_clip.mp4" -e copy "$FILES/aud1c/TEST_clean.m4a" --ei in 1000 --ei out 5000 >/dev/null
for i in $(seq 1 30); do sleep 2; adb logcat -d | grep -q "PROBE cleansound done\|PROBE cleansound failed" && break; done
adb logcat -d | grep "PROBE cleansound" | tee "$OUT/probe.txt"
while IFS= read -r l; do
    c=$(echo "$l" | sed -nE 's/.*CHECK (.*): (PASS|FAIL)\s*$/\2 preview probe: \1/p')
    [ -n "$c" ] && add_result "$c"
done < "$OUT/probe.txt"
grep -q "PROBE cleansound done" "$OUT/probe.txt" || add_result "FAIL preview probe: did not finish (probe.txt)"

export_once on TEST-stuaud1c-on
export_once off TEST-stuaud1c-off
[ -f "$OUT/on.mp4" ] && judge on 1320 440 0 999 "copy On: the export's sound is the clean copy, not the video's"
[ -f "$OUT/off.mp4" ] && judge off 440 1320 0 999 "copy Off: the export's sound is the video's own"
if [ -f "$OUT/on.mp4" ] && [ -f "$OUT/off.mp4" ]; then
    for k in on off; do ffmpeg -loglevel error -i "$OUT/$k.mp4" -map 0:v -f framemd5 "$OUT/${k}_video.md5"; done
    nv=$(grep -vc '^#' "$OUT/on_video.md5")
    if [ "$nv" -gt 0 ] && cmp -s <(grep -v '^#' "$OUT/on_video.md5" | cut -d, -f1,2,6) <(grep -v '^#' "$OUT/off_video.md5" | cut -d, -f1,2,6); then
        add_result "PASS the picture is the video's, unchanged: all $nv decoded frames identical On vs Off"
    else
        add_result "FAIL the picture differs between On and Off (on_video.md5 vs off_video.md5, $nv frames)"
    fi
    ffprobe -v error -show_entries stream=codec_type,duration -of compact "$OUT/on.mp4" | tee "$OUT/on_probe.txt"
fi

# last: its export first makes a reversed video (slow on the emulator's software encoder)
# ffmpeg-kit ships arm only: the emulator (x86) cannot reverse a video, so the ping-pong leg is proven on the Note 9
# (phone queue entry aud1c-pingpong)
case "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" in
    arm*) export_once pingpong TEST-stuaud1c-pp ;;
    *) add_result "LOOK ping-pong skipped: no ffmpeg on an x86 emulator (Note 9 queue aud1c_pingpong)" ;;
esac
if [ -f "$OUT/pingpong.mp4" ]; then
    judge pingpong 1320 440 0 4 "ping-pong, forward pass: the clean copy"
    judge pingpong 1320 440 4.2 7 "ping-pong, the loop's legs (backward first): the clean copy, reversed"
    grep -q "CleanSoundReversed.*made" "$OUT/pingpong_logcat.txt" \
        && add_result "PASS the backward leg's reversed clean copy was made while preparing" \
        || add_result "LOOK no 'made' line for the reversed clean copy (pingpong_export_lines.txt)"
fi
adb logcat -d -b crash > "$OUT/crash.txt"
grep -q "FATAL EXCEPTION" "$OUT/crash.txt" && add_result "FAIL crash (crash.txt)" || add_result "PASS no crash"

# clean up only what this check made
for p in TEST-stuaud1c-on TEST-stuaud1c-off TEST-stuaud1c-pp; do remove_project "$p"; done
for k in on off pingpong; do
    [ -f "$OUT/${k}_name.txt" ] && adb shell rm -f "'$FOLDER/$(cat "$OUT/${k}_name.txt")'"
done
adb shell "run-as $PKG rm -rf files/aud1c"
adb shell rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png /data/local/tmp/stu_clean.m4a
key 3
cat "$RESULT"
echo "script done"
