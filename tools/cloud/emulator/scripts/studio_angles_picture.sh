# Studio with a film from two phones: the big preview keeps a picture through play, a cut to the other angle while it
# plays, the pause after it, and Undo. Pictures at 2 to 45 seconds, so black for a moment and black for good are told
# apart, first on a quiet machine and then with every core of it kept busy. Run on phone33 (four decoders at once).
. "$HERE_LIB/lib_edge_studio.sh"
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
adb shell setprop log.tag.PlayerEvents DEBUG
light() {   # brightness of the middle of the big preview
    python3 - "$(ls -t "$OUT"/*_"$1".png | head -1)" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('L'); w, h = im.size
px = list(im.crop((int(w * .3), int(h * .2), int(w * .7), int(h * .6))).resize((40, 40)).getdata())
print(sum(px) // len(px))
PY
}
# watch <tag> <what>: pictures at about 2, 5, 12, 25 and 45 seconds from now
watch() {
    local t0 s all="" n last=0 soon=0; t0=$(date +%s)
    for s in 2 5 12 25 45; do
        while [ $(( $(date +%s) - t0 )) -lt $s ]; do sleep 0.3; done
        shot "$1_$s"; n=$(light "$1_$s"); all="$all ${s}s:$n"; last=$n; [ $s = 2 ] || [ $s = 5 ] && [ "$n" -lt 40 ] && soon=1
    done
    if [ "$last" -lt 40 ]; then say "FAIL $2: black for good ($all )"
    elif [ $soon = 1 ]; then say "FAIL $2: black, then it came back ($all )"
    else say "PASS $2 ($all )"; fi
}
round() {   # <tag> <what kind of round>
    open_studio TEST-angles; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; settle 6
    in_studio || { say "FAIL $2: did not stay open"; return; }
    shot "$1_open"; [ "$(light "$1_open")" -ge 40 ] && say "PASS $2, opened: a picture" || say "FAIL $2, opened: black"
    tap_text "Play or pause" >/dev/null 2>&1; sleep 4; shot "$1_play"; [ "$(light "$1_play")" -ge 40 ] && say "PASS $2, playing: a picture" || say "FAIL $2, playing: black"
    tap_text "Cut to Phone B" >/dev/null 2>&1 || say "FAIL $2: the other angle was not found"
    sleep 5; shot "$1_cut"; [ "$(light "$1_cut")" -ge 40 ] && say "PASS $2, the other angle while playing: a picture" || say "FAIL $2, the other angle while playing: black"
    adb logcat -d -b main | grep -c . >/dev/null; tap_text "Play or pause" >/dev/null 2>&1; watch "$1_paused" "$2, paused after the cut"
    local have; have=$(adb shell "run-as $PKG cat files/faditor/projects/TEST-angles/project.json" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)["timeline"]["clips"]))')
    [ "$have" = 2 ] || say "FAIL $2: $have pieces after the cut, not 2"
    tap_text "=Undo" >/dev/null 2>&1; watch "$1_undone" "$2, after Undo"
    calm "$2"; key KEYCODE_BACK; settle 3; adb shell am force-stop $PKG; settle 1
}
through_intro; settle 2
# as the app records them: fragmented, a key picture every second, with sound; bright all over
for s in a:0x9fd8ff b:0xffd89f; do
    ffmpeg -loglevel error -y -f lavfi -i "color=c=${s#*:}:size=1080x1920:rate=30:duration=40" -f lavfi -i "testsrc2=size=400x300:rate=30:duration=40" \
        -f lavfi -i "sine=frequency=440:sample_rate=48000:duration=40" -filter_complex "[0][1]overlay=x=300+100*sin(t):y=300" -g 30 -bf 0 -c:v libx264 -preset veryfast \
        -b:v 8M -pix_fmt yuv420p -c:a aac -movflags frag_keyframe+empty_moov+default_base_moof $M/angle_${s%:*}.mp4
done
angles() {
    proj TEST-angles "{'clips':[c('angle_a',40000,takeId='TEST-take',audioMuted=True)],'overlayClips':[c('angle_a',40000,1,takeId='TEST-take',audioMuted=True,objHidden=True,objLocked=True,layerId='TEST-la',overlayStartMs=0),c('angle_b',40000,2,takeId='TEST-take',audioMuted=True,objHidden=True,objLocked=True,layerId='TEST-lb',overlayStartMs=0)],'audioClips':[{'id':'TEST-s','sourceUri':'project://angle_a.mp4','inPointMs':0,'outPointMs':40000,'sourceDurationMs':40000,'offsetMs':0,'layerId':'audio','label':'Take sound'}],'layers':{'trackDefs':[{'id':'TEST-la','kind':'VIDEO','name':'Phone A'},{'id':'TEST-lb','kind':'VIDEO','name':'Phone B'}]}}"
}
if [ -n "$ROUNDS" ]; then   # studio_open_picture.sh: only open it, many times
    BAD=0; angles
    for i in $(seq 1 $(nproc)); do ( while :; do :; done ) & BUSY="$BUSY $!"; done
    for n in $(seq 1 $ROUNDS); do
        adb logcat -c; open_studio TEST-angles; tap_text "Got it" >/dev/null 2>&1; settle 8; shot "open_$n"; L=$(light "open_$n")
        echo "  opening $n: brightness $L; first frames $(adb logcat -d | grep -c renderedFirstFrame), drawn again $(adb logcat -d | grep -c 'has not reached the preview')"
        [ "$L" -ge 40 ] || BAD=$((BAD + 1))
    done
    kill $BUSY 2>/dev/null; calm openings
    [ $BAD = 0 ] && say "PASS all $ROUNDS openings show the picture" || say "FAIL $BAD of $ROUNDS openings stayed black"
    grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"; exit 0
fi
angles; round q1 "quiet"
angles; round q2 "quiet again"
for i in $(seq 1 $(nproc)); do ( while :; do :; done ) & BUSY="$BUSY $!"; done
angles; round b1 "busy"
angles; round b2 "busy again"
kill $BUSY 2>/dev/null
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
