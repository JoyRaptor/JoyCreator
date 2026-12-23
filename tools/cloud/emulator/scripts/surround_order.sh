# W1-P019: which speaker does each sound reach? Three made-up films, a different tone on every channel,
# exported by the app; the files are pulled and measured off the device with FFmpeg.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"

tone() { echo "-f lavfi -i sine=frequency=$1:sample_rate=48000:duration=4"; }
pic="-f lavfi -i testsrc2=size=640x360:rate=30:duration=4"
enc="-c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -b:a 384k -shortest"
# 5.1 film: FL 300, FR 500, FC 700, LFE 60, BL 1100, BR 1300
ffmpeg -loglevel error -y $pic $(tone 300) $(tone 500) $(tone 700) $(tone 60) $(tone 1100) $(tone 1300) \
  -filter_complex "[1][2][3][4][5][6]join=inputs=6:channel_layout=5.1:map=0.0-FL|1.0-FR|2.0-FC|3.0-LFE|4.0-BL|5.0-BR[a]" \
  -map 0:v -map "[a]" $enc $M/six.mp4
# stereo film: left 400, right 900. mono film: 600
ffmpeg -loglevel error -y $pic $(tone 400) $(tone 900) -filter_complex "[1][2]join=inputs=2:channel_layout=stereo[a]" -map 0:v -map "[a]" $enc $M/two.mp4
ffmpeg -loglevel error -y $pic $(tone 600) -map 0:v -map 1:a -ac 1 $enc $M/mono.mp4
cp $M/six.mp4 "$OUT/source_six.mp4"

exports() {   # every export on the device, wherever the app put it
    { adb shell "find /sdcard/ -type f -name '*.mp4' 2>/dev/null"
      adb shell "run-as $PKG find /sdcard/Android/data/$PKG files -type f -name '*.mp4' 2>/dev/null"; } | tr -d '\r' | sort -u
}
run() {   # <name> <film> <true|false: the 5.1 tick>
    proj "TEST-$1" "{\"clips\":[c(\"$2\",4000,0)]}"
    adb shell "run-as $PKG sed -i 's/\"cleanAudio\": false/\"cleanAudio\": false, \"surround51\": $3/' files/faditor/projects/TEST-$1/project.json"
    adb logcat -c; C0=0; open_studio "TEST-$1"; settle 3
    exports > /tmp/before.txt
    export_now "$1" 120
    exports > /tmp/after.txt; grep -vxF -f /tmp/before.txt /tmp/after.txt | sed "s/^/  new: /" | tee -a "$RES"
    local f; f=$(grep -vxF -f /tmp/before.txt /tmp/after.txt | grep -v /projects/ | head -1)
    if [ -z "$f" ]; then say "FAULT $1: no file"
    else
        case "$f" in
            /sdcard/*) adb pull "$f" "$OUT/$1.mp4" >/dev/null 2>&1 || adb exec-out "run-as $PKG cat '$f'" > "$OUT/$1.mp4" ;;
            *) adb exec-out "run-as $PKG cat '$f'" > "$OUT/$1.mp4" ;;
        esac
        say "got $1: $f ($(stat -c %s "$OUT/$1.mp4") bytes)"
    fi
    adb logcat -d | grep -E "AUDIO_OUT|SurroundSupport" | tail -5 | tee -a "$RES"
    calm "$1"; key 4; settle 2; adb shell am force-stop $PKG; settle 2
}
run six_to_51 six true
run six_to_stereo six false
run two_to_51 two true
run mono_to_51 mono true
