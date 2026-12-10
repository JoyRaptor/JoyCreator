# Room sweep door (12-09): the debug-only RoomDoorActivity opens every room by name, as the phone-queue room sweep does
# on real phones (where the rooms are not exported). Each room must come to the front. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 2
seed_picture_project || echo "no seeded project (studio will fall back)"; key 4; settle 2; key 4; settle 2
adb shell am force-stop "$PKG"; settle 2      # cold, as on the phones: the first door call starts the app
n=0
for pair in lobby:MainActivity library:MainActivity joybrush:JoyBrushActivity studio:FaditorEditorActivity \
            vislab:VisLabActivity textlab:TextLabActivity avatar:AvatarRoomActivity joybot-chat:ChatAssistantActivity; do
  room=${pair%%:*}; cls=${pair##*:}; n=$((n+1))
  adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$room" > /tmp/start.txt 2>&1
  settle 6
  shot "$(printf '%02d' $n)_$room"
  top=$(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity|ResumedActivity:')
  if echo "$top" | grep -q "$cls"; then say "PASS door opens $room ($cls)"; else say "FAIL door $room: front is: $top"; cat /tmp/start.txt; fi
  key 4; settle 2
done
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 | sed 's/^/LOG /' | tee -a "$OUT/result.txt"
