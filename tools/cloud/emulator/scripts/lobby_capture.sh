# Capture's first page (owner, 2027-01-01): what the red corner shows until something there was picked, each way to film from
# it, and that the corner then goes straight back to the one picked. Joybot's own round is in ComicPageTest.
NEW_LOBBY=1
. "$HERE_LIB/lib_app.sh"
# dump: what is on the screen now. lib.sh's keeps the last list when a moving picture stops the new one, and a tap then goes
# where a button used to be.
dump() {
    local i
    for i in 1 2 3 4; do
        adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml" >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml && return 0
        sleep 1
    done
    : > /tmp/ui.xml
}
trap 'adb shell settings put system accelerometer_rotation 1; adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | grep -oE "[A-Za-z]+ t[0-9]+" | head -1; }
# middle <label>: "x y" of the view with this label
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
# on the page itself: the main screen, its panels there, nothing open over it
home() { where | grep -q MainActivity || return 1; dump; grep -q "MusicScape: " /tmp/ui.xml && ! grep -q "Advanced voice" /tmp/ui.xml && ! grep -q "overlay_fragment_container" /tmp/ui.xml; }
back_home() { for _ in 1 2 3 4; do home && return 0; key 4; settle 3; done; home || { echo "FAIL not back on the page: $(where)"; shot not_back; launch_app; settle 5; return 1; }; }
OUT="${OUT:-$PWD/emu-out}"

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
# Capture: what it can do, until something there was picked; then its corner goes straight back to that; held, the page again
# see <words>: wait until the screen has them, for this phone can be busy drawing and then says nothing at all
see() { for _ in 1 2 3 4 5 6 7 8; do dump; grep -q "$1" /tmp/ui.xml && return 0; sleep 2; done; return 1; }
held() { back_home; P=$(middle "Capture: Record"); [ -n "$P" ] && swipe $P $P 1100; settle 6; see "Advanced voice"; }
# stops <name> <the recorder's button in Capture>: that one records, the lobby says so, its corner ends it and a film is there
stops() {
    back_home; corner; see 'content-desc="Record'; tap_text "$2" >/dev/null || echo "FAIL no button '$2'"; settle 5
    tap_text "Start recording" >/dev/null || echo "FAIL $1: nothing to start"; settle 5; tap_text "=Start now" >/dev/null 2>&1; settle 8; shot "$1_runs"
    back_home; see "Capture: Recording" && echo "ok   the lobby says that the $1 records" || echo "FAIL the lobby does not say that the $1 records"
    shot "lobby_$1"; P=$(middle "Capture: Stop recording"); [ -n "$P" ] && adb shell input tap $P || { echo "FAIL no Stop for the $1"; return; }
    settle 2; shot "lobby_$1_closes"; see 'Capture: Record"'; settle 6; dump
    grep -q "Capture: Recording\|Capture: Saving\|Capture: Stop" /tmp/ui.xml && echo "FAIL the $1 was not stopped" || echo "ok   the $1 was stopped from the lobby"
    home || echo "FAIL the Stop left the lobby: $(where)"
    adb shell dumpsys activity services "$PKG" | grep -oE "ServiceRecord.*(Recording|Camera)[A-Za-z]*Service" | sed 's/^.*\//     still running: /'
    adb shell "find /sdcard -name '*.mp4' -size +1k 2>/dev/null" | tr -d '\r' | sed 's/^/     film: /'
    grep -oE 'content-desc="Capture: [^"]*"' /tmp/ui.xml | sed 's/^/     /'
    shot "lobby_$1_stopped"
}
corner() { P=$(middle "Capture: Record"); [ -n "$P" ] && adb shell input tap $P; settle 9; }
# what Capture can do, one picture after the other; it rests while Android's animations are off, as they are on this phone
back_home; adb shell settings put global animator_duration_scale 1
for n in 1 2 3 4; do shot lobby_reel$n; sleep 3; done
adb shell settings put global animator_duration_scale 0
corner; see "Advanced voice" || echo "FAIL Capture's first page did not come"
# the short list holds only what a screen reader is given
for n in 1 2 3 4; do      # a page that still moves gives no list
  adb shell "rm -f /sdcard/read.xml; uiautomator dump --compressed /sdcard/read.xml" >/dev/null 2>&1; adb exec-out cat /sdcard/read.xml > /tmp/read.xml 2>/dev/null
  grep -q "Advanced voice" /tmp/read.xml && break; sleep 3
