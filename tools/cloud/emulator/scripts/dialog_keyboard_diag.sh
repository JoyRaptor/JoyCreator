# Throwaway: what the pop-up's window is told when the keyboard is up (frames, insets, flags).
adb shell settings put secure show_ime_with_hard_keyboard 1
for k in name sheet_name; do
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" >/dev/null
    settle 7
    dump
    xy=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -E "^(Chorus drop|Beach walk)" | grep -oE "\([0-9, ]+\)" | tr -d '()' | awk -F', ' '{print int(($1+$3)/2), int(($2+$4)/2)}' | head -1)
    adb shell input tap $xy
    settle 5
    adb shell dumpsys window windows > "$OUT/windows_$k.txt"
    adb shell dumpsys window | grep -E "mCurrentFocus|mInputMethodTarget|mInputMethodWindow" > "$OUT/focus_$k.txt"
    shot "$k"
done
exit 0
