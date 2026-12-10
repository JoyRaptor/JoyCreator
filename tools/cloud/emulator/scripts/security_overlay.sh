# UI1-g (12-10): does a cold start of MainActivity with open_overlay=security land on the Security screen? (The Tab S8's
# check 48 saw the lobby instead.) Shots at 2, 5 and 10 s, then the same with the app already running. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
through_intro
settle 3
for pass in cold warm; do
    [ $pass = cold ] && adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay security >/dev/null 2>&1
    settle 2; shot "sec_${pass}_2s"
    settle 3; shot "sec_${pass}_5s"
    settle 5; shot "sec_${pass}_10s"
    dump "sec_${pass}" >/dev/null
    n=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Security")
    if [ "${n:-0}" != "0" ]; then say "PASS $pass start: Security screen showing"; else say "FAIL $pass start: no Security screen (sec_${pass}_10s.png)"; fi
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
    key 4; settle 1; key 4; settle 1
done
adb logcat -d | grep -E "OverlayNav|SecuritySettings|SettingsHub|LobbyFragment" | tail -30