done
grep -q "Advanced voice" /tmp/read.xml || echo "FAIL the page itself is not read out"
grep -q "MusicScape: " /tmp/read.xml && echo "FAIL the lobby is still read out under the page" || echo "ok   nothing under the page is read out"
shot capture_first
P=$(middle "Advanced voice"); [ -n "$P" ] && { adb shell input tap $P; settle 12; echo "ok   Voice -> $(where)"; shot capture_voice; } || echo "FAIL no Voice on Capture's first page"
back_home; corner; see 'content-desc="Record"'; grep -q "Advanced voice" /tmp/ui.xml && echo "FAIL the first page came a second time"
grep -q 'content-desc="Record"' /tmp/ui.xml && echo "ok   the corner goes straight to the voice recorder" || echo "FAIL the corner did not open the voice recorder"
shot capture_again
# the voice recorder runs; back on the lobby its panel says so, and its corner stops it
tap_text "=Record" >/dev/null || tap_text "Start recording" >/dev/null; settle 6; shot voice_runs; back_home; see "Capture: Recording"
grep -q "Capture: Recording" /tmp/ui.xml && echo "ok   the lobby says that something is being recorded" || echo "FAIL the lobby does not say that something is being recorded"
shot lobby_records
# the panel as the display of the recording, at other sizes
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; settle 8; see "Capture: Recording" || echo "FAIL sideways the lobby does not say it"; shot records_sideways
adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.5; settle 8; see "Capture: Recording" || echo "FAIL in large text the lobby does not say it"; shot records_big_text
adb shell settings put system font_scale 1.0; adb shell wm size 720x1280; adb shell wm density 320; settle 8; see "Capture: Recording"; shot records_small_phone
adb shell wm size reset; adb shell wm density reset; settle 8; see "Capture: Recording" && echo "ok   it records on through all of them" || echo "FAIL it did not last"
P=$(middle "Capture: Stop recording"); [ -n "$P" ] && adb shell input tap $P || echo "FAIL no Stop on the lobby"; settle 5; dump
grep -q "Capture: Recording\|Capture: Saving" /tmp/ui.xml && echo "FAIL the Stop did not stop it" || echo "ok   the Stop on the lobby stopped it"
home && echo "ok   and the lobby stayed" || echo "FAIL the Stop left the lobby: $(where)"
see "Capture: carry on\|Voice recording"; grep -q "Voice recording" /tmp/ui.xml && echo "ok   the new take stands on the panel" || echo "FAIL the new take is not on the panel"
shot lobby_stopped; P=$(middle "Voice recording"); [ -n "$P" ] && { adb shell input tap $P; settle 8; shot voice_take; key 4; settle 3; }
stops camera "Record with the camera"; stops screen "Record the screen"
# the app is killed while the camera films: opened again, nothing says that it records unless it does
back_home; corner; see 'content-desc="Record'; tap_text "Record with the camera" >/dev/null; settle 5; tap_text "Start recording" >/dev/null; settle 8
PID=$(adb shell pidof "$PKG" | tr -d '\r' | cut -d' ' -f1); GONE=""
for how in "run-as $PKG kill -9 $PID" "su 0 kill -9 $PID" "am force-stop $PKG"; do
    [ -n "$PID" ] || break
    SAID=$(adb shell "$how" 2>&1 | tail -1); settle 3
    [ "$(adb shell pidof "$PKG" | tr -d '\r' | cut -d' ' -f1)" = "$PID" ] || { GONE=1; echo "     killed by: $how"; break; }
    echo "     not killed by $how: $SAID"
done
[ -n "$GONE" ] || echo "FAIL the app could not be killed, so nothing is known about it"
settle 4; launch_app; settle 10; home
RUN=$(adb shell dumpsys activity services "$PKG" | grep -cE "ServiceRecord.*RecordingService"); SAYS=$(grep -cE "Capture: (Recording|Paused|Waiting|Saving|Stop)" /tmp/ui.xml)
echo "     after the kill: $RUN recorders, the lobby speaks of a recording: $SAYS"
{ [ "$RUN" = 0 ] && [ "$SAYS" != 0 ]; } && echo "FAIL the lobby speaks of a recording that is gone" || echo "ok   after the kill the lobby says what is so"
shot after_kill
# nothing may go on recording from here on: the first page comes only while nothing is recorded
back_home; see "MusicScape: "; P=$(middle "Capture: Stop recording"); [ -n "$P" ] && { adb shell input tap $P; settle 8; echo "     what was left of it is stopped"; }
held; grep -q "Both sides: " /tmp/ui.xml && echo "ok   two cameras at once are offered" || echo "ok   this phone has no two cameras at once: no panel for it"
for way in "On its own: Waits" "Teleprompter: Read" "Just film: The" "Film together: Link" "Screen: Your"; do
    held; P=$(middle "$way"); [ -n "$P" ] || { echo "FAIL no $way"; back_home; continue; }
    adb shell input tap $P; settle 12; echo "     $way -> $(where)"
    case "$way" in          # the very thing, not only some screen
        "On its own"*) want="On motion" ;;
        Teleprompter*) want="Choose a script" ;;
        "Just film"*) want="Capture" ;;
        "Film together"*) want="This phone leads" ;;
        *) want="" ;;       # the floating recorder is a window of its own, which the list does not hold: see the picture
    esac
    [ -z "$want" ] || { dump; grep -q "$want" /tmp/ui.xml && echo "ok   $way shows $want" || echo "FAIL $way does not show $want"; }
    shot "capture_$(echo "$way" | cut -d: -f1 | tr -d ' ')"; back_home
done
# film together: this phone leads, and the corner goes back there
held; P=$(middle "Film together: Link"); [ -n "$P" ] && adb shell input tap $P; settle 6
tap_text "=This phone leads" >/dev/null; settle 6; see "Phones nearby"
grep -q "Phones nearby" /tmp/ui.xml && echo "ok   the one that leads looks for phones" || echo "FAIL it does not look for phones"
shot leads; back_home; shot after

# the page at other sizes
at() {
    settle 8; held && echo "ok   the page, $1" || echo "FAIL no page, $1: $(where)"
    shot "first_$1"; key 4; settle 4; see "MusicScape: "; home && echo "ok   Back closes it, $1" || echo "FAIL Back did not close it, $1"
}
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; at sideways
adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.5; at big_text
adb shell settings put system font_scale 1.0
adb shell wm size 720x1280; adb shell wm density 320; at small_phone
adb shell wm size 1768x2208; adb shell wm density 420; at fold_open
adb shell wm size 904x2316; adb shell wm density 420; at fold_cover
adb shell wm size reset; adb shell wm density reset; settle 5
adb logcat -d | grep -q "dequeueBuffer failed" && echo "NOTE this phone's own graphics failed on the way: its pictures may be old ones, run it again"
adb logcat -d -s AndroidRuntime:E | head -60
