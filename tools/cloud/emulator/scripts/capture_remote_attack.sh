# Remote, attacked (12-22): the app's own server on the emulator, seen as a stranger, a tricked browser and two people at
# once. Named capture_* so the emulated camera is on. PASS/FAIL lines in result.txt.
# Run it on an app from before 12-22 to see the holes (FAIL), then on the fixed one.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
is() { if [ "$2" = "$3" ]; then say "PASS $1"; else say "FAIL $1 (wanted $3, got $2)"; fi; }
for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb forward tcp:18080 tcp:8080 >/dev/null
BASE=http://127.0.0.1:18080
code_of() { curl -s -m 20 -o "$OUT/last.txt" -w '%{http_code}' "$@"; }
JSON='Content-Type: application/json'
is "Remote off: nothing answers at the phone's address" "$(code_of "$BASE/")" 000
tap_text "Turn Remote on" >/dev/null 2>&1; settle 10
shot card_on
read_code() {
    dump card_code >/dev/null 2>&1
    python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    m = re.fullmatch(r'(\d{3}) (\d{3})', n.get('text', ''))
    if m:
        print(m.group(1) + m.group(2)); break
PY
}
CODE=$(read_code)
[ -n "$CODE" ] && say "PASS the pairing code was read off the card" || say "FAIL no pairing code on the card"
# The recorder also runs for the idle picture, so "alive" is not "recording": count the takes it began.
starts() { adb logcat -d -s RecordingService 2>/dev/null | grep -cE "Starting recording"; }
STARTS0=$(starts)
recording() { [ "$(starts)" -gt "$STARTS0" ] && echo yes || echo no; }

# 1. A stranger on the same Wi-Fi: the way in is open, nothing else is.
for u in live.m3u8 init.mp4 seg-1.m4s status camera/list audio/volume; do is "a stranger is refused /$u" "$(code_of "$BASE/$u")" 401; done
for u in recording/toggle torch/toggle camera/switch audio/volume alarm/ring auth/changePassword; do
    is "a stranger is refused POST /$u" "$(code_of -X POST -H "$JSON" -d '{}' "$BASE/$u")" 401
done
settle 3
is "a stranger's tap on record started nothing" "$(recording)" no
is "a huge sign-in is refused" "$(code_of -X POST -H "$JSON" -H 'Content-Length: 900000000' --max-time 10 -d '{}' "$BASE/auth/login")" 413

# 2. Two people at once: two browsers, each with its own way in.
A="$OUT/a.jar"; B="$OUT/b.jar"
in_with() { code_of -c "$1" -X POST -H "$JSON" -d "{\"password\":\"$CODE\",\"mode\":\"code\"}" "$BASE/auth/login"; }
is "the first browser signs in" "$(in_with "$A")" 200
grep -q '"token"' "$OUT/last.txt" && say "FAIL the session key is in the page's reach (login answer)" || say "PASS the session key is only in the cookie"
is "the second browser signs in" "$(in_with "$B")" 200
is "both see the status (first)" "$(code_of -b "$A" "$BASE/status")" 200
is "both see the status (second)" "$(code_of -b "$B" "$BASE/status")" 200

# 3. A web page elsewhere borrowing a signed-in browser.
is "another name for this address is refused (status)" "$(code_of -b "$A" -H 'Host: evil.example' "$BASE/status")" 403
is "another name for this address is refused (stream)" "$(code_of -b "$A" -H 'Host: evil.example' "$BASE/live.m3u8")" 403
is "another site's page cannot press record" "$(code_of -b "$A" -X POST -H 'Origin: http://evil.example' -H "$JSON" -d '{}' "$BASE/recording/toggle")" 403
settle 3
is "and nothing started recording" "$(recording)" no
curl -s -D "$OUT/head.txt" -o /dev/null "$BASE/"
grep -qi '^X-Frame-Options: DENY' "$OUT/head.txt" && say "PASS no other page can wrap this one" || say "FAIL the page can be framed"
grep -qi "^Content-Security-Policy: default-src 'self'" "$OUT/head.txt" && say "PASS the page may load nothing from outside the phone" || say "FAIL no content rules on the page"
curl -s "$BASE/" | grep -q 'https\?://' && say "FAIL the page names an address on the internet" || say "PASS the page needs nothing from the internet"

# 4. A body nobody read must not spoil the next request on the same connection.
two=$(curl -s -o /dev/null -w '%{http_code} ' -b "$A" -X POST -H "$JSON" -d '{}' "$BASE/torch/toggle" --next -s -o /dev/null -w '%{http_code}' -b "$A" "$BASE/status")
is "a button press, then the status, on one connection" "$two" "200 200"

