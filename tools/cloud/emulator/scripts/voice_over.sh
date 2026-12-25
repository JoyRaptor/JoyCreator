# Recording a voice over a film in Studio, against the phone itself: the microphone refused once and for good, a call that
# takes it in the middle, the app killed in the middle (over a film, and in a brand-new sound), headphones, a full phone.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media; vid film 1280x720 40
FILM='{"clips":[c("film",40000,0)]}'
MIC=android.permission.RECORD_AUDIO
takes() { project_json "$1" | python3 -c "import sys,json
try:
    t=json.load(sys.stdin)['timeline']; print(len(t.get('audioClips',[])), [(a.get('offsetMs'),a.get('inPointMs'),a.get('sourceDurationMs')) for a in t.get('audioClips',[])])
except Exception as e: print('UNREADABLE', e)"; }
want() { local got; got="$(takes "$1")"; echo "$3: $got"; case "$got" in "$2 "*) echo "PASS $3" ;; *) say "FAULT $3: expected $2 take(s)" ;; esac; }
home() { key 3; settle 3; }
notes() { adb shell run-as $PKG ls files/faditor_audio 2>/dev/null | tr '\r\n' '  '; echo; }

echo "######## a call takes the microphone"
proj TEST-voice "$FILM"; adb logcat -c; C0=0
adb shell pm grant $PKG $MIC; adb shell cmd appops get $PKG RECORD_AUDIO
open_studio TEST-voice; tap_text btn_voiceover; settle 5; shot call_before
adb emu gsm call 5550100; settle 3; shot call_ringing; adb emu gsm accept 5550100; settle 6; shot call_taken; adb emu gsm cancel 5550100; settle 5; see call_after
calm "a call in a take"; tap_text btn_voiceover >/dev/null; settle 3; tap_text btn_voiceover >/dev/null; settle 3; see call_next_take
home; echo "after the call and one more take:"; takes TEST-voice; notes

echo "######## killed in the middle"
proj TEST-kill "$FILM"; adb logcat -c; C0=0; open_studio TEST-kill
tap_text btn_voiceover; settle 7; shot kill_recording; notes
adb shell am force-stop $PKG; settle 2; want TEST-kill 0 "on the disk after the kill"; notes
open_studio TEST-kill; shot kill_back_at_once; settle 3; see kill_back; calm "reopened after a kill in a take"; home
want TEST-kill 1 "the take is back"; notes
open_studio TEST-kill; settle 3; home; want TEST-kill 1 "and only once"
adb shell am force-stop $PKG; settle 2; open_studio TEST-kill; tap_text btn_undo; settle 3; home; want TEST-kill 0 "one Undo takes it out"
open_studio TEST-kill; settle 3; home; want TEST-kill 0 "and it stays out"

echo "######## a full phone"
proj TEST-full "$FILM"; adb logcat -c; C0=0; open_studio TEST-full; tap_text btn_voiceover; settle 5
FREE=$(adb shell df /data | tail -1 | awk '{print $4}' | tr -d '\r'); echo "free kB: $FREE"
adb shell "fallocate -l $(( (FREE - 9000) * 1024 )) /data/local/tmp/TEST_fill"; adb shell df /data | tail -1
settle 2; shot full_said; settle 3; see full_ended; calm "a full phone in a take"
tap_text btn_voiceover; settle 1; shot full_not_begun; home; echo "in the project while there is no room to write it: $(takes TEST-full)"
adb shell rm -f /data/local/tmp/TEST_fill; settle 2; open_studio TEST-full; see full_reopened; home; want TEST-full 1 "still there"

echo "######## headphones out"
proj TEST-head "$FILM"; adb logcat -c; C0=0; open_studio TEST-head; tap_text btn_voiceover; settle 4
adb root >/dev/null 2>&1; settle 4; adb shell am broadcast -a android.media.AUDIO_BECOMING_NOISY >/dev/null 2>&1; settle 2; shot head_out; tap_text btn_voiceover; settle 3; see head_after; calm "headphones out"
home

echo "######## the microphone refused"
proj TEST-voice "$FILM"; adb logcat -c; C0=0
adb shell pm revoke $PKG $MIC; settle 2; open_studio TEST-voice
tap_text btn_voiceover; settle 3; see ask_first
tap_text "Deny" || tap_text "Don" || say "no question for the microphone"; settle 1; shot refused_once; settle 2
tap_text btn_voiceover; settle 3; see ask_second; tap_text "ask again" || tap_text "Deny" || true; settle 1; shot refused_for_good; settle 3
tap_text btn_voiceover; settle 1; shot refused_third; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -o "allowed to use the microphone[^\"]*\|Open settings" | head -3
calm "the microphone refused"
home
