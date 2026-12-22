# FILE-c: Space, "Move unused to Trash": made-up files; the one a project uses is not offered and stays.
. "$HERE_LIB/lib_owed.sh"
D=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p $D
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 3
choose_folder || fail "FILE-c setup: no folder chosen"
head -c 3000000 /dev/urandom > /tmp/t.bin
for f in TEST_unused_a.mp4 TEST_unused_b.wav TEST_used.mp4; do adb push /tmp/t.bin $D/$f >/dev/null; done
U="content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FJoyCreatorTest/document/primary%3ADocuments%2FJoyCreatorTest%2FTEST_used.mp4"
seed_project TEST-filec "TEST filec" '{"clips":[{"id":"TEST-c1","sourceUri":"'"$U"'","inPointMs":0,"outPointMs":3000,"sourceDurationMs":3000}],"rippleMode":"ripple"}'
files() { adb shell "find $D -type f | sort"; }
echo "--- before"; files
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 12
for i in 1 2 3 4 5; do has "Move unused to Trash" && break; swipe 540 1700 540 600 500; settle 2; done
shot st_space
tap_text "Move unused to Trash" >/dev/null 2>&1; settle 4; shot st_ask
listing st_ask 40
has "TEST_used.mp4" && fail "FILE-c the used file is offered" || pass "FILE-c the used file is not in the list"
tap_text "=Move to Trash" >/dev/null 2>&1 || tap_text "Move to Trash" >/dev/null 2>&1; settle 8; shot st_done
echo "--- after"; files | tee "$OUT/st_after.txt"
[ ! -e /nonexistent ] && { adb shell "[ -f $D/TEST_used.mp4 ] && [ ! -f $D/TEST_unused_a.mp4 ] && [ ! -f $D/TEST_unused_b.wav ] && echo ok" | grep -q ok \
    && pass "FILE-c both unused files left the folder, the used one stayed" || fail "FILE-c files after the move are wrong"; }
grep -c TEST_unused "$OUT/st_after.txt"
