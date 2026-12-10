# P101 fewer themes + P094 theme packs. Pictures:
#   picker_builtin   Settings > Appearance > Theme with no packs: Joy Creator and Faded Night only
#   migrated_*       a saved retired theme ("Midnight Dusk") moved to Faded Night on the next start, with its notice
#   picker_packs     the picker after installing the sample pack: the two built-ins, Ember (swatch) and Murky
#                    greyed out with its plain reason
#   ember_*          Ember chosen: Appearance and Settings painted with the pack's colours
#   pack_removed_*   the pack folder deleted: back to Joy Creator, with its notice
# RESULT lines say what the saved preference was at each step. (Sourced by run.sh; needs lib.sh + lib_app.sh.)
. "$HERE_LIB/lib_app.sh"

front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
say() { dump "$1"; echo "== $1: $(front)"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
tap_nth() { dump; local xy; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" "$2") && [ -n "$xy" ] && { echo "tap $1 #$2 at $xy"; tap $xy; }; }
# Setup > the Appearance chip (scrolls to its group) > the hub's "Theme, language and icon" row, then WAIT for the
# Appearance page (its Language row). Run 48483976412: "=Appearance" #1 is the group's label (not clickable), so the
# page only opened by luck on the next fuzzy tap.
appearance() {
    tap_text "Setup" >/dev/null 2>&1; settle 4
    tap_text "=Appearance" >/dev/null 2>&1; settle 3
    tap_text "Theme, language and icon" || tap_nth "=Appearance" 1 || echo "no Appearance row"
    wait_for "=Language" 15 || echo "Appearance page did not open"
    settle 1
}
saved_theme() { adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" 2>/dev/null | tr -d '\r' | grep -o '<string name="app_theme">[^<]*' | sed 's/.*>//'; }
# set_theme <value>: write app_theme into the app's preferences while it is stopped
set_theme() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" 2>/dev/null > /tmp/prefs.xml
    python3 - "$1" <<'PY'
import re, sys
v = sys.argv[1]
s = open('/tmp/prefs.xml', encoding='utf-8').read()
line = '<string name="app_theme">%s</string>' % v
if '<string name="app_theme">' in s:
    s = re.sub(r'<string name="app_theme">[^<]*</string>', line, s)
elif '</map>' in s:
    s = s.replace('</map>', '    ' + line + '\n</map>')
else:
    s = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    " + line + "\n</map>\n"
open('/tmp/prefs.xml', 'w', encoding='utf-8').write(s)
PY
    adb push /tmp/prefs.xml /data/local/tmp/jc_prefs.xml >/dev/null
    adb shell chmod 644 /data/local/tmp/jc_prefs.xml
    adb shell "run-as $PKG cp /data/local/tmp/jc_prefs.xml shared_prefs/app_prefs.xml"
    echo "== saved theme now: $(saved_theme)"
}
# the Theme row on the Appearance page opens the sheet once the packs are read (off the main thread): wait for it
picker() {
    appearance
    tap_text "=Theme" || echo "NO Theme row on the Appearance page"
    wait_for "Choose Theme" 20 || wait_for "Pure black, grey controls" 10 || echo "picker sheet did not open"
    settle 2
}

# 1. a Joy Creator folder (packs install into its Supplies/Packs)
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
through_intro
choose_folder || echo "choose_folder stopped early"
shot after_folder

# 2. the picker with no packs: two built-ins
picker
shot picker_builtin; say picker_builtin 40
key KEYCODE_BACK; settle 2

# 3. a saved retired theme moves once, on the next start, and says so
set_theme "Midnight Dusk"
launch_app; settle 3; shot migrated_notice; settle 6
echo "RESULT migration: Midnight Dusk -> $(saved_theme)"
appearance; shot migrated_appearance; say migrated_appearance 30
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 6
echo "RESULT migration once: after a second start $(saved_theme)"

# 4. install the sample theme pack (Ember reads well; Murky is refused)
rm -rf /tmp/thpk && cp -r tools/cloud/emulator/assets/theme_pack /tmp/thpk
python3 -I tools/joypack/make_pack.py /tmp/thpk /tmp/ember_themes.joypack || echo "PACK NOT MADE"
adb push /tmp/ember_themes.joypack /sdcard/Download/ember_themes.joypack >/dev/null
adb shell am start -n "$PKG/cc.joycreator.textlab.PackOpenActivity" -a android.intent.action.VIEW \
    -d file:///sdcard/Download/ember_themes.joypack -t application/octet-stream >/dev/null
settle 7; shot pack_ask
dump pack_ask; echo "== ask names app themes: $(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "app theme")"
tap_text "=Install" || tap_text "Install"; settle 6; shot pack_installed
echo "== pack folder"; adb shell "find /sdcard/Documents/JoyCreatorTest -path '*Packs*'" | head
tap_text "=OK" >/dev/null 2>&1; tap_text "=Done" >/dev/null 2>&1; settle 2

# 5. the picker with the pack: built-ins + Ember (swatch) + Murky (refused, with its reason)
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 8
picker
shot picker_packs; say picker_packs 50
echo "RESULT picker: Ember $(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Ember"), Murky refused $(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "too hard to read")"
tap_text "too hard to read" >/dev/null 2>&1; settle 1; shot picker_murky_tap; settle 2

# 6. choose Ember: the activity restarts painted with the pack
dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Ember" | grep -qv '^0$' || picker
tap_text "=Ember" || echo "NO Ember row"
settle 8
echo "RESULT chosen: $(saved_theme)"
shot ember_after_pick; say ember_after_pick 30
key KEYCODE_BACK; settle 3; shot ember_settings
key KEYCODE_BACK; settle 3; shot ember_lobby
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 8
appearance; shot ember_after_restart
echo "RESULT ember kept after a restart: $(saved_theme)"

# 7. remove the pack: back to Joy Creator on the next resume, with a notice
adb shell "rm -rf '/sdcard/Documents/JoyCreatorTest/Supplies/Packs/'*"
key KEYCODE_HOME; settle 3
launch_app; settle 4; shot pack_removed_notice; settle 6
echo "RESULT pack removed: $(saved_theme)"
appearance; shot pack_removed_appearance; say pack_removed_appearance 30

adb shell service check activity | grep -q ": found" || dead_device "themes"
echo "== crashes"; adb logcat -d -s AndroidRuntime:E | tail -20
adb logcat -d | grep -E "ThemePack|ThemeLibrary" | tail -10
echo "script done"
