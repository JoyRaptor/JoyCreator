# DLG-a: one shot per DialogKind (33 kinds, kit_<kind> on the debug bench) and each toast kind, upright.
# Shots: kit_<kind>.png, toast_<kind>.png. Emulator API/shape per the profile; toasts shot 2 s after they appear.
snap() { local f="$OUT/$1.png"; adb exec-out screencap -p > "$f"; echo "snap $f ($(stat -c %s "$f") bytes)"; [ -s "$f" ] || { rm -f "$f"; dead_device "snap $1"; }; }
adb logcat -c
for k in kit_help kit_welcome kit_result kit_notice kit_export kit_working kit_tracking kit_transcribe kit_ai_job kit_permission_mic; do
  adb shell am force-stop "$PKG"
  adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" --es side 0 >/dev/null
  settle 7
  snap "$k"
done
adb shell am force-stop "$PKG"
adb logcat -d -s DialogBench AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
exit 0
