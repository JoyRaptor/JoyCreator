# The strip at the very bottom of the screen, with the same card over every room (12-24).
# limit: 2100
# A window that fills the screen and leaves the phone's bars to the phone gets them in the phone's own colour. Stock Android's
# is black, so nothing shows there; the Note 9's is near white (242). So this emulator is first given the Note 9's colour (a
# small overlay for SystemUI, throwaway emulator only), then every room is opened, bare and under a card, with the gesture
# line the owner uses and with three buttons.
# Shots: <mode>_<room>.png and <mode>_<room>_card.png; result.txt says PASS or FAIL per shot from the strip's own pixels.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"; : > "$R"
say() { echo "$*" | tee -a "$R"; }

pale_bars() {
    local w=/tmp/palebars bt aj i dir
    mkdir -p $w/res/values
    bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); aj=$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1)
    cat > $w/AndroidManifest.xml <<'X'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="cc.joycreator.test.palebars">
  <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="29"/>
  <overlay android:targetPackage="com.android.systemui" android:isStatic="true" android:priority="999"/>
  <application android:hasCode="false"/>
</manifest>
X
    echo '<resources><color name="system_bar_background_opaque">#fff2f2f2</color></resources>' > $w/res/values/c.xml
    "$bt/aapt2" compile --dir $w/res -o $w/res.zip && "$bt/aapt2" link -I "$aj" --manifest $w/AndroidManifest.xml -o $w/o.apk $w/res.zip || return 1
    [ -f $w/k.jks ] || keytool -genkeypair -keystore $w/k.jks -storepass android -alias a -keyalg RSA -dname CN=t -validity 30 >/dev/null 2>&1
    "$bt/zipalign" -f 4 $w/o.apk $w/PaleBars.apk && "$bt/apksigner" sign --ks $w/k.jks --ks-pass pass:android $w/PaleBars.apk || return 1
    adb shell setenforce 0
    adb shell ls -d /product/overlay /system/product/overlay /vendor/overlay /odm/overlay
    dir=$(adb shell 'for d in /product/overlay /vendor/overlay /odm/overlay; do [ -d $d ] && echo $d && break; done' | tr -d '\r'); echo "overlays live in '$dir'"
    [ -n "$dir" ] || return 1
    # what is there already is kept: a copy, then a memory disk over it with the copy and ours
    adb shell "mkdir -p /data/local/tmp/vo; cp -a $dir/. /data/local/tmp/vo/; mount -t tmpfs tmpfs $dir && cp -a /data/local/tmp/vo/. $dir/; chmod 755 $dir; mkdir -p $dir/PaleBars" || return 1
    adb push $w/PaleBars.apk "$dir/PaleBars/PaleBars.apk" && adb shell "chmod 755 $dir/PaleBars; chmod 644 $dir/PaleBars/PaleBars.apk; ls -lR $dir | head -40"
    adb shell "setprop sys.boot_completed 0; stop; start"
    for i in $(seq 1 60); do
        [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell service check package | grep -q ': found' && break
        sleep 3
    done
    sleep 20; adb shell wm dismiss-keyguard; adb shell input keyevent 82; sleep 3
    adb shell cmd overlay list
}
pale_bars > "$OUT/palebars.txt" 2>&1; tail -12 "$OUT/palebars.txt"
grep -q "\[x\] cc.joycreator.test.palebars" "$OUT/palebars.txt" && say "INFO the bars are the Note 9's colour here" || say "FAIL setup: the emulator kept its own black bars, a pale strip cannot show"

python3 -c "import PIL" 2>/dev/null || pip3 install -q pillow
# strip <png>: how light the bottom strip is, away from the gesture line and the three buttons
strip() {
    python3 - "$1" <<'P'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB"); w, h = im.size
p = [im.getpixel((x, h - 4)) for x in (6, w // 12, w // 8, w - w // 8, w - w // 12, w - 6)]
print("%d %s" % (sorted(max(q) for q in p)[len(p) // 2], p[1]))
P
}
check() {   # check <shot name>
    local f="$OUT/$1.png" v
    adb exec-out screencap -p > "$f"; [ -s "$f" ] || { rm -f "$f"; dead_device "$1"; }
    v=$(strip "$f")
    case "$1" in *_joybrush) say "INFO $1: $v (the page itself, white to the edge)"; return;; esac
    [ "${v%% *}" -gt 90 ] && say "FAIL $1: the strip is pale, $v" || say "PASS $1: $v"
}
room() {   # room <name> <component> [extras]
    local n="$1" c="$2"; shift 2
    adb shell am start -W -n "$PKG/$c" "$@" >/dev/null 2>&1; settle 11
    tap_text "Got it" >/dev/null 2>&1; settle 1
    check "${MODE}_$n"
    adb logcat -c
    adb shell am broadcast -n "$PKG/com.fadcam.ui.dialogkit.CardOverReceiver" >/dev/null 2>&1
    wait_for "Test card" 45 && settle 2 || say "FAIL ${MODE}_$n: no card came up"
    check "${MODE}_${n}_card"
    adb shell am force-stop "$PKG"; settle 1
}
rooms() {
    room lobby com.fadcam.MainActivity
    room library com.fadcam.MainActivity --es open_overlay library
    room settings com.fadcam.MainActivity --es open_overlay settings
    room capture com.fadcam.MainActivity --ei navigate_to_tab 0
    room studio com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test "'TEST bars'"
    room joybrush cc.joycreator.joybrush.android.JoyBrushActivity
    room drawings cc.joycreator.joybrush.android.library.DrawingsActivity
    room musicscape com.fadcam.vislab.room.VisLabActivity --ez vislab_still true
    room titlescreen cc.joycreator.textlab.TextLabActivity
    room avatar cc.joycreator.avatar.AvatarRoomActivity
    room sprite com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity --es mode clips --es run T
    room joybot com.fadcam.ui.faditor.ai.ChatAssistantActivity
}
through_intro; settle 3
adb shell am force-stop "$PKG"
MODE=line; adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural; settle 6
rooms
# the search palette over the lobby is a window of its own
adb shell am start -W -n "$PKG/com.fadcam.MainActivity" >/dev/null 2>&1; settle 9
tap_text "Search" >/dev/null 2>&1; settle 3; key KEYCODE_ESCAPE; settle 1; check line_search; adb shell am force-stop "$PKG"
MODE=three; adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; settle 6
rooms
adb logcat -d -s AndroidRuntime:E | tail -20 > "$OUT/crashes_seen.txt"
echo "$(grep -c ^PASS "$R") passed, $(grep -c ^FAIL "$R") failed"
