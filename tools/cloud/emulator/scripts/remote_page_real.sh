# REM-pass (12-10): the Remote page against the REAL server (the app's own RemoteHttpServer on the emulator, reached through adb forward),
# not the stand-in: the pairing code signs in, a password is set from Joybot's panel, then "Use password instead" signs in with it.
# Steps: turn Remote on from the phone card's ring, read the pairing code off the card, forward the port, then
#   A. curl: the page is served, /auth/check says no password yet, the code signs in, a wrong code is refused,
#      a browser may not touch /trust/set (the phone decides), the password is set, the code still works, the password works,
#      a wrong password is refused.
#   B. a real browser (Playwright on the runner's Chrome): sign in with the code, open Joybot's panel, set a password,
#      sign in again through "Use password instead".
# Prints PASS/FAIL lines to result.txt. Needs the runner to reach python3 and (for B) pip; if B cannot start, FAIL says so.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
tap_text "Turn Remote on" >/dev/null 2>&1; settle 10
shot card_on
dump card_on
CODE=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    m = re.fullmatch(r'(\d{3}) (\d{3})', n.get('text', ''))
    if m:
        print(m.group(1) + m.group(2)); break
PY
)
echo "code read: ${CODE:+yes (6 digits)}"
[ -n "$CODE" ] && say "PASS the pairing code was read off the phone card" || say "FAIL no pairing code on the card (card_on.png)"
adb forward tcp:18080 tcp:8080 >/dev/null
BASE=http://127.0.0.1:18080
J="$OUT/jar.txt"; : > "$J"
code_of() { curl -s -o "$OUT/last.txt" -w '%{http_code}' "$@"; }

# A1. curl against the real server (before any password)
c=$(code_of "$BASE/"); [ "$c" = 200 ] && grep -q "loginswap" "$OUT/last.txt" && say "PASS the real server serves the new page (has the password link)" || say "FAIL the page ($c)"
curl -s "$BASE/auth/check" > "$OUT/check0.json"
grep -q '"hasPassword":false' "$OUT/check0.json" && say "PASS before any password the server says hasPassword false" || say "FAIL /auth/check: $(cat "$OUT/check0.json")"
c=$(code_of -X POST -H 'Content-Type: application/json' -d '{"password":"000000","mode":"code"}' "$BASE/auth/login"); [ "$c" = 401 ] && say "PASS a wrong code is refused (401)" || say "FAIL wrong code gave $c"
c=$(code_of -c "$J" -X POST -H 'Content-Type: application/json' -d "{\"password\":\"$CODE\",\"mode\":\"code\"}" "$BASE/auth/login"); [ "$c" = 200 ] && say "PASS the pairing code signs in (200)" || say "FAIL the code gave $c"
c=$(code_of -b "$J" -X POST -H 'Content-Type: application/json' -d '{"on":true}' "$BASE/trust/set"); [ "$c" = 403 ] && say "PASS a browser cannot switch Trust (403: the phone decides)" || say "FAIL /trust/set gave $c"
# B. a real browser, driven through the page
pip install --quiet playwright >/dev/null 2>&1 || echo "pip install playwright failed"
cat > /tmp/page.py <<'PY'
import sys
from playwright.sync_api import sync_playwright
base, code, out = sys.argv[1], sys.argv[2], sys.argv[3]
res = []
def ok(name, cond, why=""):
    res.append(("PASS " if cond else "FAIL ") + name + ("" if cond else " (" + why + ")"))
with sync_playwright() as p:
    b = p.chromium.launch(channel="chrome", headless=True)
    pg = b.new_context(viewport={"width": 390, "height": 844}).new_page()
    pg.goto(base + "/"); pg.wait_for_timeout(2500)
    pg.screenshot(path=out + "/page_login_code.png")
    ok("the sign-in page shows (code box)", pg.locator("#logininput").is_visible())
    ok("no password link before a password is set", not pg.locator("#loginswap").is_visible(), "link visible")
    pg.fill("#logininput", code); pg.press("#logininput", "Enter"); pg.wait_for_timeout(3000)
    ok("the code signs the browser in", not pg.locator("#login").is_visible(), "login still showing")
    pg.screenshot(path=out + "/page_signed_in.png")
    pg.click("#joybot"); pg.wait_for_timeout(800)
    ok("Joybot's panel opens", pg.locator("#panel").is_visible())
    pg.fill("#pwnew", "remote-pass-9"); pg.click("#pwsave"); pg.wait_for_timeout(2000)
    note = pg.locator("#pwnote").inner_text()
    ok("the panel saves the password", "Password saved" in note, note)
    pg.screenshot(path=out + "/page_password_saved.png")
    pg.context.clear_cookies(); pg.goto(base + "/"); pg.wait_for_timeout(2500)
    ok("signed out, the 'Use password instead' link shows", pg.locator("#loginswap").is_visible(), "no link")
    pg.screenshot(path=out + "/page_login_with_link.png")
    pg.click("#loginswap"); pg.wait_for_timeout(500)
    ok("the link switches to the password box", pg.locator("#logininput").get_attribute("type") == "password")
    pg.fill("#logininput", "remote-pass-9"); pg.press("#logininput", "Enter"); pg.wait_for_timeout(3000)
    ok("the password signs the browser in", not pg.locator("#login").is_visible(), "login still showing")
    pg.screenshot(path=out + "/page_signed_in_by_password.png")
    b.close()
open(out + "/page_result.txt", "w").write("\n".join(res) + "\n")
print("\n".join(res))
PY
if python3 /tmp/page.py "$BASE" "$CODE" "$OUT" > "$OUT/page_run.txt" 2>&1; then cat "$OUT/page_result.txt" | tee -a "$OUT/result.txt"; else tail -5 "$OUT/page_run.txt"; say "FAIL the browser run could not complete (page_run.txt)"; fi
# A2. back to curl: what the browser run left on the real server
curl -s "$BASE/auth/check" > "$OUT/check1.json"
grep -q '"hasPassword":true' "$OUT/check1.json" && say "PASS after setting it the server says hasPassword true" || say "FAIL /auth/check: $(cat "$OUT/check1.json")"
c=$(code_of -X POST -H 'Content-Type: application/json' -d '{"password":"remote-pass-9","mode":"password"}' "$BASE/auth/login"); [ "$c" = 200 ] && say "PASS the password signs in (200)" || say "FAIL the password gave $c"
c=$(code_of -X POST -H 'Content-Type: application/json' -d '{"password":"nope-nope","mode":"password"}' "$BASE/auth/login"); [ "$c" = 401 ] && say "PASS a wrong password is refused (401)" || say "FAIL wrong password gave $c"
c=$(code_of -X POST -H 'Content-Type: application/json' -d "{\"password\":\"$CODE\",\"mode\":\"code\"}" "$BASE/auth/login"); [ "$c" = 200 ] && say "PASS the pairing code still works after a password is set" || say "FAIL the code gave $c after the password"

if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
