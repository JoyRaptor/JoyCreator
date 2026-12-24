# JBF-m5 (12-23): JoyBrush's finger modes by asking Joybot, on a phone with no AI. An order is done at once with an Undo on
# the card; the other modes are one tap; a question or a complaint is answered and changes nothing; the settings open.
. "$HERE_LIB/lib_joybot.sh"
ok() { if [ "$1" = 0 ]; then res "PASS $2"; else res "FAIL $2${3:+: $3}"; return 1; fi; }
heard() { adb logcat -d -s JoybotSay:I JoybotHelp:I 2>/dev/null | tr -d '\r' | sed 's/.*Joybot\(Say\|Help\)[^:]*: //'; }
hears() { local i; for i in $(seq 1 15); do heard | grep -aqi "$1" && return 0; sleep 1; done; return 1; }
at() { python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "$1" | wc -l; }
press() { vdump; [ "$(at "=$1")" -gt 0 ] || return 1; adb shell input tap $(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=$1" $(( $(at "=$1") - 1 ))); }
# say <words>: the chat opened over the drawing, as JoyBrush's own Joybot button does; the chat before it closed first
say() { if in_front "faditor.ai"; then key KEYCODE_BACK; settle 3; fi; ask "$1" JOYBRUSH --ez over_studio true; }
now_on() { say "$1"; hears "$2"; }   # asks for the mode already on: he says so, and that is the reading

through_intro; settle 3
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybrush-new >/dev/null; settle 14; shot drawing

say "switch to present"; hears "Present is on"; ok $? "order: present is on" "$(heard | tail -2)"; settle 3; shot present
now_on "present" "already on"; ok $? "order: JoyBrush itself says present is on" "$(heard | tail -2)"

say "how do i lock turning"; hears "topic joybrush_fingers"; ok $? "question: answered from the book" "$(heard | tail -2)"; settle 3; shot question
now_on "present" "already on"; ok $? "question: changed nothing" "$(heard | tail -2)"

say "the page is turning on its own"; settle 6; ! heard | tail -1 | grep -aqi "is on\.\|works again\|locked"; ok $? "complaint: not taken for an order" "$(heard | tail -2)"   # the last line: a reopened chat logs its old words again
now_on "present" "already on"; ok $? "complaint: changed nothing" "$(heard | tail -2)"

say "swithc to kids mode"; hears "Kids is on"; ok $? "order with a slip: kids is on" "$(heard | tail -2)"; settle 3; shot kids
adb logcat -c; press "Undo"; hears "Undone"; ok $? "one Undo" "$(heard | tail -2)"
now_on "present" "already on"; ok $? "the Undo put Present back" "$(heard | tail -2)"

adb logcat -c; press "Draw"; hears "Draw is on"; ok $? "a mode's button switches" "$(heard | tail -2)"; settle 2; shot draw_button

say "make four fingers change my hardness"; settle 7; shot choices
say "lock turning"; hears "lock"; ok $? "lock turning is done" "$(heard | tail -2)"; settle 2; press "Undo"; hears "Undone"; ok $? "lock turning: one Undo" "$(heard | tail -2)"

say "finger settings"; hears "finger and pen settings"; ok $? "settings: he says so" "$(heard | tail -2)"; settle 6; shot settings; vdump
grep -qi "pen buttons" /tmp/ui.xml; ok $? "settings: they are open in JoyBrush"

adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done: $(grep -c ^PASS "$R") passed, $(grep -c ^FAIL "$R") failed"
