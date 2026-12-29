# limit: 900
# Story Board scroll speed (FLD-d3): the same 300 cards scrolled end to end in the materials look and as the house
# cards (the look before), with the frame times read from the phone (dumpsys gfxinfo). It prints the same lines on the
# cloud emulator and on a real phone:
#   INFO 300 cards scrolled: ...            the materials
#   INFO house cards scrolled: ...          the look before
#   INFO materials against house cards: 50th N times, 90th N times
# The emulator has no graphics chip (a software renderer fills every pixel), so there the factor is a REPORT, not a
# verdict: a phone must decide. On a real phone the lines are CHECKs.
#
# Two ways to run it:
#  1. from storyboard_materials.sh on the cloud emulator (sourced: that script has made the board "many");
#  2. by itself against a real phone, with nobody watching (bash, adb and python on the PC; ANDROID_SERIAL picks the phone):
#       SB_APK=path/to/app-debug.apk SB_FOLDER=/sdcard/Documents/JoyCreator OUT=./speed-out \
#           bash tools/cloud/emulator/scripts/storyboard_speed.sh
#     SB_APK (optional) is installed over the app that is there (adb install -r: never uninstalled, no data cleared).
#     SB_FOLDER is the folder the app uses on that phone. The script puts one board, "Speed test 300", made of plain
#     colour tiles in SB_FOLDER/SpeedTest, and whatever happens (an error, Ctrl-C) takes both away again and puts the
#     person's Story Board settings back: nothing of the stand-in cards stays in the Library. Nothing else of theirs is
#     opened or changed. The app is stopped and started with am start only; the screen is never turned off and the
#     volume is left alone. The phone must be awake and unlocked.

SPEED_HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SPEED_PY=$(command -v python3 || command -v python)
PKG="${PKG:-com.fadcam.beta}"
SPEED_UIA="${HERE_LIB:-$SPEED_HERE/..}/uia.py"
SPEED_TMP="${TMPDIR:-/tmp}"
SPEED_UI=/tmp/ui.xml      # where the walk's dump() leaves the screen's tree

# what the walk's library gives; by itself the script brings its own
declare -F settle >/dev/null || settle() { sleep "${1:-2}"; }
declare -F swipe >/dev/null || swipe() { adb shell input swipe "$1" "$2" "$3" "$4" "${5:-300}"; }
declare -F key >/dev/null || key() { adb shell input keyevent "$1"; }
declare -F dump >/dev/null || dump() {
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > "$SPEED_UI" 2>/dev/null
}
speed_has() { "$SPEED_PY" "$SPEED_UIA" count "$SPEED_UI" "$1" | grep -qv '^0$'; }
speed_size() { adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1; }

# speed_software: yes on an emulator (no graphics chip: the renderer is software)
speed_software() {
    local hw; hw="$(adb shell getprop ro.hardware | tr -d '\r') $(adb shell getprop ro.kernel.qemu | tr -d '\r') $(adb shell getprop ro.boot.qemu | tr -d '\r')"
    case "$hw" in *ranchu*|*goldfish*|*" 1"*) echo yes;; esac
}

# sb_prefs <board id> <three> <house>: the person's Story Board settings, written as the app keeps them.
# With a rooted shell (the emulator) the file is pushed; on a phone it goes in through run-as (a debug build).
sb_prefs() {
    local t="$SPEED_TMP/sb.xml" d="/data/data/$PKG/shared_prefs"
    printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <string name="last_board">%s</string>\n    <boolean name="three_across" value="%s" />\n    <boolean name="house_cards" value="%s" />\n</map>\n' "$1" "${2:-false}" "${3:-false}" > "$t"
    if [ "$(adb shell id -u | tr -d '\r')" = 0 ]; then
        local u; u=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
        adb push "$t" "$d/story_board.xml" >/dev/null
        adb shell chown "$u:$u" "$d/story_board.xml"; adb shell chmod 660 "$d/story_board.xml"
    else
        adb push "$t" /data/local/tmp/sb.xml >/dev/null
        adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs; cat /data/local/tmp/sb.xml > shared_prefs/story_board.xml'"
    fi
}

