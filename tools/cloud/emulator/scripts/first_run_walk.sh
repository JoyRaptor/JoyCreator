# DOOR-3 DR3-c: the fresh-install pass. The cloud emulator is always a FRESH install, so this is what a stranger sees.
# Every intro page, the folder step, the arrival in the lobby, then Settings > What's new. (Sourced by run.sh.)
. "$HERE_LIB/lib_app.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
page() { # page <name>: a shot plus the text nodes on it, and which activity is in front
    shot "$1"; dump "$1"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
    echo "front: $(front)"
}

# A fresh emulator has no Documents folder, and the picker cannot hand out the top of the storage: make the one
# the walk picks (Documents > JoyCreatorTest). The system picker must be on: the folder step is walked for real below.
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest >/dev/null 2>&1 || true
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true
launch_app
settle 9
page intro_page1

# Walk the intro page by page, shooting each page once; stop when it hands over to something that is not the intro.
n=1
for i in 1 2 3 4 5 6; do
    if ! front | grep -q "OnboardingActivity"; then break; fi
    moved=0
    for label in "Start creating" "Continue" "Next" "Let me in" "Get started" "Got it"; do
        if tap_text "$label" >/dev/null 2>&1; then echo "intro: tapped $label"; moved=1; break; fi
    done
    if [ "$moved" = 0 ]; then
        # AppIntro's own chevron has no text: swipe the page instead
        swipe 900 1200 150 1200 300
    fi
    settle 4
    n=$((n + 1))
    page "intro_page${n}"
done

# The folder step (opens straight after the intro). If it is on screen, shoot it, then choose a folder with the helper.
settle 3
page folder_step
if front | grep -q "JoyFolderSetupActivity"; then
    tap_text "Make my Joy Creator folder" >/dev/null 2>&1; settle 8
    shot folder_picker; dump folder_picker
    tap_text "=Documents" >/dev/null 2>&1 || tap_text "Documents" >/dev/null 2>&1; settle 3
    tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
    shot folder_in_documents
    tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "Allow access to" >/dev/null 2>&1; settle 3
    tap_text "=ALLOW" >/dev/null 2>&1 || tap_text "ALLOW" >/dev/null 2>&1; settle 5
    page folder_chosen
    tap_text "Start creating" >/dev/null 2>&1; settle 5
fi

settle 4
page lobby_arrival
shot lobby_arrival_again

# Settings > What's new
tap_text "Setup" >/dev/null 2>&1; settle 4
page settings_top
for i in 1 2 3 4; do
    tap_text "What's new" >/dev/null 2>&1 && break
    tap_text "What’s new" >/dev/null 2>&1 && break
    swipe 500 1700 500 600 400; settle 2
done
settle 5
# The settings list is not always visible to the UI dump (it is drawn in its own layer): if the row was not found,
# open What's New by its own screen, as updates_screens.sh does, and say so.
if ! front | grep -q "WhatsNewScreen"; then
    echo "What's new row not reachable by text: opening the screen directly"
    adb shell am start -n "$PKG/cc.joycreator.updates.WhatsNewScreen" >/dev/null
    settle 5
fi
page whats_new
swipe 500 1500 500 500 400; settle 2
shot whats_new_scrolled
tap_text "Got it" >/dev/null 2>&1; settle 3
page after_whats_new

echo "crash lines: $(adb logcat -d | grep -c 'FATAL EXCEPTION')"
