# FOLD-1: record started by motion, and front and back as two files, on the emulator's EMULATED camera (its picture has a
# box that moves, so there is a moving subject without anyone moving a phone). Needs the workflow's camera options
# (emulator.yml turns them on for scripts named capture_*). The mic is silent (-noaudio), so On sound is not tried here.
. "$HERE_LIB/lib_app.sh"

videos() { adb shell "find /sdcard/ /data/data/$PKG/ -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort; }
new_videos() { videos > /tmp/after.txt; comm -13 /tmp/before.txt /tmp/after.txt; }
cap_log() { adb logcat -d -v time | grep -E "Motion|DualCam|SecondCamera|RecordingService|SoundTrigger|CaptureTrigger" | grep -v -E "^\s*$" ; }

through_intro
settle 3
adb shell dumpsys media.camera | grep -m4 -E "Number of camera devices|Camera ID|Facing"
open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null; settle 10; }
open_capture
for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 2; done
shot capture_screen; dump capture_screen
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60

echo "######## A: When to record = On motion"
tap_text "=On motion" || echo "NO On motion pill"
settle 2; shot motion_chosen
videos > /tmp/before.txt
adb logcat -c
tap_text "buttonStartStop" || echo "NO start button"
settle 4; shot motion_started_4s
settle 8; shot motion_12s
settle 18; shot motion_30s
dump motion_30s; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "record|wait|paus|[0-9]:[0-9]" | head -20
tap_text "buttonStartStop" || echo "NO stop button"
settle 12; shot motion_stopped
echo "== new videos"; new_videos | tee "$OUT/motion_files.txt"
cap_log > "$OUT/motion_log.txt"; grep -i -E "state|motion detected|resum|paus|trigger" "$OUT/motion_log.txt" | head -40
n=0; for f in $(cat "$OUT/motion_files.txt"); do n=$((n+1)); adb pull "$f" "$OUT/motion_$n.mp4" >/dev/null; done
which ffprobe >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
for f in "$OUT"/motion_*.mp4; do [ -f "$f" ] && { echo "== $f"; ffprobe -v error -show_entries stream=codec_type,width,height:format=duration -of compact "$f"; }; done
echo "== Detect rows after the motion take"
DB="/data/data/$PKG/databases/digital_forensics.db"
adb shell "sqlite3 $DB 'select event_type,class_name,start_ms,end_ms,confidence from ai_event'" | head -20
adb shell "sqlite3 $DB 'select display_name,current_uri from media_asset'" | head -10

echo "######## B: front and back as two files"
adb shell am force-stop "$PKG"; settle 2
PREFS="/data/data/$PKG/shared_prefs/app_prefs.xml"
adb exec-out cat "$PREFS" > /tmp/prefs.xml
python3 - <<'PY'
import re
s = open('/tmp/prefs.xml', encoding='utf-8').read()
for k in ("camera_selection", "dualcam_two_files", "pref_motion_mode_enabled", "pref_sound_trigger_enabled"):
    s = re.sub(r'\s*<(string|boolean) name="%s"[^>]*?(/>|>[^<]*</\1>)' % k, '', s)
add = ('    <string name="camera_selection">DUAL_PIP</string>\n    <boolean name="dualcam_two_files" value="true" />\n'
       '    <boolean name="pref_motion_mode_enabled" value="false" />\n')
s = s.replace('</map>', add + '</map>')
open('/tmp/prefs.xml', 'w', encoding='utf-8').write(s)
PY
adb push /tmp/prefs.xml /data/local/tmp/prefs.xml >/dev/null
adb shell "cp /data/local/tmp/prefs.xml $PREFS"
open_capture
shot dual_screen; dump dual_screen
videos > /tmp/before.txt
adb logcat -c
tap_text "buttonStartStop" || echo "NO start button"
settle 6; shot dual_started; settle 10; shot dual_16s
tap_text "buttonStartStop" || echo "NO stop button"
settle 14; shot dual_stopped
echo "== new videos"; new_videos | tee "$OUT/dual_files.txt"
cap_log > "$OUT/dual_log.txt"; grep -i -E "dual|second|error|fail" "$OUT/dual_log.txt" | head -40
n=0; for f in $(cat "$OUT/dual_files.txt"); do n=$((n+1)); adb pull "$f" "$OUT/dual_$n.mp4" >/dev/null; done
for f in "$OUT"/dual_*.mp4; do [ -f "$f" ] && { echo "== $f"; ffprobe -v error -show_entries stream=codec_type,width,height:format=duration -of compact "$f"; }; done
echo "script done"