# speed_frames <what>: the frame times since the last reset, and where the last 120 frames spent their time
speed_frames() {
    adb shell dumpsys gfxinfo "$PKG" framestats > "$OUT/gfx_$1.txt"
    "$SPEED_PY" - "$OUT/gfx_$1.txt" "$1" <<'PY'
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

# speed_scroll <what>: the open board of 300 cards from its top to its last card, the frames counted. SPEED_END=yes
# when card 300 was reached. (A swipe that turns into a press opens a card's sheet: Back closes it.)
speed_scroll() {
    local wh w h r k
    wh=$(speed_size); w=${wh%x*}; h=${wh#*x}
    # warm: once down a little, so that making the materials is not counted as scrolling
    for k in 1 2 3; do swipe $((w / 2)) $((h * 7 / 10)) $((w / 2)) $((h * 3 / 10)) 300; done; settle 2
    adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
    SPEED_END=""
    for r in $(seq 1 40); do
        for k in 1 2 3 4 5; do swipe $((w / 2)) $((h * 7 / 10)) $((w / 2)) $((h * 2 / 10)) 220; done
        if [ $((r % 4)) = 0 ]; then dump; if speed_has "300. "; then SPEED_END=yes; break; fi; if speed_has "Take off the board"; then key 4; settle 1; fi; fi
        if [ "$r" = 6 ] && [ -n "${SPEED_SHOT:-}" ] && declare -F shot >/dev/null; then shot "$SPEED_SHOT"; fi
    done
    speed_frames "$1"
}

# speed_say: the two numbers and the factor, from gfx_scroll_300.txt and gfx_house_300.txt in $OUT
speed_say() {
    "$SPEED_PY" - "$OUT/gfx_scroll_300.txt" "$OUT/gfx_house_300.txt" "$(speed_software)" <<'PY'
import re, sys
def read(p):
    t = open(p, encoding="utf-8", errors="replace").read()
    def n(label):
        m = re.search(label + r":\s*(\d+)", t)
        return int(m.group(1)) if m else -1
    return n("Total frames rendered"), n("Janky frames"), n("50th percentile"), n("90th percentile"), n("95th percentile"), n("99th percentile")
m, h, soft = read(sys.argv[1]), read(sys.argv[2]), sys.argv[3] == "yes"
line = "%d frames, %d janky (%.1f%%), 50th %d ms, 90th %d ms, 95th %d ms, 99th %d ms"
print("INFO 300 cards scrolled: " + line % (m[0], m[1], 100.0 * m[1] / max(1, m[0]), m[2], m[3], m[4], m[5]))
print("INFO house cards scrolled: " + line % (h[0], h[1], 100.0 * h[1] / max(1, h[0]), h[2], h[3], h[4], h[5]))
f50, f90 = m[2] / max(1, h[2]), m[3] / max(1, h[3])
print("INFO materials against house cards: 50th %.2f times, 90th %.2f times" % (f50, f90))
measured = m[0] >= 100 and h[0] >= 100 and min(m[2], m[3], h[2], h[3]) > 0
if not measured:
    print("CHECK 300 cards: frames were measured in both looks: FAIL (%d and %d frames)" % (m[0], h[0]))
elif soft:
    # the bar stays 1.5 times; here it is a warning that says the number, because this machine cannot settle it
    for name, f in (("half the frames", f50), ("nine frames in ten", f90)):
        print("REPORT the materials against the house cards, %s: %.2f times (the bar is 1.5: %s). Software renderer, a phone must decide." % (
            name, f, "within" if f <= 1.5 else "OVER"))
else:
    print("CHECK 300 cards: half the frames within 16 ms: " + ("PASS" if m[2] <= 16 else "FAIL (%d ms; the house cards %d ms)" % (m[2], h[2])))
    print("CHECK 300 cards: nine frames in ten within 32 ms: " + ("PASS" if m[3] <= 32 else "FAIL (%d ms; the house cards %d ms)" % (m[3], h[3])))
    print("CHECK the materials cost at most 1.5 times the house cards (half the frames): " + ("PASS" if f50 <= 1.5 else "FAIL (%d ms against %d ms)" % (m[2], h[2])))
    print("CHECK the materials cost at most 1.5 times the house cards (nine frames in ten): " + ("PASS" if f90 <= 1.5 else "FAIL (%d ms against %d ms)" % (m[3], h[3])))
PY
}

# ── by itself: a real phone, nobody watching ─────────────────────────────────
if [ "${BASH_SOURCE[0]}" = "$0" ]; then
    set -u
    : "${SB_FOLDER:?SB_FOLDER is the folder the app uses on this phone, for example /sdcard/Documents/JoyCreator}"
    OUT="${OUT:-./speed-out}"; mkdir -p "$OUT"
    # Git Bash on Windows rewrites arguments that look like paths ("/sdcard/..." would become a Windows path): off for
    # adb alone, and every file of ours on the PC is under OUT, by a relative path (so give OUT as one)
    adb() { MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*' command adb "$@"; }
    SPEED_TMP="$OUT"; SPEED_UI="$OUT/ui.xml"
    T="$OUT/sbspeed"; rm -rf "$T"; mkdir -p "$T/SpeedTest"
    DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
    PUT=""        # set once something of ours is on the phone
    back() {      # the finally: whatever happened, the phone is as it was
        [ -n "$PUT" ] || return 0
        adb shell am force-stop "$PKG"
        adb shell "rm -rf '$SB_FOLDER/SpeedTest' '$SB_FOLDER/.joycreator/boards/speed300.board.json'; rm -f /data/local/tmp/sb.xml /sdcard/ui.xml"
        adb shell "run-as $PKG sh -c 'if [ -f shared_prefs/story_board.before ]; then mv shared_prefs/story_board.before shared_prefs/story_board.xml; else rm -f shared_prefs/story_board.xml; fi'"
        adb shell input keyevent KEYCODE_HOME
        local left; left=$(adb shell "ls -d '$SB_FOLDER/SpeedTest' '$SB_FOLDER/.joycreator/boards/speed300.board.json' 2>/dev/null" | tr -d '\r' | grep -c .)
        echo "CHECK the test board and its tiles are taken away again: $([ "$left" = 0 ] && echo PASS || echo "FAIL ($left left in $SB_FOLDER)")"
        PUT=""
    }
    trap back EXIT
    trap 'exit 130' INT TERM

    echo "INFO phone: $(adb shell getprop ro.product.model | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r'), screen $(speed_size), software renderer: $(speed_software)"
    if [ -n "${SB_APK:-}" ]; then
        if adb install -r "$SB_APK" 2>&1 | grep -q Success; then echo "CHECK the build is installed over the one there: PASS"; else echo "CHECK the build is installed over the one there: FAIL"; exit 1; fi
    fi
    adb shell "ls -d '$SB_FOLDER/.joycreator'" >/dev/null 2>&1 || { echo "CHECK the app's folder is at $SB_FOLDER: FAIL"; exit 1; }
    adb shell "run-as $PKG id" >/dev/null 2>&1 || { echo "CHECK the app is a debug build (its settings can be written): FAIL"; exit 1; }
    "$SPEED_PY" - "$T" <<'PY'
import colorsys, hashlib, json, struct, sys, zlib
T = sys.argv[1] + "/"
def png(path, rgb, w=480, h=360):
    raw = (b"\0" + bytes(rgb) * w) * h
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    b = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    open(T + path, "wb").write(b)
    return "v1:%d:%s" % (len(b), hashlib.sha256(b).hexdigest()[:24])
prints = {i: png("SpeedTest/tile %d.png" % i, tuple(int(v * 255) for v in colorsys.hsv_to_rgb(i / 30, .55, .78))) for i in range(1, 31)}
cards = []
for i in range(1, 301):
    if i % 5 == 3:
        cards.append(dict(id="c%d" % i, kind="note", tags=["row %d" % (i % 7)],
                          note=["Music comes in here", "Cut to the dog", "Slow it down", "Hold this one longer", "Title goes here"][i // 5 % 5]))
    else:
        t = i % 30 + 1
        cards.append(dict(id="c%d" % i, kind="file", rel="SpeedTest/tile %d.png" % t, fingerprint=prints[t], tags=["row %d" % (i % 7)]))
json.dump(dict(format="joy-storyboard", version=1, id="speed300", name="Speed test 300", created=3000, next=301, cards=cards),
          open(T + "speed300.board.json", "w", encoding="utf-8"), ensure_ascii=False)
PY
    # the person's own settings are kept, to be put back
    adb shell am force-stop "$PKG"
    PUT=yes
    adb shell "run-as $PKG sh -c 'rm -f shared_prefs/story_board.before; cp shared_prefs/story_board.xml shared_prefs/story_board.before 2>/dev/null'" || true
    adb shell mkdir -p "$SB_FOLDER/SpeedTest" "$SB_FOLDER/.joycreator/boards"
    adb push "$T/SpeedTest/." "$SB_FOLDER/SpeedTest/" >/dev/null
    adb push "$T/speed300.board.json" "$SB_FOLDER/.joycreator/boards/" >/dev/null
    open_speed() {   # open_speed <house>
        adb shell am force-stop "$PKG"
        sb_prefs speed300 false "$1"
        adb logcat -c
        adb shell am start -n "$DOOR" -e room storyboard >/dev/null
        local i; for i in $(seq 1 60); do adb logcat -d -s StoryBoard:I | grep -q "shown " && break; sleep 1; done
        adb logcat -d -s StoryBoard:I | grep "shown " | tail -1 | sed 's/^.*shown /INFO shown /'
        settle 8
    }
    open_speed false; adb exec-out screencap -p > "$OUT/speed_materials.png"
    adb logcat -d -s StoryBoard:I | grep -q "Speed test 300, 300 cards" || { echo "CHECK the board of 300 cards opens: FAIL"; exit 1; }
    speed_scroll scroll_300; M_END=$SPEED_END
    open_speed true; adb exec-out screencap -p > "$OUT/speed_house.png"
    speed_scroll house_300
    echo "CHECK the last of 300 is reached: $([ "$M_END" = yes ] && [ "$SPEED_END" = yes ] && echo PASS || echo "FAIL (materials: ${M_END:-no}, house cards: ${SPEED_END:-no})")"
    speed_say
    echo "INFO crashes of the app in this run: $(adb logcat -d -b crash | grep -c "Process: $PKG")"
    back
    echo "script done"
fi