# 5. Both press Start at the same moment: one take, still running.
curl -s -o "$OUT/startA.txt" -b "$A" -X POST -H "$JSON" -d '{"want":"start"}' "$BASE/recording/toggle" &
curl -s -o "$OUT/startB.txt" -b "$B" -X POST -H "$JSON" -d '{"want":"start"}' "$BASE/recording/toggle" &
wait
settle 14
curl -s -b "$A" "$BASE/status" > "$OUT/status_rec.json"
grep -q -E '"isRecording": ?true' "$OUT/status_rec.json" && say "PASS two Starts at once leave one take running" || say "FAIL no take is running after two Starts"
is "and this check sees a take that did start" "$(recording)" yes
code_of -b "$B" -X POST -H "$JSON" -d '{"want":"start"}' "$BASE/recording/toggle" >/dev/null; settle 6
curl -s -b "$A" "$BASE/status" | grep -q -E '"isRecording": ?true' && say "PASS a late Start does not stop the take" || say "FAIL a late Start stopped the take"

# 6. The picture really plays in a real browser, with the internet out of reach. The stream is kept to look at.
mkdir -p "$OUT/stream"
curl -s -b "$A" "$BASE/live.m3u8" > "$OUT/stream/live.m3u8"
for f in $(grep -o 'init[^"]*\|seg-[0-9]*.m4s' "$OUT/stream/live.m3u8" | sort -u); do
  curl -s -b "$A" -o "$OUT/stream/${f%%\?*}" "$BASE/$f"
done
pip install --quiet playwright >/dev/null 2>&1 || echo "pip install playwright failed"
cat > /tmp/live.py <<'PY'
import sys
from playwright.sync_api import sync_playwright
base, code, out = sys.argv[1], sys.argv[2], sys.argv[3]
with sync_playwright() as p:
    b = p.chromium.launch(channel="chrome", headless=True)
    pg = b.new_context(viewport={"width": 390, "height": 844}).new_page()
    outside, noise = [], []
    def guard(route):
        if route.request.url.startswith(base) or route.request.url.startswith(("blob:", "data:")):
            route.continue_()
        else:
            outside.append(route.request.url); route.abort()
    pg.route("**/*", guard)
    pg.on("console", lambda m: noise.append(m.text) if m.type == "error" else None)
    pg.goto(base + "/"); pg.wait_for_timeout(2000)
    pg.fill("#logininput", code); pg.press("#logininput", "Enter")
    look = "(() => { const v = document.getElementById('video'); return [v.currentTime, v.videoWidth, v.readyState]; })()"
    a = [0, 0, 0]
    for _ in range(20):
        pg.wait_for_timeout(1000)
        a = pg.evaluate(look)
        if a[1] and a[2] >= 2: break
    full = "(() => { const v = document.getElementById('video'), r = []; for (let i = 0; i < v.buffered.length; i++) r.push([v.buffered.start(i), v.buffered.end(i)]); return JSON.stringify({t: v.currentTime, ready: v.readyState, paused: v.paused, err: v.error && v.error.message, buffered: r}); })()"
    for _ in range(8):
        print("INFO video " + pg.evaluate(full)); pg.wait_for_timeout(1000)
    z = pg.evaluate(look)
    pg.screenshot(path=out + "/page_live.png")
    print(("PASS" if z[1] > 0 and z[0] - a[0] > 4 else "FAIL") + f" the live picture plays without the internet ({z[1]} wide, moved {z[0]-a[0]:.1f} s in 8 s)")
    print(("PASS" if not outside else "FAIL") + " the page asked nothing of the internet " + str(outside[:3] or ""))
    print("INFO browser errors: " + str(noise[:5]))
    print("INFO note under the picture: " + pg.locator("#band").inner_text())
    pg.click("#sound"); pg.wait_for_timeout(500)
    print(("PASS" if not pg.evaluate("document.getElementById('video').muted") else "FAIL") + " the sound button lets you hear the phone")
    b.close()
