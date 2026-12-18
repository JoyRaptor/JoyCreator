# W1-P038, VisLab elements from Joy packs: install the sample pack (one fullscreen element, "Glow grid") as a .joypack,
# open VisLab, find the element OFF under "+ Add a layer", turn it on (it runs its GL test first), add it to the look,
# and take pictures at each step. Sourced by run.sh (cwd = the repo).
# The room draws all the time, so buttons are pressed through the debug build's JoybotWriteProbe (as vislab_wide.sh).
. "$HERE_LIB/lib_app.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# (adb shell runs the line through the device's shell: labels with spaces go in single quotes inside)
press() { probe --es do press --es label "'$1'"; adb logcat -d -s JoybotProbe:I | grep "PROBE press" | tail -1 | sed 's/.*PROBE /== /'; settle "${2:-3}"; }
views() {
    adb logcat -c
    probe --es do views
    adb logcat -d -s JoybotProbe:I | grep "PROBE view" | sed 's/.*PROBE view /   /' | grep -i -E "glow|turn on|testing|pack|add" | head -20
}

# 1. the pack: the sample folder, zipped the way anyone makes one
rm -rf /tmp/pkel && cp -r tools/cloud/emulator/assets/vislab_pack_element /tmp/pkel
python3 -I tools/joypack/make_pack.py /tmp/pkel /tmp/glow_elements.joypack || echo "PACK NOT MADE"

# 2. a Joy Creator folder (the pack installs into its Supplies/Packs), then install the pack
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
shot after_folder
adb push /tmp/glow_elements.joypack /sdcard/Download/glow_elements.joypack >/dev/null
adb shell am start -n "$PKG/cc.joycreator.textlab.PackOpenActivity" -a android.intent.action.VIEW \
    -d file:///sdcard/Download/glow_elements.joypack -t application/octet-stream >/dev/null
settle 7; shot pack_ask
dump pack_ask; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "MusicScape element"   # the ask names what it holds
tap_text "=Install" || tap_text "Install"; settle 6; shot pack_installed
echo "== pack folder"; adb shell "find /sdcard/Documents/JoyCreatorTest -path '*Packs*'" | head
tap_text "=OK" >/dev/null 2>&1; tap_text "=Done" >/dev/null 2>&1; settle 2

# 3. VisLab, fresh, held still (a moving look has crashed slow emulators); elements are read with the looks
adb shell am force-stop "$PKG"; settle 2
adb logcat -c
probe --es do watch
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --ez vislab_still true
settle 20
echo "== elements read"; adb logcat -d | grep VisPackElements | tail -5
shot room
press "Open the editor" 5
press "The pieces this look is built from" 3
press "+ Add a layer" 3
shot editor_add_open
echo "-- views (element OFF)"; views

# 4. turn it on: the test runs on its own GL thread (8 s at most), then the list redraws
press "Turn on" 12
shot element_after_turn_on
echo "-- views (after Turn on)"; views
echo "== test verdict"; adb logcat -d | grep VisPackElements | grep -E "test|Skipped" | tail -5
adb logcat -d -s VisRenderer:* | grep -i -E "pack\.|layer off" | tail -5

# 5. add it to the look and look at it
press "Glow grid" 6
shot element_added
probe --es do state; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | sed 's/.*PROBE /== /'
key KEYCODE_BACK; settle 4            # the editor closes: the look with the element, full size
shot look_with_element
adb shell service check activity | grep -q ": found" || dead_device "vislab_pack_element"
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
