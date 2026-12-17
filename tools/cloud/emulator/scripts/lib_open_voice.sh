# LIB-v1..v5 (owner 12-17: "I couldn't share it directly after recording", the Library slow to show it, tapping it gave
# Android's "open with" chooser, "it would be nice if our app was recognized as one that could open all these things",
# "easily rename it and know where it is and move it"). A real Joy Creator folder; the voice recorder records a short
# take (the emulator's mic is silent) and stops.
#   V. The saved view: the recording is one sound file (app storage and the folder), Share opens the share sheet (not
#      tapped), Library opens the Library at its card.
#   L. The Library shows it as ONE card, at once (the folder copy tells the Library within 2 s; its first paint has it),
#      and no card for its pieces (part-001, voice.json).
#   P. Tapping the card plays it in Joy Creator's own player, never Android's chooser.
#   R. The Library sheet renames it and moves it to the top of the folder; the files follow.
#   O. Joy Creator is in other apps' "Open with" for sounds, videos and pictures, and a sound handed over plays in our
#      player at once.
# Sourced by run.sh. The system share sheet and chooser are never tapped (Back closes them).
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/lib_app.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "LIB_V: $PASSN passed, $FAILN failed"; adb shell am force-stop "$PKG"; [ "$FAILN" = 0 ]; exit $?; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3 4; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
at() { local b; b=$(python3 "$HERE_LIB/uia.py" list "$OUT/ui_$1.xml" 2>/dev/null | grep -m1 -F "$2" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),'); [ -n "$b" ] || return 1; set -- $b; tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
since() { adb logcat -d -v epoch | awk -v t0="$1" '$1 + 0 >= t0'; }
now() { adb shell date +%s | tr -d '\r'; }
for p in RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE READ_MEDIA_AUDIO; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2

# ── V: record a short take, stop, the saved view ────────────────────────────────────────────────────────────────────
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
tap_text "Hide the picture" >/dev/null 2>&1; settle 2
tap_text "Record sound only" >/dev/null; settle 3
dump cap_audio >/dev/null
at cap_audio "| Record |"; settle 4
at cap_audio "| Record |"; settle 3                     # pause, so the still screen can be read
T_STOP=$(now)
has_soon cap_paused "Stop and save" && tap_text "Stop and save" >/dev/null
settle 5
shot saved_view
TAKE=$(adb shell "run-as $PKG sh -c 'ls files/voice 2>/dev/null'" | tr -d '\r' | tail -1)
echo "take folder: ${TAKE:-none}"
[ -n "$TAKE" ] || { result "a voice take was saved" 0; finish; }
APPSIDE=$(adb shell "run-as $PKG sh -c 'ls \"files/voice/$TAKE\"'" | tr -d '\r')
echo "$APPSIDE"
echo "$APPSIDE" | grep -qxF "$TAKE.wav" && result "V: the recording is one sound file in the app ($TAKE.wav)" 1 \
    || result "V: the recording is one sound file in the app" 0
THERE=$(adb shell "ls -R $FOLDER" | tr -d '\r' | grep -F "$TAKE")
echo "in the folder: $THERE"
REC_DIR=$(adb shell "find $FOLDER -type d -name '$TAKE'" | tr -d '\r' | head -1)
echo "folder copy: ${REC_DIR:-none}"
[ -n "$REC_DIR" ] && adb shell "ls '$REC_DIR'" | tr -d '\r' | grep -qxF "$TAKE.wav" \
    && result "V: the sound file is in the Joy Creator folder beside its pieces" 1 \
    || result "V: the sound file is in the Joy Creator folder beside its pieces" 0
has_soon saved_row "Send this recording to another app" && has saved_row "Start a Studio project with this recording" \
    && has saved_row "Show this recording in the Library" \
    && result "V: the saved view has Share, Studio and Library" 1 || result "V: the saved view has Share, Studio and Library" 0

# Share: the system share sheet opens (never tapped; Back closes it)
T_SH=$(now)
tap_text "Send this recording to another app" >/dev/null; settle 4
shot share_sheet
FR=$(front); echo "front after Share: $FR"
echo "$FR" | grep -q -i -E "Chooser|Resolver|IntentResolver" && since "$T_SH" | grep -q "VoiceShareRow: share $TAKE.wav" \
    && result "V: Share opens Android's share sheet with the recording's sound file" 1 \
    || result "V: Share opens Android's share sheet with the recording's sound file ($FR)" 0
key 4; settle 3

# ── L: the Library knows at once ────────────────────────────────────────────────────────────────────────────────────
SOUND_AT=$(since "$T_STOP" | grep -m1 "sound file: $TAKE.wav" | sed -E 's/^ *([0-9]+)\.([0-9]{3}).*/\1\2/')
PLACED_AT=$(since "$T_STOP" | grep -m1 -E "placed .*$TAKE.wav" | sed -E 's/^ *([0-9]+)\.([0-9]{3}).*/\1\2/')
echo "sound file written at ${SOUND_AT:-?}, Library told at ${PLACED_AT:-?}"
if [ -n "$SOUND_AT" ] && [ -n "$PLACED_AT" ]; then
    D=$((PLACED_AT - SOUND_AT)); OK=0; [ "$D" -le 2000 ] && OK=1
    result "L: the Library is told of the new recording within 2 s of saving (${D} ms)" "$OK"
else
    result "L: the Library is told of the new recording" 0
fi

T_LIB=$(now)
tap_text "Show this recording in the Library" >/dev/null; settle 10
shot library_focus
FOCUS=$(since "$T_LIB" | grep -o "focus: folder:.*$TAKE.wav.* at [0-9]*" | tail -1)
echo "focus: ${FOCUS:-none}"
[ -n "$FOCUS" ] && result "V: Library opens the Library at the recording's card" 1 || result "V: Library opens the Library at the recording's card" 0
P1=$(since "$T_LIB" | grep -E " library *: paint: " | head -1 | sed -E 's/.*paint: ([0-9]+) cards, ([a-z]+).*/\1 \2/')
PN=$(since "$T_LIB" | grep -E " library *: paint: " | tail -1 | sed -E 's/.*paint: ([0-9]+) cards, ([a-z]+).*/\1 \2/')
echo "first paint: $P1; last paint: $PN"
[ -n "$P1" ] && [ "${P1%% *}" -ge "${PN%% *}" ] && result "L: the Library's first paint already has every card ($P1 / $PN)" 1 \
    || result "L: the Library's first paint already has every card ($P1 / $PN)" 0
dump lib_cards >/dev/null
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "voice|part-0" | head -8
PIECES=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -c -E "part-0[0-9]+|voice\.json|=voice")
ONE=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$TAKE")
[ "$PIECES" = 0 ] && [ "$ONE" -ge 1 ] && result "L: one card for the recording, none for its pieces" 1 \
    || result "L: one card for the recording, none for its pieces ($ONE named, $PIECES pieces)" 0

