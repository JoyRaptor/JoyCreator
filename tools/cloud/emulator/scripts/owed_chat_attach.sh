# W1-P071: a video and a sound attached in Joybot's chat.
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10   # run.sh turns the picker off
python3 - <<'PY'
import math, struct, wave
w = wave.open("/tmp/owedtone.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
w.writeframes(b"".join(struct.pack("<h", int(3000 * math.sin(i * 0.13))) for i in range(16000 * 3))); w.close()
PY
adb shell mkdir -p /sdcard/Download
adb push /tmp/owedtone.wav /sdcard/Download/owedtone.wav >/dev/null
adb shell screenrecord --time-limit 4 /sdcard/Download/owedclip.mp4
for f in owedtone.wav owedclip.mp4; do adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Download/$f" >/dev/null; done
settle 5
pick_in_picker() {
    listing picker 30
    if ! has "$1"; then tap_text "Show roots" >/dev/null 2>&1 || tap 70 110; settle 3
        tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 4; fi
    has "$1" || return 1
    tap_text "$1" >/dev/null 2>&1
}
# a sound is kept in the Joy Creator folder, so choose one first
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
launch_app; settle 8; tap_text "=Got it" >/dev/null 2>&1
choose_folder || fail "P071 setup: no folder chosen"
seed_project TEST-p071 "TEST p071" "$three_titles"
open_studio TEST-p071
tap_text btn_ai_assistant >/dev/null 2>&1; settle 6; shot p071_chat
attach() {   # <chooser row y> <file> <name for pictures>
    tap_text chat_attach >/dev/null 2>&1; settle 4; shot "p071_${3}_chooser"
    tap 250 "$1"; settle 8; shot "p071_${3}_picker"
    pick_in_picker "$2" || return 1
    settle 20; shot "p071_${3}_attached"; listing "p071_${3}" 60
}
if attach 1888 owedclip.mp4 video; then
    has "shown as" && pass "P071 an attached video is shown to the AI as frames" || fail "P071 no frames after attaching a video"
else fail "P071 could not pick the video"; fi
if attach 1984 owedtone.wav sound; then
    has "Kept the sound" && pass "P071 an attached sound is kept" || fail "P071 no word about the sound"
else fail "P071 could not pick the sound"; fi
adb shell "ls -lR /sdcard/Joy* 2>/dev/null | grep -i owed; run-as $PKG find files -name '*owed*' 2>/dev/null"
