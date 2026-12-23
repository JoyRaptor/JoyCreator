# Earlier versions, as a person meets them (12-22): draw, leave the app to die, draw again, then go back in three
# touches (Joybot, Earlier versions, the version). Also: killed in the middle of a stroke.
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
size=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}
room() { adb shell am force-stop "$PKG" >/dev/null 2>&1; adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 15; }
# The software GPU draws the ink brush blank, so the walk paints with Soft air.
soft_air() { tap_text "tap again for the brushes"; settle 4; tap_text "Soft air"; settle 3; dump brushes_$1; key KEYCODE_BACK; settle 3; }
files() { echo "-- $1"; adb shell "cd /sdcard/Android/data/$PKG/files/joybrush && ls -l . recent/*" | tr -d '\r' | tee "$OUT/files_$1.txt"; }

room
soft_air one
shot 1_start; dump start
adb shell input swipe $((W * 3 / 10)) $((H * 35 / 100)) $((W * 7 / 10)) $((H * 35 / 100)) 700
settle 40; shot 2_one_stroke; files one
room
shot 3_reopened
dump reopened
adb shell input swipe $((W * 3 / 10)) $((H * 55 / 100)) $((W * 7 / 10)) $((H * 55 / 100)) 700
settle 40; shot 4_two_strokes; files two

tap_text "Joybot — ask it" || echo "RESULT FAIL no Joybot button"
settle 3; shot 5_joybot; dump joybot
tap_text "Earlier versions" || tap_text "Go back to how this drawing looked" || echo "RESULT FAIL no Earlier versions row"
settle 4; shot 6_versions; dump versions
tap_text "Go back to the drawing as it was" || echo "RESULT FAIL no version to tap"
settle 12; shot 7_went_back; files back

# killed in the middle of a stroke
( adb shell input swipe $((W * 3 / 10)) $((H * 70 / 100)) $((W * 7 / 10)) $((H * 75 / 100)) 6000 ) &
sleep 3; adb shell am force-stop "$PKG"; wait
room
shot 8_after_kill_mid_stroke; files after_kill
adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -300 > "$OUT/versions-logcat.txt"
grep -E "FATAL" "$OUT/versions-logcat.txt" && echo "RESULT FAIL crashed" || echo "no crash"
