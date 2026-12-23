# STU-1tl: a fragmented film whose fragments name their frames' length once (ffmpeg, OBS) keeps its whole length when Studio
# opens it. 75 s in 2.5 s pieces: the old index guessed 2 s for each and Studio cut the clip to about 60 s.
. "$HERE_LIB/lib_edge_studio.sh"
through_intro; settle 2
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=640x360:rate=30 -t 75 -c:v libx264 -preset ultrafast -pix_fmt yuv420p \
    -g 75 -keyint_min 75 -sc_threshold 0 -movflags +frag_keyframe+empty_moov+default_base_moof /tmp/pieces.mp4
D=/sdcard/Android/data/$PKG/files; adb shell mkdir -p $D; adb push /tmp/pieces.mp4 $D/TEST_pieces.mp4 >/dev/null
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio-new -e name TEST-pieces -e video $D/TEST_pieces.mp4 >/dev/null
settle 25
for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done; settle 3
in_studio || { say "FAIL Studio did not open the film"; exit 1; }
shot fmp4_open
adb logcat -d | grep -E "Index scanned|Duration correction|Duration OK|our index|Timeline initialized" | cut -c1-200
adb logcat -d | grep -q "Index scanned, 30 fragments" && say "PASS it was opened through the film's index" || say "FAIL the index was not used: this run says nothing"
adb logcat -d | grep -q "Duration correction (shorter)" && say "FAIL Studio cut the clip as it opened" || say "PASS Studio did not shorten the clip"
key KEYCODE_BACK; settle 6
for id in $(adb shell "run-as $PKG ls files/faditor/projects" | tr -d '\r'); do
    adb shell "run-as $PKG cat files/faditor/projects/$id/project.json" > /tmp/p.json 2>/dev/null
    grep -q TEST_pieces /tmp/p.json && cp /tmp/p.json "$OUT/project.json"
done
end=$(python3 -c 'import json,sys; c=json.load(open(sys.argv[1]))["timeline"]["clips"][0]; print(c["outPointMs"])' "$OUT/project.json" 2>/dev/null)
[ -n "$end" ] && [ "$end" -ge 74900 ] && say "PASS the saved clip ends at ${end} ms of 75000" || say "FAIL the saved clip ends at ${end:-nothing} ms of 75000"
calm "the whole walk"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
