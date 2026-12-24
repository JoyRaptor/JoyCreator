# FLD-a, FLD-c, FLD-g before they go to a phone: the real recorders, driven step by step through the debug door
# (FieldTakeProbe), with a test sound given to them in place of the microphone's. Nothing is played out loud.
# The screen with the webcam (FLD-g) is not here: the emulator has one encoder and its graphics give up; the phone entry does it.
# VERDICT lines: sound waits, sound starts, sound film, loud marks, whole film (sound), motion waits, motion starts, motion film, whole film (motion), settings back, crash.
. "$HERE_LIB/lib_owed.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
ok() { if [ "$2" = yes ]; then say "PASS $1: $3"; else say "FAIL $1: $3"; fi; }
FILES="/sdcard/Android/data/$PKG/files"
# step <what> …: one step; prints its answers
step() {
    local what=$1 i; shift
    adb logcat -d -s FieldTake > /tmp/f0; local had; had=$(grep -c "field: \(ok\|failed\) $what" /tmp/f0)
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room field-take --es do "$what" "$@" >/dev/null
    for i in $(seq 1 60); do
        adb logcat -d -s FieldTake > /tmp/f1
        [ "$(grep -c "field: \(ok\|failed\) $what" /tmp/f1)" -gt "$had" ] && break; sleep 1
    done
    diff /tmp/f0 /tmp/f1 | grep -o "field: .*" | tr -d '\r' | tee -a "$OUT/steps.txt"
}
# the film itself, read by ffprobe and not by the phone: does its sound last as long as its pictures?
whole() {
    local f; f=$(adb shell "find /sdcard/Android/data/$PKG/files -name '$(grep -o "film | [^|]*" /tmp/films | head -1 | sed 's/film | //; s/ *$//')'" | tr -d '\r' | head -1)
    adb pull "$f" "$OUT/film_$1.mp4" >/dev/null 2>&1
    ffprobe -v error -show_entries packet=codec_type,pts_time,duration_time -of csv=p=0 "$OUT/film_$1.mp4" > "$OUT/packets_$1.txt" 2>&1
    python3 - "$OUT/packets_$1.txt" > /tmp/w <<'PY'
import sys
t={'video':[],'audio':[]}
for l in open(sys.argv[1]):
    c=l.strip().split(',')
    if c[0] in t and len(c)>1 and c[1] not in ('','N/A'): t[c[0]].append(float(c[1]))
v,a=t['video'],t['audio']
gap=max([b-x for x,b in zip(a,a[1:])] or [0])
print('yes' if v and a and abs(max(a)-max(v))<1.5 and len(a)*1024/44100>0.8*max(v) else 'no')
print('%d pictures to %.2f s, %d pieces of sound to %.2f s, longest hole in the sound %.2f s' % (len(v),max(v or [0]),len(a),max(a or [0]),gap))
PY
    ok "whole film ($1)" "$(sed -n 1p /tmp/w)" "$(sed -n 2p /tmp/w)"
}
count() { adb logcat -d | grep -c "MotionLab action $1"; }

adb shell mkdir -p "$FILES"
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p; done
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
python3 "$HERE_LIB/field_sound.py" "$HERE_LIB/assets/sh1b/TEST_speech.mp4" /tmp/room.raw && adb push /tmp/room.raw "$FILES/TEST_room.raw" >/dev/null
through_intro; settle 5
open_app() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 5; }
open_app; adb logcat -G 16M; adb logcat -c

echo "######## on sound"
step begin --es what sound
step feed --es file TEST_room.raw
step cam-on; settle 11
a=$(count START); ok "sound waits" "$([ "$a" = 0 ] && echo yes)" "$a starts while the room only hums"
settle 60
a=$(count START); b=$(count STOP); ok "sound starts" "$([ "$a" = 2 ] && [ "$b" = 2 ] && echo yes)" "$a starts and $b stops for two times talking"
step cam-off; settle 8
step films > /tmp/films; cat /tmp/films
s=$(grep -o "film | .*" /tmp/films | sed 's/.*pictures [0-9]* from [0-9.]* to \([0-9.]*\) s.*/\1/')
ok "sound film" "$(python3 -c "print('yes' if 18 <= float('${s:-0}') <= 30 else 'no')")" "${s:-no film} s (7 s of talk twice, 4 s kept after each)"
m=$(grep -o "loud marks at.*" /tmp/films); ok "loud marks" "$(echo "$m" | grep -Eq "at [0-9.]+$" && echo yes)" "$m (one bang was in it)"
adb logcat -d > "$OUT/log_sound.txt"; whole sound
step end | grep -E "deleted|back|NOT"

echo "######## on motion (the emulator's camera has a box that moves)"
open_app; adb logcat -c
step begin --es what motion
step cam-on; settle 25
adb logcat -d | grep -q "MotionLab armed" && w=yes || w=no; ok "motion waits" $w "armed first: $w"
b=$(count START); step zoom --ef by 2.0; settle 3; step zoom --ef by 1.0; settle 5
a=$(count START); ok "motion starts" "$([ "$a" -ge 1 ] && echo yes)" "$a starts, $b of them before the zoom"
step cam-off; settle 8
step films > /tmp/films; cat /tmp/films
ok "motion film" "$(grep -Eq 'film \| .*pictures [1-9][0-9]+' /tmp/films && echo yes)" "$(grep -o "film |.*" /tmp/films | head -1)"
adb logcat -d > "$OUT/log_motion.txt"; whole motion
step end | grep -E "deleted|back|NOT"

n=$(grep -c "settings put back" "$OUT/steps.txt"); ok "settings back" "$([ "$n" = 2 ] && ! grep -qE "NOT PUT BACK|COULD NOT" "$OUT/steps.txt" && echo yes)" "$n of 2 times"
adb logcat -d -b crash | tee "$OUT/crash.txt" | grep -q "$PKG" && say "FAIL crash: see crash.txt" || say "PASS crash: none"
say "INFO script done"
