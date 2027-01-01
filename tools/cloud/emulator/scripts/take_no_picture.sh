# What a take without a picture looks like to a person (CAP-emptysound, CAP-shortlost): five made files lie among the camera's takes, a
# whole film for comparison, sound alone in two forms, only a film's head, and an empty file. Their cards in the Library, what a tap on
# each does, and what Studio makes of each. Nothing is judged but a crash; the pictures are for looking. The files go again. Emulator only.
# limit: 900
. "$HERE_LIB/lib_owed.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
# The phone's own shell splits words at spaces, and a film's name has spaces: every word goes over in quotes.
door() { adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room $(printf " '%s'" "$@")" >/dev/null; }
words() { python3 - <<'END'
import re
s = open("/tmp/ui.xml", encoding="utf-8", errors="replace").read()
print(" | ".join(dict.fromkeys(t for t in re.findall(r'(?:text|content-desc)="([^"]+)"', s)))[:900])
END
}
BACK="/sdcard/Android/data/$PKG/files/Joy Creator/Camera/Back"
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
bash "$HERE_LIB/no_picture_films.sh" /tmp/nopic | tee -a "$OUT/result.txt"
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p; done
through_intro; settle 5
adb shell "mkdir -p '$BACK'"
put() { adb push "/tmp/nopic/$1.mp4" "/data/local/tmp/$1.mp4" >/dev/null && adb shell "cp /data/local/tmp/$1.mp4 '$BACK/$2.mp4' && rm /data/local/tmp/$1.mp4"; }
put both        "Camera 2026-12-31 20.01"
put empty_track "Camera 2026-12-31 20.02"
put no_track    "Camera 2026-12-31 20.03"
put opening     "Camera 2026-12-31 20.04"
put nothing     "Camera 2026-12-31 20.05"
adb shell "ls -l '$BACK'" | tr -d '\r' | tee -a "$OUT/result.txt"
adb logcat -c
door library; settle 20; shot library; dump library
say "INFO the Library says: $(words)"
for n in 1 2 3 4 5; do
    name="Camera 2026-12-31 20.0$n"
    door library; settle 8; dump "before_$n"
    grep -qF "$name" /tmp/ui.xml && say "INFO $n has a card" || say "INFO $n has NO card in view"
    tap_text "=$name" >/dev/null 2>&1; settle 7; shot "tapped_$n"; dump "tapped_$n"
    say "INFO $n tapped: $(words)"
    adb shell input keyevent KEYCODE_BACK; settle 3
done
for n in 1 2 3 4 5; do
    door studio-new --es name "no picture $n" --es video "$BACK/Camera 2026-12-31 20.0$n.mp4"; settle 18; shot "studio_$n"; dump "studio_$n"
    say "INFO $n in Studio: $(words)"
    adb shell input keyevent KEYCODE_BACK; settle 4
done
adb logcat -d > "$OUT/log.txt"
if grep -q "FATAL EXCEPTION" "$OUT/log.txt"; then say "FAIL the app crashed: $(grep -m1 -A3 'FATAL EXCEPTION' "$OUT/log.txt" | tr '\n' ' ')"; else say "PASS no crash"; fi
for n in 1 2 3 4 5; do adb shell "rm -f '$BACK/Camera 2026-12-31 20.0$n.mp4'"; done
say "INFO script done"
