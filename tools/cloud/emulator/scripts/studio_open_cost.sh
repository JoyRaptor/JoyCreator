# STU-1r follow-up (12-22): what one opening of Studio does on the main thread. A plain film must not start the browser engine
# (the AI slide's WebView sat in the layout and did, in every project); a film with an AI slide must still show it.
# The ms of each step come from the app (tag OpeningClock); the emulator's are only for comparing two builds, not a phone's.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_oB 20 440 || { say "FAIL no test film"; finish; }
make_project rows_open "$MEDIA/TEST_oB.mp4" "" || { say "FAIL the door made no project"; finish; }
clock() { adb logcat -d -s OpeningClock:I | grep -oE "opening ms: .*" | tail -1; }
web() { adb logcat -d | grep -cE "WebViewFactory: Loading|cr_LibraryLoader: Successfully"; }
for n in 1 2 3; do
    adb logcat -c; open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
    settle 3; say "INFO plain film, opening $n: $(clock)"
done
W=$(web); shot plain
check "a plain film opens without the browser engine ($W lines)" "$([ "$W" = 0 ] && echo 1)"

pj > "$OUT/0_made.json"
cat > /tmp/TEST_slide.html <<'HTML'
<!DOCTYPE html><html><head><meta charset="utf-8"><script src="gsap.min.js"></script><script src="faditor_runtime.js"></script>
<style>body{margin:0}#stage{width:1280px;height:720px;background:#ff8000}#b{width:200px;height:200px;background:#fff}</style></head>
<body><div id="stage"><div id="b"></div></div><script>
var t=gsap.timeline({paused:true});t.to("#b",{x:900,duration:20,ease:"none"});Faditor.register(t,20000);</script></body></html>
HTML
adb push /tmp/TEST_slide.html /data/local/tmp/TEST_slide.html >/dev/null
adb shell "run-as $PKG mkdir -p $PROJ/$PID/slides; run-as $PKG cp /data/local/tmp/TEST_slide.html $PROJ/$PID/slides/TEST_slide.html"
HOMEDIR=$(adb shell "run-as $PKG pwd" | tr -d '\r')
python3 - "$OUT/0_made.json" "$OUT/1_set.json" "file://$HOMEDIR/${PROJ#./}/$PID/slides/TEST_slide.html" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1]))
p["timeline"]["clips"][0]["generatedSource"] = dict(kind="slide", mode="animated", htmlUri=sys.argv[3], contentHash="TEST",
                                                    authoredDurationMs=20000, width=1280, height=720)
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
adb logcat -c; open_project || { say "FAIL no timeline with the slide"; shot no_slide_timeline; finish; }
settle 12; say "INFO with a slide: $(clock)"
box() {    # box: where the white square's left edge is in the slide, 0-1; none when the slide is not the picture
    python3 - "$(ls "$OUT"/*.png | sort | tail -1)" "$PX0" "$PY0" "$PX1" "$PY1" <<'PY'
import subprocess, sys
f, x0, y0, x1, y1 = sys.argv[1], *map(int, sys.argv[2:])
w, h = x1 - x0, y1 - y0
b = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-vf", "crop=%d:%d:%d:%d,scale=128:72" % (w, h, x0, y0), "-f", "rawvideo",
                    "-pix_fmt", "rgb24", "-"], capture_output=True).stdout
px = lambda x, y: b[(y * 128 + x) * 3:(y * 128 + x) * 3 + 3]
orange = sum(1 for x in range(4, 124) for y in range(26, 68) if px(x, y)[0] > 220 and 90 < px(x, y)[1] < 170 and px(x, y)[2] < 60)
white = [x for x in range(128) if min(px(x, 10)) > 220]
print("%.2f" % (white[0] / 128) if orange > 4500 and white else "none")
PY
}
shot slide_start; picture_box
A=$(box)
check "the AI slide is the picture (square at $A)" "$([ "$A" != none ] && echo 1)"
seek 50; settle 4; shot slide_middle; B=$(box)
check "the slide follows the playhead (square $A -> $B)" "$([ "$B" != none ] && python3 -c "print(1 if $B - ${A/none/9} > 0.2 else 0)")"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_open'" >/dev/null; settle 3
finish
