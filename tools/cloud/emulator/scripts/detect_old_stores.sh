# Makes one Detect database with each old version's own classes (throwaway branch claude/detect-old-stores-throwaway).
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; settle 5; adb wait-for-device
through_intro
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room old-stores >/dev/null
for i in $(seq 1 60); do adb logcat -d -s OldStores:V | grep -qE "done all|FAILED" && break; sleep 1; done
adb logcat -d -s OldStores:V | tr -d '\r' | head -30
mkdir -p "$OUT/oldstores"
adb pull "/sdcard/Android/data/$PKG/files/oldstores/." "$OUT/oldstores/" 2>&1 | tail -1
ls -l "$OUT/oldstores"
echo "script done"
