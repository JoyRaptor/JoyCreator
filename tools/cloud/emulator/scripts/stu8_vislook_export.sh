# STU-8m (D-5): A VISLAB LOOK IS IN THE EXPORTED FILM, from its first frame to its last, on the emulator (sourced by run.sh).
# Owner 12-15: Lyric Flight "looks great while scrubbing, thin while playing, and is missing from the exported film".
# A project as he makes one: two plain black film clips (3 s each, their own sound off), a song on the sound track
# (a steady tone, used from 2 s in so its loudness is steady from the film's first frame: the stars' speed and
# streaks follow the music, and a song's first moments rise from silence), and a Lyric Flight visualizer hearing the SONG over the whole 6 s. The film is exported whole
# (ExportDebugActivity, no taps) and frames are read back from the MP4 at 0.05 s (the first frame: not an empty sky),
# 1 s, 2.9 s (the end of clip 1), 3.5 s and 5.8 s (clip 2). The film is black, so every lit pixel is the look.
# "Lit" is above grey 8 (the stars and their glow: is the look there); above grey 40 (bright streaks) is printed too,
# for reading only: the streaks' brightness follows the song, which the look hears for 2.2 s before the first frame,
# in preview as in export, so a first frame after a quiet stretch is a full sky, dimmer.
# Before the fix the export drew a visualizer only on the film clip it hears, and this one hears a sound clip, so the
# whole film came out black; the first frame of a look also showed one tick of stars (a fresh renderer).
# Prints CHECK lines; result.txt holds them.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
PID=TEST-stu8m-vislook

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"

if ! command -v ffmpeg >/dev/null 2>&1; then
    sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
fi
command -v ffmpeg >/dev/null 2>&1 || { add_result "CHECK ffmpeg on the runner: FAIL"; cat "$RESULT"; return 0 2>/dev/null || exit 0; }
ffmpeg -loglevel error -y -f lavfi -i "color=c=black:size=720x1280:rate=30:duration=6" -c:v libx264 -preset ultrafast \
    -g 30 -pix_fmt yuv420p /tmp/TEST_stu8m_black.mp4
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=220:sample_rate=44100:duration=10" -af "volume=0.8" \
    -c:a aac -b:a 128k /tmp/TEST_stu8m_song.m4a
