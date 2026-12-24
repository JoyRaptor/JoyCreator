# Joybot when things go wrong, as a first-time user meets it: no key, no network, a wrong key, a broken or silent service,
# an answer cut off halfway, leaving mid-answer, sending twice, a very long message, the keyboard over the chat.
# A pretend AI service answers (pretend_ai.py): no key, no real model. A reply must be plain words: never an error code,
# HTML or an exception. Results: $OUT/result.txt; a picture of every state.
. "$HERE_LIB/lib_joybot.sh"
Q="Please describe a rainy street for me in a few words"
plain() {   # plain <name> <reply>: words a person can use
    if [ -z "$2" ]; then res "FAIL $1: he said nothing"
    elif echo "$2" | grep -qiE "API error|<html|<!doctype|</|exception|JSON|HTTP|org\.|java\.|cannot be converted|(^|[^0-9])[45][0-9][0-9]([^0-9]|$)"; then
        res "FAIL $1: not plain words: $2"
    elif echo "$2" | grep -q "no more turns"; then res "FAIL $1: another case's service answered (the check's fault)"
    elif echo "$2" | grep -qE "^(Thinking|Working|On it)"; then res "FAIL $1: still waiting: $2"
    else res "PASS $1: $2"; fi
}
through_intro; settle 3

# 1. No key, straight after an install
ask "$Q"; plain "no key" "$(said 10)"; shot no_key

# 2. A service that misbehaves
point_at "$LOCAL_AI"
bad() { local n="$1"; cat > /tmp/t.json; serve "$n" < /tmp/t.json; ask "$Q"; plain "$n" "$(said 25)"; shot "$n"; }
bad wrong_key <<'J'
[{"status": 401, "type": "application/json", "body": "{\"error\":{\"message\":\"User not found.\",\"code\":401}}"}]
J
bad server_down <<'J'
[{"status": 502, "body": "<html><head><title>502 Bad Gateway</title></head><body><center><h1>502 Bad Gateway</h1></center><hr><center>nginx</center></body></html>"}]
J
bad not_there <<'J'
[{"status": 404, "body": "<html><body>404 page not found</body></html>"}]
J
bad refused <<'J'
[{"status": 403, "type": "application/json", "body": "{\"error\":{\"message\":\"Forbidden: access denied\",\"code\":403}}"}]
J
bad wifi_login_page <<'J'
[{"status": 200, "body": "<!DOCTYPE html><html><head><title>Coffee Wi-Fi</title></head><body>Sign in to continue</body></html>"}]
J
bad empty_answer <<'J'
[{"text": ""}]
J
serve cut_off <<'J'
[{"text": "The street shines under the lamps and the rain keeps falling on the", "drop": true}]
J
ask "$Q"; T="$(said 25)"; shot cut_off
echo "$T" | grep -qiE "cut off|cut short|stopped part" && res "PASS cut_off: he says his answer was cut: $T" \
    || res "FAIL cut_off: half an answer shown as if it were whole: $T"
stop_srv; ask "$Q"; plain "nothing_listening" "$(said 30)"; shot nothing_listening

# 3. No network at all
adb shell svc wifi disable; adb shell svc data disable; settle 6
ask "$Q"; plain "no network" "$(said 15)"; shot no_network
adb shell svc wifi enable; adb shell svc data enable; settle 8

# 4. Leaving mid-answer and coming back
serve leave <<'J'
[{"holdFor": "go", "text": "Wet neon and umbrellas."}]
J
ask "$Q"; wait_file "$W/go.waiting" 40 || res "FAIL leave: the question never reached the service"
settle 2; key KEYCODE_BACK; settle 3; key KEYCODE_HOME; settle 2; touch "$W/go"; settle 6
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybot-chat --es chat_room LOBBY >/dev/null; settle 6
vdump; cp /tmp/ui.xml "$OUT/ui_leave.xml"; shot leave_back
grep -q "Wet neon and umbrellas" /tmp/ui.xml && res "PASS leave: the answer was waiting in the chat" \
    || res "FAIL leave: the answer is not in the chat after coming back"

# 5. Sending twice: the second message waits in the box, nothing is lost
serve twice <<'J'
[{"holdFor": "go", "text": "First answer."}, {"text": "Second answer."}]
J
adb shell settings put secure show_ime_with_hard_keyboard 1
ask "$Q"; wait_file "$W/go.waiting" 40; settle 1
vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/chat_controls.txt"
FIELD=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if (n.get("resource-id") or "").endswith("chat_input"):
        a = list(map(int, re.findall(r"\d+", n.get("bounds")))); print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2); break
PY
)
[ -n "$FIELD" ] || res "FAIL keyboard: no message box found"
tap $FIELD; settle 3; # a word a second while pieces of his answer keep arriving: each piece used to take the typing focus, and the rest was lost
for w in and a sunny one with some nice blue sky; do adb shell input text "$w"; adb shell input keyevent KEYCODE_SPACE; settle 1; done; settle 2; shot keyboard_over_chat; vdump
grep -qi "and a sunny one with some nice blue sky" /tmp/ui.xml && res "PASS keyboard: the words being typed show above it" || res "FAIL keyboard: words typed while he answers are lost"
tap_text "=Send" >/dev/null 2>&1; tap_text "=Send" >/dev/null 2>&1; settle 1; shot sent_while_busy; vdump
grep -qi "and a sunny one with some nice blue sky" /tmp/ui.xml && res "PASS twice: the second message is kept while he works" || res "FAIL twice: the second message is gone"
touch "$W/go"; settle 8; shot first_done
tap_text "=Send" >/dev/null 2>&1; settle 8; shot second_done
[ -e "$W/req_02.json" ] && [ ! -e "$W/req_03.json" ] && res "PASS twice: sent once when he was free" \
    || res "FAIL twice: requests seen: $(ls "$W" | grep -c req_)"

# 6. A very long message, and a very long answer with one endless word
python3 - <<'PY'
import json
words = " ".join("line %d of a long story" % i for i in range(1, 160))
open("/tmp/long_ask.txt", "w").write(words)
json.dump([{"text": "# Heading\n\n**Bold** and `code`.\n\n" + "Aaaaaa" * 60 + "\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n" + words + "\n\nTHE END"}], open("/tmp/long.json", "w"))
PY
serve long < /tmp/long.json
ask "$(cat /tmp/long_ask.txt)"; said 40 >/dev/null; settle 3; shot long_message; vdump
grep -q "line 159 of a long story" "$W/req_01.json" 2>/dev/null && res "PASS long: all of a long message reached the service" \
    || res "FAIL long: the long message was cut or never sent"
grep -q "THE END" /tmp/ui.xml && res "PASS long: the end of the long answer is on screen" || res "LOOK long: the end of the answer is not in view"
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done"
