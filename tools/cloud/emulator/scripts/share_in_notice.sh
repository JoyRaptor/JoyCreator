# P069 (built in job 20, d0e506a13; first device proof 12-10): Joybot notices the AI apps you use. A picture shared in
# "from ChatGPT" (the sharing app named the way Android reports it, EXTRA_REFERRER_NAME android-app://<package>) offers
# "Keep a ChatGPT button in Joybot"; Keep stores it (prefs joybot_ai_apps, kept) and the next ChatGPT share does not ask
# again. "No thanks" for Claude is remembered (declined) and not asked again. A share from an app that is not an AI app
# asks nothing. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$1" | tee -a "$OUT/result.txt"; }
S=/sdcard/Android/data/$PKG/files/share_test
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
prefs() { adb shell "run-as $PKG cat shared_prefs/joybot_ai_apps.xml" 2>/dev/null | tr -d '\r'; }

make_test_png /tmp/Holiday.png
adb shell mkdir -p "$S"; adb push /tmp/Holiday.png "$S/Holiday.png" >/dev/null; adb shell chmod -R a+rwx "$S"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

# share_from <package> <shot>: a picture shared in, as if that app shared it
share_from() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" -a android.intent.action.SEND -t image/png \
        --eu android.intent.extra.STREAM "file://$S/Holiday.png" \
        --es android.intent.extra.REFERRER_NAME "android-app://$1" >/dev/null
    settle 8
    shot "$2"; dump "$2"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
}

share_from com.openai.chatgpt notice_chatgpt
if has "Keep a ChatGPT button"; then say "PASS a share from ChatGPT offers to keep a ChatGPT button"; else say "FAIL no ChatGPT offer (notice_chatgpt.png)"; fi
tap_text "Keep a ChatGPT button" >/dev/null 2>&1; settle 3
dump notice_kept
if has "button kept"; then say "PASS Keep says the button is kept"; else say "FAIL Keep did not confirm"; fi
if prefs | grep -q "chatgpt"; then say "PASS the ChatGPT button is stored for Joybot"; else say "FAIL ChatGPT not stored: $(prefs | head -3)"; fi

share_from com.openai.chatgpt notice_chatgpt_again
if has "Keep a ChatGPT button"; then say "FAIL ChatGPT asked again after Keep"; else say "PASS ChatGPT is not asked again once kept"; fi

share_from com.anthropic.claude notice_claude
if has "Keep a Claude button"; then say "PASS a share from Claude offers a Claude button"; else say "FAIL no Claude offer"; fi
tap_text "No thanks" >/dev/null 2>&1; settle 3
if prefs | grep -q "claude"; then say "PASS No thanks is remembered"; else say "FAIL No thanks not remembered: $(prefs | head -3)"; fi
share_from com.anthropic.claude notice_claude_again
if has "Keep a Claude button"; then say "FAIL Claude asked again after No thanks"; else say "PASS Claude is not asked again after No thanks"; fi

share_from com.android.chrome notice_other
if has "button in Joybot"; then say "FAIL a non-AI app was offered a button"; else say "PASS a share from another app asks nothing"; fi

adb logcat -d -b crash | grep -E "com.fadcam" | head -5
fails=$(grep -c '^FAIL' "$OUT/result.txt" || true)
echo "SHARE_IN_NOTICE: $(grep -c '^PASS' "$OUT/result.txt" || true) passed, $fails failed"
[ "$fails" = "0" ]
