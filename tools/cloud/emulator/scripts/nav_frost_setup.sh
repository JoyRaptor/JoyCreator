# DR2-e helper (12-11): turn Frost ON in Settings' own preference (studio_drawer / frost, default off), then stop the app so
# the next script (run it after this one, e.g. EMU_SCRIPT=nav_frost_setup,nav_palette) starts with Frost on.
# Frost blurs only on API 31+, so on the API 29 profile the shots stay sharp (the control).
. "$HERE_LIB/lib_app.sh"
through_intro
settle 3
cat > /tmp/studio_drawer.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="frost" value="true" />
</map>
XML
adb push /tmp/studio_drawer.xml /data/local/tmp/studio_drawer.xml >/dev/null
adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/studio_drawer.xml shared_prefs/studio_drawer.xml"
adb shell "run-as $PKG cat shared_prefs/studio_drawer.xml" | tee "$OUT/frost_pref.txt"
adb shell am force-stop "$PKG"
settle 2
echo "frost preference written"
exit 0