# ── P: the card plays in our player ─────────────────────────────────────────────────────────────────────────────────
T_P=$(now)
tap_text "$TAKE" >/dev/null || tap_text "part-001" >/dev/null; settle 6
shot tapped_card
FR=$(front); echo "front after tapping the card: $FR"
echo "$FR" | grep -q "com.fadcam.ui.player.PlayerActivity" && result "P: the recording plays in Joy Creator's own player" 1 \
    || result "P: the recording plays in Joy Creator's own player ($FR)" 0
echo "$FR" | grep -q -i -E "Chooser|Resolver" && result "P: no \"open with\" chooser" 0 || result "P: no \"open with\" chooser" 1
since "$T_P" | grep -E "PlayerActivity|LibraryOpener" | tail -4
key 4; settle 3

# ── R: rename and move from the Library's sheet ─────────────────────────────────────────────────────────────────────
hold_text "$TAKE" 1100 >/dev/null; settle 3
shot sheet
tap_text "=Rename" >/dev/null; settle 2
# the field opens with its name selected: typing replaces it
adb shell input text "TESTKitchen"; settle 6           # the emulator's keyboard lags: let it finish typing
key 66; settle 5                                         # Done on the keyboard renames (the same as the Rename pill)
REC_DIR_NOW=$(adb shell "ls '$REC_DIR'" | tr -d '\r')
echo "$REC_DIR_NOW"
NEWNAME=$(echo "$REC_DIR_NOW" | grep -m1 -E '^TESTK.*\.wav$')
echo "renamed to: ${NEWNAME:-nothing}"
[ -n "$NEWNAME" ] && ! echo "$REC_DIR_NOW" | grep -qxF "$TAKE.wav" \
    && result "R: Rename renames the recording's sound file (extension kept)" 1 || result "R: Rename renames the recording's sound file" 0
