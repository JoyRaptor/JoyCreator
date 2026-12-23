# BOT2-l (12-23): Joybot asked in a hurry, on a phone with no AI. A question with a slip in it is still a question and
# changes nothing; an order with a slip is carried out; "stop asking to transcribe" transcribes nothing; the answers name
# the switch and the buttons as they are now; and what he doesn't know he says plainly. See help_doit_lib.sh.
. "$HERE_LIB/scripts/help_doit_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/help_doit_lib.sh"

# only <name> <question> <topic or none>: answered from that topic, and the project is as it was
only() {
    use three; adb logcat -c; local b t; b=$(state); question "$2"; t=$(topic); settle 6; shot "hurry_$1"
    [ "$t" = "$3" ]; ok $? "$1: '$2' is answered by $3" "$t"
    [ "$(state)" = "$b" ]; ok $? "$1: asking changed nothing" "$(state)"
}
only howslip "hwo do i cut out teh ums" ums
[ "$(says 'Do it for me')" != 0 ]; ok $? "howslip: the answer has Do it for me"
only stopasking "stop asking to transcribe" transcribe_ask
only wontshow "my captions are the wrong colour" captions
only finished "its done exporting wheres my video" export_finished
only weather "what is the weather tomorrow" none
[ "$(says 't work that one out')" != 0 ]; ok $? "weather: he says plainly that he can't answer"

use three; b=$(state); adb logcat -c
question "what is the weather tomorrow"   # by now the chat has read the project; asked at once he answers with a button instead
vdump; adb shell input tap $(last chat_input); settle 2; adb shell input text "cut%steh%summs"; settle 3; adb shell input keyevent 111; settle 2
vdump; adb shell input tap $(last chat_send); changed 45 "$b"; ok $? "an order with two slips is carried out" "$(state)"; shot hurry_order
press "Undo"; back "$b"; ok $? "one Undo took it back"

# in the lobby
lobby() {
    adb logcat -c; ask "$2" LOBBY; local t; t=$(topic); settle 5; shot "hurry_$1"
    [ "$t" = "$3" ]; ok $? "$1: '$2' is answered by $3" "$t"
}
lobby floating "flotaing recorder off" record_floating
[ "$(says 'floating recorder is a small button')" != 0 ]; ok $? "floating: it names the switch in the lobby's top bar"
lobby ready "android asks every time i recrod the screen" record_stay_ready
lobby phones "use my old fone as camera" remote_phones
lobby pizza "order a pizza" none

finish
