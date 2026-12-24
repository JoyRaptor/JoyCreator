# Studio edge hunt, what is in the project: nothing, one frame, 200 clips, 4K beside tiny, tall and wide, a missing file, hard words.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-empty '{}'
proj TEST-oneframe '{"clips":[c("one",33)]}'
proj TEST-many '{"clips":[c("wide",1000,i) for i in range(200)]}'
proj TEST-mixed '{"clips":[c("big",2000,0),c("tiny",3000,1),c("tall",3000,2),c("strip",3000,3)]}'
proj TEST-missing '{"clips":[c("wide",2000,0),c("gone",2000,1),c("tall",2000,2)]}'
proj TEST-words '{"clips":[c("wide",4000)],"textOverlays":[t(1,"😀🎉👨‍👩‍👧‍👦🏳️‍🌈 party",0.15),t(2,"مرحبا بالعالم 123",0.32),t(3,"שלום עולם!",0.47),t(4,"Supercalifragilisticexpialidocious"*4,0.63),t(5,"line one\nline two\n\n\nline five",0.8)]}'
for p in empty oneframe many mixed missing words; do
    echo "######## $p"; adb logcat -c; C0=0; A0=0
    t0=$(date +%s); open_studio TEST-$p; echo "open $p took $(( $(date +%s) - t0 )) s (15 s of it is the wait)"
    see ${p}_open; calm "$p: opening"
    in_studio || { say "FAULT $p: the Studio did not stay open (front: $(front))"; continue; }
    tap_text btn_play_pause >/dev/null 2>&1; settle 5; see ${p}_played; calm "$p: playing"
    tap_text btn_play_pause >/dev/null 2>&1; settle 1
    swipe 800 1650 200 1650 200; settle 2; swipe 800 1650 200 1650 80; settle 3; see ${p}_scrolled; calm "$p: scrolling the timeline"
    case $p in empty|oneframe|missing|mixed|words) export_now $p 60; calm "$p: exporting";; esac
done
adb shell "find /sdcard/Documents/JoyCreatorTest -name '*.mp4' -exec ls -l {} \;"
