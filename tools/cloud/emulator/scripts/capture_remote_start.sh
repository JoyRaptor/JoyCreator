# Remote's slow start (12-23): how long from the tap on Record in a browser to a picture, on the app's own server and
# recorder, and what the page says meanwhile. The camera's own time is counted apart (from the phone's log), because an
# emulator's camera is not a phone's. Three takes, then somebody who joins in the middle, then the take's file itself.
# On an app from before 12-23 the words and the times FAIL (5.6 s after the camera; now 1 to 2 s on an emulator, whose
# camera gives five pictures a second). Named capture_* so the emulated camera is on.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb forward tcp:18080 tcp:8080 >/dev/null
tap_text "Turn Remote on" >/dev/null 2>&1; settle 10
dump card_code >/dev/null 2>&1
CODE=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    m = re.fullmatch(r'(\d{3}) (\d{3})', n.get('text', ''))
    if m:
        print(m.group(1) + m.group(2)); break
PY
)
[ -n "$CODE" ] && say "PASS the pairing code was read off the card" || say "FAIL no pairing code on the card"
pip install --quiet playwright >/dev/null 2>&1 || echo "pip install playwright failed"
cat > /tmp/start.py <<'PY'
import re, subprocess, sys, time
from playwright.sync_api import sync_playwright
base, code, out = sys.argv[1:4]
def adb(*a): return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout
def film_began(after):
    """When the recorder gave its file the first samples, on the phone's clock."""
    for line in adb("logcat", "-d", "-v", "epoch", "-s", "FragmentedMp4MuxerWrap").splitlines():
        m = re.match(r"\s*(\d+\.\d+)", line)
        if m and float(m.group(1)) > after and "Muxer initialized" in line: return float(m.group(1))
def phone_ahead():
    a = time.time(); t = float(adb("date", "+%s.%N")); return t - (a + time.time()) / 2
def say(ok, what): print(("PASS " if ok else "FAIL ") + what, flush=True)
LOOK = """() => { const v = document.getElementById('video'), w = document.getElementById('wait');
  const holes = []; for (let i = 1; i < v.buffered.length; i++) holes.push([v.buffered.end(i - 1), v.buffered.start(i)]);
  return {src: v.currentSrc, holes, pic: v.readyState >= 2 && v.videoWidth > 0, t: v.currentTime, words: w && !w.hidden ? w.textContent : '',
    band: document.getElementById('band').innerText, frames: v.getVideoPlaybackQuality().totalVideoFrames}; }"""
def watch(pg, t0, seconds=40, before=None):
    """`before` is the last take's film, which still shows for a moment."""
    got = {}
    while time.time() - t0 < seconds and "runs" not in got:
        s = pg.evaluate(LOOK); now = time.time() - t0
        if s["src"] == before: s["pic"] = False
        if s["words"] and "words" not in got: got["words"] = (now, s["words"])
        if "REC" in s["band"] and "rec" not in got: got["rec"] = now
        if s["pic"] and "shows" not in got: got["shows"] = now; got["after"] = s["words"]
        if s["pic"] and s["t"] > 0.1: got["runs"] = now
        time.sleep(0.05)
    return got
def sign_in(b):
    pg = b.new_context(viewport={"width": 390, "height": 844}).new_page()
    pg.goto(base + "/"); pg.wait_for_selector("#logininput", state="visible"); pg.wait_for_timeout(1500)
    pg.fill("#logininput", code); pg.press("#logininput", "Enter")
    return pg
with sync_playwright() as p:
    b = p.chromium.launch(channel="chrome", headless=True)
    pg = sign_in(b); pg.wait_for_timeout(3000)
    for n in (1, 2, 3):
        ahead = phone_ahead(); before = pg.evaluate(LOOK)["src"] or None; t0 = time.time()
        pg.click("#rec")
        if n == 1:
            pg.wait_for_timeout(400); pg.screenshot(path=out + "/page_starting.png")
        g = watch(pg, t0, before=before)
        began = film_began(t0 + ahead); film = began - ahead - t0 if began else None
        print(f"INFO take {n}: words {g.get('words')}, REC {g.get('rec')}, film began {film}, shows {g.get('shows')}, runs {g.get('runs')}")
        say(g.get("words", (9, ""))[1] == "Starting the camera", f"take {n}: the page says Starting the camera")
        say("shows" in g and film is not None and g["shows"] - film < 3, f"take {n}: the picture shows within 3 s of the camera's first film" + (f" ({g['shows'] - film:.1f} s)" if "shows" in g and film is not None else ""))
        say("runs" in g and film is not None and g["runs"] - film < 4.5, f"take {n}: and runs within 4.5 s of it" + (f" ({g['runs'] - film:.1f} s)" if "runs" in g and film is not None else ""))
        a = pg.evaluate(LOOK); pg.wait_for_timeout(8000); z = pg.evaluate(LOOK)
        say(z["t"] - a["t"] > 6.5, f"take {n}: it goes on without stops ({z['t'] - a['t']:.1f} s of film in 8 s, {z['frames'] - a['frames']} pictures, holes {z['holes']})")
        say(z["words"] == "", f"take {n}: the words are gone")
        if n == 3:
            pg.screenshot(path=out + "/page_live.png")
            late = sign_in(b); g = watch(late, time.time())
            say(g.get("shows", 99) < 2.5, f"somebody who joins in the middle sees the camera at once ({g.get('shows', 99):.1f} s after the code)")
            pg.wait_for_timeout(3000)
        pg.click("#rec"); pg.wait_for_timeout(500); pg.click("#stop"); pg.wait_for_timeout(7000)
    b.close()
