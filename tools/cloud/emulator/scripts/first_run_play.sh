# DR3-c: a stranger's fresh install of the PLAY build, with a verdict per step (first_run_walk.sh only takes pictures).
# Run with:  tools/cloud-build.ps1 emulator <ref> first_run_play phone "" playRelease
# "phone" is 1080x2220 on Android 10 (API 29), the Note 9 as the owner uses it. Walks: intro, folder step, Back out of the
# picker, a real folder pick, lobby, second launch. Control at the end: with the app's data wiped the intro must come back,
# so "the second launch skips the intro" is a check that can fail. Emulator only (it wipes app data). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
page() { shot "$1"; dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30; echo "front: $(front)"; }
is_front() { front | grep -q "$1"; }
wait_front() { local i; for i in $(seq 1 "${2:-20}"); do is_front "$1" && return 0; sleep 1; done; return 1; }
FOLDER=/sdcard/Documents/JoyCreatorTest

case "$PKG" in *.beta) say "FAIL this is the debug app ($PKG), not the Play build";; *) say "PASS the Play build ($PKG), Android API $(adb shell getprop ro.build.version.sdk | tr -d '\r')";; esac
# run.sh installs with every permission granted; a stranger starts with none
for p in $(adb shell dumpsys package "$PKG" | tr -d '\r' | sed -n '/runtime permissions:/,$p' | grep "granted=true" | sed 's/^ *//; s/:.*//' | sort -u); do
    adb shell pm revoke "$PKG" "$p" >/dev/null 2>&1
done
left=$(adb shell dumpsys package "$PKG" | sed -n '/runtime permissions:/,$p' | grep -c "granted=true")
say "INFO permissions still granted before the first launch: $left"
adb shell mkdir -p "$FOLDER" >/dev/null 2>&1
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb logcat -c

launch_app; settle 9
page intro_1
is_front OnboardingActivity && say "PASS the first launch opens the intro" || say "FAIL the first launch did not open the intro ($(front))"

n=1
for i in 1 2 3 4 5 6; do
    is_front OnboardingActivity || break
    moved=0
    for label in "Start creating" "Continue" "Next" "Let me in" "Get started" "Got it"; do
        if tap_text "$label" >/dev/null 2>&1; then echo "intro: tapped $label"; moved=1; break; fi
    done
    [ "$moved" = 0 ] && swipe 900 1200 150 1200 300
    settle 4; n=$((n + 1)); page "intro_$n"
done
is_front GrantPermissionsActivity && say "FAIL the intro asks for a permission" || say "PASS the intro asks for no permission"

if wait_front JoyFolderSetupActivity 10; then
    say "PASS the intro hands over to the folder step"
    page folder_step
    tap_text "Make my Joy Creator folder" >/dev/null 2>&1; settle 6
    if is_front documentsui; then
        say "PASS its button opens the folder picker"
        page picker
        key 4; settle 3
        for i in 1 2 3; do is_front documentsui && { key 4; settle 2; }; done
        page backed_out
        is_front JoyFolderSetupActivity && say "PASS Back out of the picker returns to the folder step" || say "FAIL Back out of the picker did not return to the folder step ($(front))"
        tap_text "Make my Joy Creator folder" >/dev/null 2>&1; settle 6
        # the picker may reopen inside another folder: go up to the storage's top only when Documents is not listed
        tap_text "=Documents" >/dev/null 2>&1; settle 3
        tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
        page picker_in_folder
        tap_text "ALLOW ACCESS TO" >/dev/null 2>&1; settle 3
        page picker_confirm
        tap_text "=ALLOW" >/dev/null 2>&1; settle 6
        page folder_chosen
        adb shell dumpsys activity permissions | grep -q "JoyCreatorTest" && say "PASS the app holds access to the chosen folder" || say "FAIL no access to the chosen folder is held"
        # picked through the picker's Documents shortcut, the id is "home:", and the card once said "SD card" (run 51076448670)
        grep -q "Phone storage / Documents / JoyCreatorTest" /tmp/ui.xml && say "PASS the folder card names the phone's own storage" || say "FAIL the folder card says: $(grep -o 'text="[^"]*JoyCreatorTest[^"]*"' /tmp/ui.xml | head -1)"
        if is_front JoyFolderSetupActivity; then tap_text "Start creating" >/dev/null 2>&1; settle 5; fi
    else
        say "FAIL the folder button did not open the picker ($(front))"
    fi
else
    page no_folder_step
    say "FAIL no folder step after the intro ($(front))"
fi

wait_front MainActivity 15 && say "PASS arrives in the lobby" || say "FAIL did not arrive in the lobby ($(front))"
settle 5; page lobby
adb shell ls -aR "$FOLDER" | tr -d '\r' > "$OUT/folder_ls.txt"
k=$(grep -vcE '^\.{0,2}$|:$|^total' "$OUT/folder_ls.txt")
[ "$k" -gt 0 ] && say "PASS the app set up the chosen folder ($k entries, folder_ls.txt)" || say "FAIL nothing was written to the chosen folder (folder_ls.txt)"

adb shell am force-stop "$PKG"; settle 2; launch_app; settle 10
page second_launch
is_front MainActivity && say "PASS the second launch goes straight to the lobby" || say "FAIL the second launch did not go straight to the lobby ($(front))"

bad=$(adb logcat -d | grep -cE "FATAL EXCEPTION|ANR in $PKG|UnsatisfiedLinkError")
[ "$bad" = 0 ] && say "PASS no crash or freeze" || say "FAIL $bad crash or freeze line(s) in the log"

adb shell pm clear "$PKG" >/dev/null 2>&1; settle 2; launch_app; settle 9
page control_wiped
is_front OnboardingActivity && say "PASS control: with its data wiped the app shows the intro again" || say "FAIL control: wiped, but no intro ($(front)), so the second-launch check proves nothing"

say "INFO passed: $(grep -c '^PASS' "$RES")  failed: $(grep -c '^FAIL' "$RES")"
! grep -q '^FAIL' "$RES"
