# 12-22: no main-thread call waits for a copy into the Joy Creator folder. Chooses a folder, then HeldCopyProbe (debug
# builds) holds a copy open and makes every folder call the screens make, on the main thread, timing each.
. "$HERE_LIB/lib_app.sh"
fails=0
say() { echo "$1"; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || { say "FAIL no folder could be chosen"; exit 1; }
settle 12      # the first copy of everything into the new folder
adb logcat -c
adb shell am broadcast -n "$PKG/com.fadcam.joyfolder.studio.HeldCopyProbe" >/dev/null
for i in $(seq 1 45); do
    adb logcat -d -s HeldCopyProbe:I > "$OUT/held_copy.txt" 2>/dev/null
    grep -qE "HeldCopyProbe: (PASS|FAIL|NO FOLDER)" "$OUT/held_copy.txt" && break
    sleep 2
done
sed 's/^.*HeldCopyProbe: //' "$OUT/held_copy.txt"
grep -q "HeldCopyProbe: PASS" "$OUT/held_copy.txt" || { say "FAIL the probe did not pass"; fails=1; }
shot held_copy_after
exit $fails
