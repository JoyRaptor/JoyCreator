# Studio edge hunt: does a 4K clip show its picture? Opened alone, after a small clip, and played.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
vid big 3840x2160 4; vid mid 1920x1080 4; vid tiny 64x64 3
look() {   # <name> <clips>
    proj "TEST-$1" "{\"clips\":[$2]}"
    adb logcat -c; C0=0; open_studio "TEST-$1"; see "$1_opened"; settle 25; see "$1_after40s"
    tap_text "=Play" >/dev/null 2>&1 || tap_text btn_play >/dev/null 2>&1; settle 2; see "$1_playing"; settle 8; see "$1_played"
    adb logcat -d | grep -E "PlaybackException|Decoder init failed|NO_EXCEEDS|OutOfMemory|MediaCodec.*[Ee]rror|ExoPlayerImplInternal" | head -8 | tee -a "$RES"
    calm "$1"; adb shell am force-stop $PKG; settle 2
}
look big 'c("big",4000,0)'
look mid 'c("mid",4000,0)'
look big_after_tiny 'c("tiny",3000,0),c("big",4000,1)'
