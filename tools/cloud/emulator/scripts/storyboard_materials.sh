# limit: 2400
# FLD-d3 Story Board in real materials (owner 12-25, picks 12-29): pictures of the real app for the eye, and numbers.
# A board of nine cards (our own drawn stand-in photos, two notes), upright, with three across, on its side, with the
# largest letters, right to left, empty, and with the house cards (which must look as before); then a board of 300
# cards scrolled end to end with the frame times read from the phone (dumpsys gfxinfo).
# Lines "CHECK ...: PASS|FAIL"; INFO lines are numbers. Boards are written straight into the throwaway emulator's folder.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
B="$F/.joycreator/boards"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
REPO="$HERE_LIB/../../.."
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS"; else echo "CHECK $1: FAIL ${3:-}"; fi; }
yes_if() { "$@" >/dev/null 2>&1 && echo yes; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }
stands() {
    local n; n=$(crashes)
    verdict "$1: the app stands" "$([ "$n" = 0 ] && echo yes)" "($n crashes)"
    [ "$n" = 0 ] || { adb logcat -d -b crash | grep -v '^$' | tail -60 >> "$OUT/crashes.txt"; adb logcat -d -b crash | grep -m6 -E "FATAL|Exception|at com.fadcam"; adb logcat -b crash -c; }
}
wait_shown() { local i; for i in $(seq 1 60); do adb logcat -d -s StoryBoard:I | grep -q "shown " && return 0; sleep 1; done; echo "never shown"; return 1; }
# open_board <id> [three] [house]: a fresh app on that board, with the person's two settings as given
open_board() {
    adb shell am force-stop "$PKG"
    printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <string name="last_board">%s</string>\n    <boolean name="three_across" value="%s" />\n    <boolean name="house_cards" value="%s" />\n</map>\n' "$1" "${2:-false}" "${3:-false}" > /tmp/sb.xml
    adb push /tmp/sb.xml "/data/data/$PKG/shared_prefs/story_board.xml" >/dev/null
    adb shell chown "$APPUID:$APPUID" "/data/data/$PKG/shared_prefs/story_board.xml"
    adb shell chmod 660 "/data/data/$PKG/shared_prefs/story_board.xml"
    adb logcat -c
    adb shell am start -n "$DOOR" -e room storyboard >/dev/null
    wait_shown; settle 6      # the materials are made on a worker the first time: the pictures wait for them
}
only() { adb shell "rm -f $B/*"; adb push "/tmp/sbm/boards/$1.board.json" "$B/" >/dev/null; }
size() { adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1; }
frames() {   # frames <what>: the frame times since the last reset, and where the last 120 frames spent their time
    adb shell dumpsys gfxinfo "$PKG" framestats > "$OUT/gfx_$1.txt"
    python3 - "$OUT/gfx_$1.txt" "$1" <<'PY'
import sys
rows = []
for l in open(sys.argv[1], encoding="utf-8", errors="replace"):
    p = l.strip().rstrip(",").split(",")
    if len(p) >= 14 and p[0] == "0" and all(x.strip().lstrip("-").isdigit() for x in p[:14]):
        rows.append([int(x) for x in p[:14]])
def med(v): v = sorted(v); return v[len(v) // 2] / 1e6 if v else -1
# 0 Flags 1 IntendedVsync 6 AnimationStart 7 PerformTraversalsStart 8 DrawStart 9 SyncQueued 10 SyncStart 11 IssueDrawCommandsStart 12 SwapBuffers 13 FrameCompleted
if rows:
    print("INFO %s, the middle frame of the last %d: layout and binding %.0f ms, recording the drawing %.0f ms, handing over (pictures to the chip) %.0f ms, painting %.0f ms, showing %.0f ms" % (
        sys.argv[2], len(rows), med([r[8] - r[6] for r in rows]), med([r[9] - r[8] for r in rows]), med([r[11] - r[10] for r in rows]),
        med([r[12] - r[11] for r in rows]), med([r[13] - r[12] for r in rows])))
PY
    grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Slow UI thread|Number Slow bitmap uploads|Number Slow issue draw commands|Number Missed Vsync" "$OUT/gfx_$1.txt" | sed "s/^/INFO $1: /"
}

adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || { echo "CHECK a folder is chosen: FAIL"; exit 1; }
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
adb shell am force-stop "$PKG"
adb logcat -G 8M; adb logcat -b crash -c
WH=$(size); W=${WH%x*}; H=${WH#*x}; echo "INFO screen $WH, density $(adb shell wm density | tr -d '\r' | grep -o '[0-9]*' | tail -1), profile ${EMU_PROFILE:-?}"

# ── the pictures and the boards ──────────────────────────────────────────────
mkdir -p /tmp/sbm/pics/Many /tmp/sbm/boards
cp "$REPO"/.claude/artifacts/FLD-storyboard-materials/*.jpg /tmp/sbm/pics/ || echo "CHECK the stand-in photos are in the checkout: FAIL"
# two of the cards are films, so that a card shows its length (4:12, 1:48): the stand-in picture held still
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
ffmpeg -loglevel error -loop 1 -i /tmp/sbm/pics/park.jpg -t 252 -r 2 -vf scale=640:-2 -c:v libx264 -pix_fmt yuv420p "/tmp/sbm/pics/Camera 2026-12-06 10.12.mp4" || echo "INFO no film made (park)"
ffmpeg -loglevel error -loop 1 -i /tmp/sbm/pics/race.jpg -t 108 -r 2 -vf scale=640:-2 -c:v libx264 -pix_fmt yuv420p "/tmp/sbm/pics/Front camera 2026-12-06 11.02.mp4" || echo "INFO no film made (race)"
python3 - <<'PY'
import colorsys, hashlib, json, os, struct, zlib
P = "/tmp/sbm/pics/"
def film(src, name):
    return name + ".mp4" if os.path.exists(P + name + ".mp4") else named(src, name)
def fp(path):
    b = open(P + path, "rb").read()
    return "v1:%d:%s" % (len(b), hashlib.sha256(b).hexdigest()[:24])
def png(path, rgb, w=480, h=360):
    raw = (b"\0" + bytes(rgb) * w) * h
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    open(P + path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))
    return fp(path)
def named(src, name):
    os.rename(P + src + ".jpg", P + name + ".jpg")
    return name + ".jpg"
def f(n, rel, **k): return dict(id="c%d" % n, kind="file", rel=rel, fingerprint=fp(rel), **k)
def note(n, words, **k): return dict(id="c%d" % n, kind="note", note=words, **k)
def board(i, name, created, cards):
    json.dump(dict(format="joy-storyboard", version=1, id=i, name=name, created=created, next=len(cards) + 1, cards=cards),
              open("/tmp/sbm/boards/%s.board.json" % i, "w", encoding="utf-8"), ensure_ascii=False)
door, park, dog = named("door", "Back door at night"), film("park", "Camera 2026-12-06 10.12"), named("dog", "Photo 2026-12-06 10.31")
race, draw, car, cake = film("race", "Front camera 2026-12-06 11.02"), named("draw", "Title card"), named("car", "Driveway in the morning"), named("cake", "Photo 2026-12-06 16.20")
day = [f(1, door, tags=["opening"]), f(2, park, tags=["park"]), note(3, "Music comes in here"), f(4, dog, tags=["park"]),
       f(5, race, tags=["race"]), note(6, "Slow it down at the finish!"), f(7, draw, tags=["ending"]), f(8, car, tags=["opening"]), f(9, cake, tags=["ending"])]
board("day", "Saturday at the park", 1000, day)
board("bare", "A new story", 1500, [])
tiles = [png("Many/tile %d.png" % i, tuple(int(v * 255) for v in colorsys.hsv_to_rgb(i / 30, .55, .78))) for i in range(1, 31)]
photos = [door, park, dog, race, draw, car, cake]
many = []
for i in range(1, 301):
    if i % 5 == 3: many.append(note(i, ["Music comes in here", "Cut to the dog", "Slow it down", "Hold this one longer", "Title goes here"][i // 5 % 5], tags=["row %d" % (i % 7)]))
    elif i % 4 == 0: many.append(f(i, photos[i // 4 % 7], tags=["row %d" % (i % 7)]))
    else: many.append(f(i, "Many/tile %d.png" % (i % 30 + 1), tags=["row %d" % (i % 7)]))
board("many", "Three hundred", 3000, many)
arabic, long1 = "تسجيل العيد في بيت الجدة مع كل الأطفال", "Donaudampfschifffahrtsgesellschaftskapitaensmuetzenabzeichen"
os.link(P + cake, P + arabic + ".jpg"); os.link(P + dog, P + long1 + ".jpg")
board("names", "The very long name of a board about Donaudampfschifffahrt", 4000, [
    f(1, arabic + ".jpg", tags=["عائلة"]), f(2, long1 + ".jpg", tags=["park", "two"]),
    note(3, "הערה ארוכה על המוזיקה שנכנסת כאן, ואז שקט"), note(4, "Music comes in here"), f(5, dog, tags=["opening"]), f(6, race, tags=["race"]), note(7, "")])
PY
adb push /tmp/sbm/pics/. "$F/" >/dev/null
adb shell mkdir -p "$B"
echo "INFO pictures on the phone: $(adb shell ls "$F" | wc -l), tiles $(adb shell ls "$F/Many" | wc -l)"

# ── 1. the board, upright ────────────────────────────────────────────────────
echo "--- 1 upright"
only day; open_board day; settle 6; dump day; shot day_upright
verdict "the board opens with its 9 cards" "$(adb logcat -d -s StoryBoard:I | grep -q "9 cards" && echo yes)"
verdict "cards numbered in story order" "$(has "1. Back door" && has "2. Camera" && has "3. Note: Music comes in here" && echo yes)"
verdict "story strip shows" "$(yes_if has "STORY ORDER")"
for d in "Search this board" "Send to Studio" "Joybot"; do verdict "top bar has $d" "$(yes_if has "$d")"; done
python3 - "$HERE_LIB" "$W" <<'PY'
import sys
sys.path.insert(0, sys.argv[1])
import uia
ns = uia.nodes("/tmp/ui.xml"); W = int(sys.argv[2])
row = [n for n in ns if n["desc"].startswith(("1. ", "2. ", "3. "))]
tops = sorted(set(n["b"][1] // 40 for n in row))
across = len([n for n in row if abs(n["b"][1] - row[0]["b"][1]) < 60]) if row else 0
print("INFO cards across:", across, "of", [(n["desc"][:12], n["b"]) for n in row])
print("CHECK two cards across upright (three or more only where there is room): " + ("PASS" if (across == 2 and W < 1300) or (across >= 3 and W >= 1300) else "FAIL"))
PY
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 3 / 10)) 500; settle 3; shot day_upright_scrolled
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; settle 3; shot day_upright_end
# the one short shake of Send to Studio when the board seems done (its own commit; the rule is StoryBoardNudge)
shakes() { adb logcat -d -s StoryBoard:I | grep -c "send button shakes"; }
verdict "Send to Studio shakes once at the board's end" "$([ "$(shakes)" = 1 ] && echo yes)" "($(shakes) times)"
swipe $((W / 2)) $((H * 3 / 10)) $((W / 2)) $((H * 6 / 10)) 400; settle 2
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; settle 3
verdict "and not again for the same board" "$([ "$(shakes)" = 1 ] && echo yes)" "($(shakes) times)"
# the film: a tap on a frame brings its card
dump; tap_text "Story order 7" >/dev/null 2>&1; settle 3; dump; shot day_after_strip_tap
verdict "a tap on the film's frame 7 brings card 7" "$(yes_if has "7. Title card")"
# a card held is lifted off the board
dump; set -- $(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "7. Title card")
if [ -n "${1:-}" ]; then adb shell input motionevent DOWN $1 $2; sleep 1.3; adb shell input motionevent MOVE $(( $1 + 40 )) $(( $2 - 60 )); sleep .6; shot day_card_held; adb shell input motionevent UP $(( $1 + 40 )) $(( $2 - 60 )); settle 3; fi
stands "upright"

# ── 2. three across ──────────────────────────────────────────────────────────
echo "--- 2 three across"
open_board day; dump; tap_text "=Saturday at the park" >/dev/null 2>&1; settle 3; dump; shot boards_sheet
verdict "the title's sheet offers three across" "$(yes_if has "Show three cards across")"
tap_text "Show three cards across" >/dev/null 2>&1; settle 5; dump three; shot day_three_across
python3 - "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[1])
import uia
ns = uia.nodes("/tmp/ui.xml")
row = [n for n in ns if n["desc"].startswith(("1. ", "2. ", "3. ", "4. "))]
across = len([n for n in row if abs(n["b"][1] - row[0]["b"][1]) < 60]) if row else 0
print("INFO cards across after the setting:", across)
print("CHECK the setting shows three (or more) across: " + ("PASS" if across >= 3 else "FAIL"))
PY
verdict "the setting is kept" "$(adb shell cat "/data/data/$PKG/shared_prefs/story_board.xml" | grep -q 'three_across" value="true"' && echo yes)"
stands "three across"

# ── 3. on its side ───────────────────────────────────────────────────────────
echo "--- 3 sideways"
open_board day
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 8
shot day_sideways; dump side
verdict "sideways: the cards are still there" "$(yes_if has "1. Back door")"
swipe $((H / 2)) $((W * 6 / 10)) $((H / 2)) $((W * 2 / 10)) 500; settle 3; shot day_sideways_scrolled
adb shell settings put system user_rotation 0; settle 8
stands "sideways"

# ── 4. the largest letters ───────────────────────────────────────────────────
echo "--- 4 largest letters"
adb shell settings put system font_scale 2.0; settle 3
open_board day; shot day_largest_letters
only names; open_board names; shot names_largest_letters; dump names_large
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 2 / 10)) 500; settle 3; shot names_largest_letters_scrolled
adb shell settings put system font_scale 1.3; settle 3
open_board names; shot names_letters_1_3
adb shell settings put system font_scale 1.0; settle 3
open_board names; shot names_upright
stands "largest letters"

# (right to left is step 10, last: the phone has to be started again in Arabic for it)

# ── 6. nothing pinned yet; the house cards ───────────────────────────────────
echo "--- 6 empty, house cards"
only bare; open_board bare; shot bare_board; dump bare
verdict "an empty board says how to pin" "$(yes_if has "Nothing on this board yet")"
only day; open_board day false true; shot day_house_cards; dump house
verdict "the house cards still show the board" "$(has "1. Back door" && has "STORY ORDER" && echo yes)"
stands "empty, house cards"

# ── 7. reduced motion ────────────────────────────────────────────────────────
echo "--- 7 reduced motion"
adb shell settings put global animator_duration_scale 0; adb shell settings put global transition_animation_scale 0; settle 2
open_board day; shot day_reduced_motion
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 1 / 10)) 400; settle 3
verdict "reduced motion: Send to Studio does not shake" "$([ "$(shakes)" = 0 ] && echo yes)" "($(shakes) times)"
swipe $((W / 2)) $((H * 3 / 10)) $((W / 2)) $((H * 9 / 10)) 300; swipe $((W / 2)) $((H * 3 / 10)) $((W / 2)) $((H * 9 / 10)) 300; settle 2
verdict "reduced motion: the board is there" "$(dump; yes_if has "1. Back door")"
adb shell settings put global animator_duration_scale 1; adb shell settings put global transition_animation_scale 1
stands "reduced motion"

# ── 8. 300 cards: the frame times ────────────────────────────────────────────
echo "--- 8 three hundred cards"
only many; open_board many; settle 8
shot many_top
adb shell dumpsys meminfo "$PKG" > "$OUT/meminfo_300.txt"
echo "INFO 300 cards: $(grep -o " Views: *[0-9]*" "$OUT/meminfo_300.txt" | head -1), $(grep -m1 "TOTAL" "$OUT/meminfo_300.txt" | tr -s ' ')"
# warm: once down a little and back, so that making the materials is not counted as scrolling
for k in 1 2 3; do swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 3 / 10)) 300; done; settle 2
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
END=""
for r in $(seq 1 40); do
    for k in 1 2 3 4 5; do swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 2 / 10)) 220; done
    if [ $((r % 4)) = 0 ]; then dump; if has "300. "; then END=yes; break; fi; if has "Take off the board"; then key 4; settle 1; fi; fi
    [ "$r" = 6 ] && shot many_middle
done
frames scroll_300
python3 - "$OUT/gfx_scroll_300.txt" <<'PY'
import re, sys
t = open(sys.argv[1], encoding="utf-8", errors="replace").read()
def num(label):
    m = re.search(label + r":\s*(\d+)", t)
    return int(m.group(1)) if m else -1
total, janky, p50, p90, p95, p99 = num("Total frames rendered"), num("Janky frames"), num("50th percentile"), num("90th percentile"), num("95th percentile"), num("99th percentile")
print("INFO 300 cards scrolled: %d frames, %d janky (%.1f%%), 50th %d ms, 90th %d ms, 95th %d ms, 99th %d ms" % (total, janky, 100.0 * janky / max(1, total), p50, p90, p95, p99))
# The emulator draws without a real graphics chip, so the bar is the one the board had before the materials on the same machine
# (see the report): half the frames within one 60 Hz frame, nine in ten within two.
print("CHECK 300 cards: enough frames were measured: " + ("PASS" if total >= 300 else "FAIL"))
print("CHECK 300 cards: half the frames within 16 ms: " + ("PASS" if 0 <= p50 <= 16 else "FAIL (%d ms)" % p50))
print("CHECK 300 cards: nine frames in ten within 32 ms: " + ("PASS" if 0 <= p90 <= 32 else "FAIL (%d ms)" % p90))
PY
shot many_end
verdict "the last of 300 is reached" "$([ "$END" = yes ] && echo yes)"
adb shell dumpsys meminfo "$PKG" > "$OUT/meminfo_300_end.txt"
echo "INFO 300 cards after the scroll: $(grep -o " Views: *[0-9]*" "$OUT/meminfo_300_end.txt" | head -1), $(grep -m1 "TOTAL" "$OUT/meminfo_300_end.txt" | tr -s ' ')"
adb logcat -d -s StoryBoard:I | grep "materials:" | sed 's/^/INFO /' | tail -5
# the film, scrolled along
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
for k in 1 2 3 4 5 6 7 8; do swipe $((W * 8 / 10)) $((H * 87 / 100)) $((W * 1 / 10)) $((H * 87 / 100)) 250; done; settle 2
frames film_300; shot many_film_scrolled
stands "300 cards"

# ── 9. the same 300 cards as the house cards (the look before the materials): the fair comparison on this machine ──
echo "--- 9 three hundred house cards"
open_board many false true; settle 8
for k in 1 2 3; do swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 3 / 10)) 300; done; settle 2
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
for r in $(seq 1 40); do
    for k in 1 2 3 4 5; do swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 2 / 10)) 220; done
    if [ $((r % 4)) = 0 ]; then dump; if has "300. "; then break; fi; if has "Take off the board"; then key 4; settle 1; fi; fi
done
frames house_300
python3 - "$OUT/gfx_scroll_300.txt" "$OUT/gfx_house_300.txt" <<'PY'
import re, sys
def read(p):
    t = open(p, encoding="utf-8", errors="replace").read()
    n = lambda label: int((re.search(label + r":\s*(\d+)", t) or [0, -1])[1])
    return n("Total frames rendered"), n("50th percentile"), n("90th percentile"), n("95th percentile"), n("99th percentile")
m, h = read(sys.argv[1]), read(sys.argv[2])
print("INFO house cards scrolled: %d frames, 50th %d ms, 90th %d ms, 95th %d ms, 99th %d ms" % h)
print("INFO materials against house cards: 50th %.2f times, 90th %.2f times" % (m[1] / max(1, h[1]), m[2] / max(1, h[2])))
print("CHECK the materials cost at most 1.5 times the house cards (half the frames): " + ("PASS" if m[1] <= 1.5 * h[1] else "FAIL (%d ms against %d ms)" % (m[1], h[1])))
print("CHECK the materials cost at most 1.5 times the house cards (nine frames in ten): " + ("PASS" if m[2] <= 1.5 * h[2] else "FAIL (%d ms against %d ms)" % (m[2], h[2])))
PY
shot many_house_end
stands "300 house cards"

# ── 10. right to left, for real: the phone in Arabic (the framework is started again; last, nothing is put back) ──
echo "--- 10 right to left"
only day
adb shell am force-stop "$PKG"
adb shell "settings put system system_locales ar-MA; setprop persist.sys.locale ar-MA; setprop debug.force_rtl 1; settings put global debug.force_rtl 1; setprop sys.boot_completed 0; stop; start"
for i in $(seq 1 60); do
    [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell service check package | grep -q ': found' && break
    sleep 3
done
sleep 15; adb shell wm dismiss-keyguard || true; adb shell input keyevent 82 || true; sleep 3
echo "INFO language now: $(adb shell getprop persist.sys.locale | tr -d '\r')"
open_board day; settle 4; shot day_arabic_phone; dump arabic
python3 - "$HERE_LIB" "$W" <<'PY'
import sys
sys.path.insert(0, sys.argv[1])
import uia
ns = uia.nodes("/tmp/ui.xml"); W = int(sys.argv[2])
one = [n for n in ns if "Back door" in n["desc"]]
print("INFO Arabic phone: card 1 at", [n["b"] for n in one])
print("CHECK right to left: card 1 is on the right: " + ("PASS" if one and one[0]["b"][0] > W // 3 else "FAIL"))
PY
swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 3 / 10)) 500; settle 3; shot day_arabic_phone_scrolled
stands "right to left"
echo "script done"