python3 - "$PID" <<'PY'
import json, sys
pid = sys.argv[1]
def piece(n, a, b):
    return {"id": "%s-clip-%d" % (pid, n), "sourceUri": "project://TEST_stu8m_black.mp4", "inPointMs": a, "outPointMs": b,
            "sourceDurationMs": 6000, "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0}
song = {"id": "%s-song" % pid, "label": "Song", "sourceUri": "project://TEST_stu8m_song.m4a", "sourceDurationMs": 10000,
        "inPointMs": 2000, "outPointMs": 8000, "offsetMs": 0, "volumeLevel": 1.0, "pan": 0.0, "muted": False}
viz = {"id": "%s-viz" % pid, "styleId": "joy_retro_grid", "audioSourceRef": song["id"], "startMs": 0, "endMs": 6000,
       "centerX": 0.5, "centerY": 0.5, "widthFraction": 0.9, "heightFraction": 0.6, "visLook": "lyric-flight"}
tl = {"clips": [piece(1, 0, 3000), piece(2, 3000, 6000)], "overlayClips": [], "rippleMode": "ripple",
      "audioClips": [song], "textOverlays": [], "waveformOverlays": [viz]}
p = {"schemaVersion": 7, "id": pid, "name": "TEST stu8m Lyric Flight export", "createdAt": 1796689329454,
     "lastModified": 1796689706543, "timeline": tl, "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(p, open("/tmp/%s.json" % pid, "w"))
PY
for f in "$PID.json" TEST_stu8m_black.mp4 TEST_stu8m_song.m4a; do adb push "/tmp/$f" "/data/local/tmp/$f" >/dev/null; done
adb shell chmod 644 "/data/local/tmp/$PID.json" /data/local/tmp/TEST_stu8m_black.mp4 /data/local/tmp/TEST_stu8m_song.m4a
D="files/faditor/projects/$PID"
adb shell "run-as $PKG rm -rf $D; run-as $PKG mkdir -p $D && run-as $PKG cp /data/local/tmp/$PID.json $D/project.json && run-as $PKG cp /data/local/tmp/TEST_stu8m_black.mp4 $D/TEST_stu8m_black.mp4 && run-as $PKG cp /data/local/tmp/TEST_stu8m_song.m4a $D/TEST_stu8m_song.m4a"

# The export
adb logcat -c
adb shell am start -n "$EXPORT_DEBUG" -e project_id "$PID" --ez keep_awake true >/dev/null
end=""
for i in $(seq 1 200); do
    sleep 4
    adb logcat -d -v epoch -s ExportService:* > /tmp/exp.txt
    end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
    [ -n "$end" ] && break
done
adb logcat -d -v epoch > "$OUT/export_logcat.txt"
echo "export end: $end"
grep -E "buildWaveformSlots|VisLab look failed|StudioVis|LookFallback|assembleClipVideoEffects clip" "$OUT/export_logcat.txt" | tail -14
if grep -q "VisLab look failed to draw" "$OUT/export_logcat.txt"; then
    add_result "CHECK the look drew in VisLab (no classic stand-in): FAIL (VisLab look failed to draw, see export_logcat.txt)"
else
    add_result "CHECK the look drew in VisLab (no classic stand-in): PASS"
fi
NAME=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/export_logcat.txt" | sed -E 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
if [ -n "$NAME" ] && adb pull "$FOLDER/$NAME" "$OUT/export.mp4" >/dev/null 2>&1; then
    add_result "CHECK the film exported: PASS ($NAME)"
    WH=$(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=s=x:p=0 "$OUT/export.mp4")
    W=${WH%x*}; H=${WH#*x}
    LIT=""
    for t in 0.05 1.0 2.9 3.5 5.8; do
        ffmpeg -loglevel error -y -ss "$t" -i "$OUT/export.mp4" -frames:v 1 "$OUT/frame_${t}s.png"
        ffmpeg -loglevel error -y -ss "$t" -i "$OUT/export.mp4" -frames:v 1 -vf format=gray -f rawvideo /tmp/f.gray
        S=$(python3 -c "
import sys
d = open('/tmp/f.gray', 'rb').read()
n = max(1, len(d))
print('%.2f %.2f' % (100.0 * sum(1 for v in d if v > 8) / n, 100.0 * sum(1 for v in d if v > 40) / n))")
        B=${S#* }; S=${S% *}
        echo "frame at ${t} s: ${S}% of the picture lit, ${B}% bright"
        LIT="$LIT $t:$S"
    done
    python3 - $LIT <<'PY' | tee -a "$RESULT"
import sys
lit = {a.split(":")[0]: float(a.split(":")[1]) for a in sys.argv[1:]}
def check(ok, what):
    print("CHECK %s: %s" % (what, "PASS" if ok else "FAIL"))
check(all(v > 0.5 for v in lit.values()),
      "the look is in every frame read, both clips (lit %s)" % ", ".join("%s s %.2f%%" % (k, v) for k, v in lit.items()))
check(lit.get("0.05", 0) >= 0.5 * lit.get("1.0", 0) and lit.get("0.05", 0) > 0.5,
      "the first frame is not an empty sky (%.2f%% lit against %.2f%% at 1 s)" % (lit.get("0.05", 0), lit.get("1.0", 0)))
check(lit.get("5.8", 0) > 0.5 and lit.get("3.5", 0) > 0.5,
      "the look carries on over the second clip (%.2f%%, %.2f%%)" % (lit.get("3.5", 0), lit.get("5.8", 0)))
PY
    adb shell rm -f "'$FOLDER/$NAME'"
else
    add_result "CHECK the film exported: FAIL (no export file; $end)"
fi

adb shell "run-as $PKG rm -rf files/faditor/projects/$PID files/hero/exports/$PID.txt"
adb shell rm -f "/data/local/tmp/$PID.json" /data/local/tmp/TEST_stu8m_black.mp4 /data/local/tmp/TEST_stu8m_song.m4a
cat "$RESULT"
echo "script done"
