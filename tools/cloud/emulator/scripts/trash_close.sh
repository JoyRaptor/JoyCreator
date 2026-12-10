# STU-4c (12-09): Library > Recently deleted, then close it. OverlayNavUtil.dismiss used to hide the whole overlay while
# popping one level, which left a bare lobby with the Library still in the back stack. It should land back on the
# Library. Checked with the screen's own back button and with the system Back key. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
# MainActivity is not exported: the emulator shell is rooted, so fall back to su when plain am refuses (classic_doors.sh).
main_start() {
    adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" 2>&1 | grep -q -i "error\|exception" \
        && adb shell su 0 am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null 2>&1
    return 0
}
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-30}"; }
open_trash() {
    main_start --es open_overlay library; settle 6
    tap_text "Sort, view and more" >/dev/null 2>&1; settle 3
    # the options sheet names the row "Trash" (run 48414675634 looked for "Recently deleted" and never opened it)
    tap_text "=Trash" >/dev/null 2>&1 || tap_text "Recently deleted" >/dev/null 2>&1; settle 5
}
on_library() { has "Sort, view and more"; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest   # choose_folder goes one level into it (run 48409564443 stopped without)
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3

# 1. the screen's own back arrow
open_trash; shot trash_open; texts trash_open 40
if on_library; then say "FAIL setup: Trash did not open over the Library"; exit 0; fi
tap_text "Back" >/dev/null 2>&1 || tap_text "Navigate up" >/dev/null 2>&1 || tap_text "arrow_back" >/dev/null 2>&1 \
    || tap_text "Close" >/dev/null 2>&1 || say "LOOK no back button found by name"
settle 4; shot after_trash_back; texts after_trash_back 40
if on_library; then say "PASS screen back from Recently deleted lands on the Library"
else say "FAIL screen back from Recently deleted did not land on the Library"; fi
key 4; settle 4; shot after_library_back
if on_library; then say "FAIL Back on the Library stayed on the Library (a ghost level)"
else say "PASS Back on the Library closes it"; fi

# 2. the system Back key
open_trash; shot trash_open_2
key 4; settle 4; shot after_trash_key
if on_library; then say "PASS system Back from Recently deleted lands on the Library"
else say "FAIL system Back from Recently deleted did not land on the Library"; fi
key 4; settle 4
if on_library; then say "FAIL second Back stayed on the Library"; else say "PASS second Back closes the Library"; fi