PY
python3 /tmp/live.py "$BASE" "$CODE" "$OUT" > "$OUT/live_run.txt" 2>&1 || say "FAIL the browser run could not complete (live_run.txt)"
grep -E '^(PASS|FAIL|INFO)' "$OUT/live_run.txt" | tee -a "$OUT/result.txt"
# Somebody who joins late: the start of the take is long gone from the phone's memory (30 s), so the recorder must be asked
# for a whole picture, and must give it. Two people reading the list for 8 s, then the list and its newest pieces are kept.
settle 25
for i in 1 2 3 4 5 6 7 8; do curl -s -o /dev/null -b "$A" "$BASE/live.m3u8"; curl -s -o /dev/null -b "$B" "$BASE/live.m3u8"; sleep 1; done
mkdir -p "$OUT/late"; curl -s -b "$A" "$BASE/live.m3u8" > "$OUT/late/live.m3u8"
for f in $(grep -o 'init[^"]*\|seg-[0-9]*.m4s' "$OUT/late/live.m3u8" | sort -u); do curl -s -b "$A" -o "$OUT/late/${f%%\?*}" "$BASE/$f"; done
whole=$(grep -c 'JOY-WHOLE' "$OUT/late/live.m3u8"); first=$(grep -o 'SEQUENCE:[0-9]*' "$OUT/late/live.m3u8" | cut -d: -f2)
[ "${first:-0}" -gt 1 ] && [ "$whole" -ge 1 ] && say "PASS a late browser has a whole picture to begin with ($whole of the listed pieces, from piece $first)" || say "FAIL a late browser has nothing to begin with ($whole whole, from piece ${first:-none})"
python3 /tmp/live.py "$BASE" "$CODE" "$OUT" > "$OUT/late_run.txt" 2>&1 || say "FAIL the late browser run could not complete (late_run.txt)"
grep -E '^(PASS|FAIL) the live picture' "$OUT/late_run.txt" | sed 's/^\(PASS\|FAIL\) /\1 late: /' | tee -a "$OUT/result.txt"
code_of -b "$A" -X POST -H "$JSON" -d '{"want":"stop"}' "$BASE/recording/toggle" >/dev/null; settle 8
curl -s -b "$A" "$BASE/status" | grep -q -E '"isRecording": ?false' && say "PASS Stop stops the take" || say "FAIL the take is still running after Stop"
code_of -b "$B" -X POST -H "$JSON" -d '{"want":"stop"}' "$BASE/recording/toggle" >/dev/null; settle 6
curl -s -b "$A" "$BASE/status" | grep -q -E '"isRecording": ?false' && say "PASS a late Stop does not start the camera" || say "FAIL a late Stop started the camera"

# 7. A crowd of idle connections: the phone keeps its head.
PID=$(adb shell pidof "$PKG" | tr -d '\r')
python3 - <<'PY'
import socket, subprocess, sys, time
held = []
for i in range(200):
    try:
        s = socket.create_connection(("127.0.0.1", 18080), 3); s.sendall(b"GET /"); held.append(s)
    except OSError:
        break
time.sleep(2)
open("/tmp/crowd.txt", "w").write(subprocess.run("adb shell ps -T -p $(adb shell pidof com.fadcam.beta | tr -d '\\r') | grep -c 'Remote conn\\|NanoHttpd'", shell=True, capture_output=True, text=True).stdout.strip())
for s in held: s.close()
PY
CROWD=$(cat /tmp/crowd.txt); echo "threads held by the crowd: $CROWD"
[ "${CROWD:-999}" -le 66 ] 2>/dev/null && say "PASS 200 idle connections hold at most 64 places ($CROWD)" || say "FAIL 200 idle connections hold $CROWD places"
settle 8
is "and it still answers afterwards" "$(code_of -b "$A" "$BASE/status")" 200

# 8. Sign-out and New code.
code_of -b "$B" -X POST -H "$JSON" -d '{}' "$BASE/auth/logout" >/dev/null
is "signing one browser out" "$(code_of -b "$B" "$BASE/status")" 401
is "leaves the other in" "$(code_of -b "$A" "$BASE/status")" 200
is "a browser sets a password" "$(code_of -b "$A" -X POST -H "$JSON" -d '{"newPassword":"old-key-123"}' "$BASE/auth/changePassword")" 200
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 5
tap_text "=New code" >/dev/null 2>&1 || tap_text "New code" >/dev/null 2>&1; settle 3
is "New code shuts out the old password" "$(code_of -X POST -H "$JSON" -d '{"password":"old-key-123","mode":"password"}' "$BASE/auth/login")" 401
is "and the old code" "$(code_of -X POST -H "$JSON" -d "{\"password\":\"$CODE\",\"mode\":\"code\"}" "$BASE/auth/login")" 401
is "and every browser" "$(code_of -b "$A" "$BASE/status")" 401

# 9. Trust: the emulator's Wi-Fi has no password, so it must be refused. A browser can never set it.
is "a browser cannot switch Trust" "$(code_of -X POST -H "$JSON" -d '{"on":true}' "$BASE/trust/set")" 403
adb shell cmd wifi status 2>/dev/null | head -5 > "$OUT/wifi.txt"
swipe_up() { adb shell input swipe 500 1500 500 700 300; }
swipe_up; settle 2
tap_text "Trust this Wi-Fi" >/dev/null 2>&1; settle 3
shot trust_open_wifi
dump trust_open_wifi >/dev/null 2>&1
python3 - > /tmp/tick.txt <<'PY'
import xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    if 'Trust this Wi-Fi' in (n.get('text') or '') and n.get('checkable') == 'true':
        print(n.get('checked')); break
PY
is "an open Wi-Fi cannot be trusted (the box stays empty)" "$(cat /tmp/tick.txt)" false
tap_text "Turn Remote off" >/dev/null 2>&1; settle 5
is "Remote off again: nothing answers" "$(code_of "$BASE/")" 000
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
