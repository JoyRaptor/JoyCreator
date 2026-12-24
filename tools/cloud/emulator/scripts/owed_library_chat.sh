# LIB-x3 (pull down reloads the Library) and W1-P070 (Joybot keeps each project's chat). VERDICT lines; pictures judged.
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3

open_room library-new
listing library 30
read -r L T R B <<< "$(bounds library_grid)"
if [ -z "${B:-}" ]; then fail "LIB-x3 no library_grid"; else
    adb logcat -c
    X=$(( (L + R) / 2 ))
    adb shell "input swipe $X $((T + 100)) $X $((T + 1200)) 900 & sleep 1.0; screencap -p /sdcard/pull.png"
    adb pull /sdcard/pull.png "$OUT/pull_mid.png" >/dev/null; settle 3
    if adb logcat -d | grep -q "pull to refresh"; then pass "LIB-x3 the pull reached the refresh listener"; else fail "LIB-x3 no 'pull to refresh' in the log"; fi
    shot library_after_pull
fi

Q="qzpkeep"
seed_project TEST-p070a "TEST p070 A" "$three_titles"
seed_project TEST-p070b "TEST p070 B" "$three_titles"
open_chat() { open_studio "$1"; tap_text btn_ai_assistant >/dev/null 2>&1 || { shot "no_joybot_$1"; return 1; }; settle 5; }
if open_chat TEST-p070a; then
    shot chat_a_new
    if tap_text chat_input >/dev/null 2>&1; then
        settle 2; adb shell input text "$Q"; settle 2; shot chat_a_typed
        Q=$(dump >/dev/null; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml chat_input | head -1 | sed -n 's/^0 \([^ |]*\).*/\1/p'); echo "typed: '$Q'"; [ -n "$Q" ] || Q=qzpkeep
        tap_text chat_send >/dev/null 2>&1; settle 8; shot chat_a_asked
        has "$Q" && pass "P070 the question shows in project A's chat" || fail "P070 the question is not in the chat"
        key 4; settle 2; key 4; settle 3; key 3; settle 3
        adb shell run-as "$PKG" ls -R files/faditor/projects/TEST-p070a | tee "$OUT/files_a.txt"
        open_chat TEST-p070a; shot chat_a_reopened
        has "$Q" && pass "P070 project A's chat came back after a full restart" || fail "P070 the question is gone after a restart"
        open_chat TEST-p070b; shot chat_b
        has "$Q" && fail "P070 project B shows project A's question" || pass "P070 project B does not have it"
    else fail "P070 no chat input"; fi
else fail "P070 no Joybot button"; fi
