# REB-REMOTE stage 3 (12-10): the phone Remote screen, one card. Named capture_* so the emulated camera is on (the lens row needs 2+ lenses).
# Run it on the OLD build (joy-creator before the card) for the BEFORE shot and to see every assertion FAIL, then on the branch.
# Checks (PASS/FAIL/LOOK lines in result.txt):
#   opens from the real navigation (Remote is tab 2); the ring is there ("Turn Remote on")
#   NOTHING asks for location before Trust is ticked (no "Allow location?", no system permission dialog)
#   a tap on the ring turns Remote on: the ring now says "Turn Remote off", an address (http://) and a pairing code show
#   the lens row draws (its hover label "Cameras")
#   the Trust this Wi-Fi tick box is there; ticking it asks "Allow location?" with the plain reason; Continue raises the system ask
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3 4; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell pm revoke "$PKG" android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1
adb shell pm revoke "$PKG" android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1

through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot remote_card_off
if has_soon remote_card_off "Turn Remote on"; then say "PASS the Remote card opens from tab 2 and the ring says Turn Remote on"; else say "FAIL no ring 'Turn Remote on' (remote_card_off.png; front $(front))"; fi
if has remote_card_off "Allow location" || adb shell dumpsys activity activities | grep -q "permissioncontroller"; then say "FAIL a location ask appeared before Trust was ticked"; else say "PASS no location ask before Trust is ticked"; fi
if has remote_card_off "Cameras"; then say "PASS the lens row draws (Cameras)"; else say "FAIL no lens row (remote_card_off.png)"; fi
if has remote_card_off "Trust this Wi-Fi"; then say "PASS the Trust this Wi-Fi tick box is there"; else say "FAIL no Trust this Wi-Fi tick box"; fi

if has remote_card_off "Others on the same Wi-Fi could see what Remote sends"; then say "PASS says before the ring is tapped that others on the Wi-Fi could see it"; else say "FAIL does not say that others on the Wi-Fi could see it (remote_card_off.png)"; fi
# The ring: on.
tap_text "Turn Remote on" >/dev/null 2>&1; settle 8
shot remote_card_on
if has_soon remote_card_on "Turn Remote off"; then say "PASS the ring turned Remote on (now says Turn Remote off)"; else say "FAIL the ring did not turn Remote on (remote_card_on.png)"; fi
if has remote_card_on "http://"; then say "PASS the address shows"; else say "FAIL no address (remote_card_on.png)"; fi
if has remote_card_on "Pairing code"; then say "PASS the pairing code shows"; else say "FAIL no pairing code (remote_card_on.png)"; fi
if has remote_card_on "Others on the same Wi-Fi could see what Remote sends"; then say "PASS still says it while Remote is on"; else say "FAIL does not say it while Remote is on (remote_card_on.png)"; fi
say "LOOK the ring is three arcs (battery, storage, memory) around a cyan disc: read remote_card_on.png"

# Trust: tick it.
tap_text "Trust this Wi-Fi" >/dev/null 2>&1; settle 3
shot remote_card_trust_ask
if has remote_card_trust_ask "Allow location"; then say "PASS ticking Trust asks 'Allow location?'"; else say "FAIL ticking Trust did not ask (remote_card_trust_ask.png)"; fi
if has remote_card_trust_ask "Android only shares the Wi-Fi"; then say "PASS the plain reason is shown"; else say "FAIL the plain reason is missing"; fi
tap_text "Continue" >/dev/null 2>&1; settle 3
shot remote_card_system_ask
if adb shell dumpsys activity activities | grep -q "permissioncontroller\|GrantPermissions"; then say "PASS Continue raises the system location ask"; else say "FAIL no system location ask after Continue (remote_card_system_ask.png; front $(front))"; fi
tap_text "Deny" >/dev/null 2>&1; settle 4
shot remote_card_after_deny
if has remote_card_after_deny "Location was not allowed"; then say "PASS refusing location says Trust stays off"; else say "LOOK the refusal notice may have gone already: read remote_card_after_deny.png"; fi
say "LOOK Trust stays unticked after Deny: read remote_card_after_deny.png"
tap_text "Turn Remote off" >/dev/null 2>&1; settle 3
shot remote_card_off_again
if has remote_card_off_again "Turn Remote on"; then say "PASS the ring turns Remote off again"; else say "FAIL the ring did not turn Remote off"; fi
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