settle 4
hold_text "${NEWNAME%.wav}" 1100 >/dev/null; settle 3
T_M=$(now)
tap_text "=Move" >/dev/null; settle 4
shot move_sheet
TOPXY=$(since "$T_M" | grep -o "row 'Top of your Joy Creator folder[^']*' at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
[ -n "$TOPXY" ] && tap ${TOPXY%,*} ${TOPXY#*,} || tap_text "Top of your Joy Creator folder" >/dev/null
settle 5
TOPLS=$(adb shell "ls $FOLDER" | tr -d '\r')
echo "$TOPLS" | grep -qxF "$NEWNAME" && ! adb shell "ls '$REC_DIR'" | tr -d '\r' | grep -qxF "$NEWNAME" \
    && result "R: Move puts it at the top of the Joy Creator folder" 1 || result "R: Move puts it at the top of the Joy Creator folder" 0
shot moved
key 4; settle 2

# ── O: other apps' "Open with" ──────────────────────────────────────────────────────────────────────────────────────
for t in audio/wav video/mp4 image/png; do
    Q=$(adb shell cmd package query-activities --brief -a android.intent.action.VIEW -t "$t" -d "content://media/external/file/1" | tr -d '\r')
    echo "$Q" | grep -q "$PKG/com.fadcam.ui.player.OpenWithActivity" && result "O: Joy Creator is offered to open $t" 1 \
        || result "O: Joy Creator is offered to open $t" 0
done
adb pull "$FOLDER/$NEWNAME" /tmp/handed.wav >/dev/null 2>&1 || adb exec-out run-as "$PKG" cat "files/voice/$TAKE/$TAKE.wav" > /tmp/handed.wav
echo "test sound: $(stat -c %s /tmp/handed.wav 2>/dev/null) bytes"
adb push /tmp/handed.wav /sdcard/Music/TEST_handed.wav >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/TEST_handed.wav >/dev/null; settle 4
ID=$(adb shell content query --uri content://media/external/audio/media --projection _id:_display_name | tr -d '\r' | grep "TEST_handed" | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1)
echo "media id: ${ID:-none}"
# the media index may not take the pushed file on this emulator: hand the file's own link over instead
LINK="content://media/external/audio/media/$ID"; [ -n "$ID" ] || LINK="file:///sdcard/Music/TEST_handed.wav"
if [ -s /tmp/handed.wav ]; then
    T_O=$(now)
    adb shell am start -a android.intent.action.VIEW -d "$LINK" -t audio/wav \
        -n "$PKG/com.fadcam.ui.player.OpenWithActivity" --grant-read-uri-permission >/dev/null; settle 6
    shot open_with_player
    FR=$(front); echo "front after Open with: $FR"
    echo "$FR" | grep -q "com.fadcam.ui.player.PlayerActivity" && since "$T_O" | grep -q "OpenWith: open audio/wav" \
        && result "O: a sound handed over from another app plays in our player" 1 \
        || result "O: a sound handed over from another app plays in our player ($FR)" 0
    PLAYING=$(adb shell dumpsys media_session 2>/dev/null | grep -c "state=PlaybackState {state=3")
    since "$T_O" | grep -E "PlayerActivity|OpenWith" | tail -4
    echo "playing sessions: $PLAYING"
    key 4; settle 2
else
    result "O: a sound handed over from another app plays in our player (no test file)" 0
fi

# clean up only what this run made
[ -n "$NEWNAME" ] && adb shell rm -f "'$FOLDER/$NEWNAME'" /sdcard/Music/TEST_handed.wav
adb shell "run-as $PKG sh -c 'rm -rf files/voice'" >/dev/null 2>&1
adb logcat -d -s AndroidRuntime:E | tail -20
key 3
finish