PY
python3 /tmp/start.py "http://127.0.0.1:18080" "$CODE" "$OUT" > "$OUT/start_run.txt" 2>&1 || say "FAIL the browser run could not complete (start_run.txt)"
grep -E '^(PASS|FAIL|INFO)' "$OUT/start_run.txt" | tee -a "$OUT/result.txt"

# The takes on the phone are written as before: they play from end to end, picture and sound.
adb shell "find /sdcard/ -name '*.mp4' 2>/dev/null" | tr -d '\r' > "$OUT/takes.txt"
adb shell "run-as $PKG find . -name '*.mp4' 2>/dev/null" | tr -d '\r' > "$OUT/takes_inside.txt"
n=0
check_take() {
    n=$((n + 1))
    if ! command -v ffprobe >/dev/null; then sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; fi
    ffmpeg -v error -i "$1" -f null - > "$OUT/take_$n.all" 2>&1
    # The recorder's times come from a clock and are uneven; ffmpeg remarks on that. It is not damage.
    grep -v 'non monotonically increasing dts\|Last message repeated' "$OUT/take_$n.all" > "$OUT/take_$n.err"
    ls -l "$1" | awk '{print "INFO take file size " $5}' | tee -a "$OUT/result.txt"
    kinds=$(ffprobe -v error -show_entries stream=codec_type -of csv=p=0 "$1" | sort | tr '\n' ' ')
    if [ ! -s "$OUT/take_$n.err" ] && [ "$kinds" = "audio video " ]; then say "PASS take file $n plays through, with $kinds"; else say "FAIL take file $n ($kinds; take_$n.err)"; fi
    # The sound reaches as far as the pictures, at both ends (CAP-oldsound: a slow picture used to cost sound).
    ends=$(for k in v a; do ffprobe -v error -select_streams $k:0 -show_entries packet=pts_time -of csv=p=0 "$1" 2>/dev/null | tr -d ',' | grep -E '^-?[0-9.]+$' | sort -n | sed -n '1p;$p'; done | tr '\n' ' ')
    if echo "$ends" | awk 'NF == 4 { a = $3 - $1; b = $4 - $2; if (a < 0) a = -a; if (b < 0) b = -b; if (a <= 1 && b <= 1) ok = 1 } END { exit !ok }'; then
        say "PASS take file $n: sound and pictures begin and end together (pictures, then sound, from and to: $ends)"
    else say "FAIL take file $n: sound and pictures part (pictures, then sound, from and to: $ends)"; fi
}
while read -r f; do [ -n "$f" ] && adb pull "$f" "/tmp/take.mp4" >/dev/null 2>&1 < /dev/null && check_take /tmp/take.mp4 < /dev/null; done < "$OUT/takes.txt"
while read -r f; do [ -n "$f" ] && adb exec-out "run-as $PKG cat '$f'" > /tmp/take.mp4 < /dev/null && check_take /tmp/take.mp4 < /dev/null; done < "$OUT/takes_inside.txt"
[ "$n" -ge 3 ] && say "PASS three takes are on the phone ($n files)" || say "FAIL only $n take files on the phone"
adb logcat -d -b crash 2>/dev/null | grep -q "$PKG" && say "FAIL a crash" || say "PASS no crash"
adb logcat -d -s RemoteStreamManager:V 2>/dev/null | tail -20 > "$OUT/remote_log.txt"
! grep -q "Cutting the film for browsers stopped\|cannot be cut short" "$OUT/remote_log.txt" && say "PASS the film was cut for browsers without a fault" || say "FAIL cutting the film stopped (remote_log.txt)"
