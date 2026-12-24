# JoyBrush's first five minutes on a fresh install, all five walks on one emulator (tools/cloud/emulator/jbfirst.py).
# Each walk clears the app first, writes into its own folder, and a fault in one does not stop the next.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
BASE="$OUT"; bad=0
for w in recon swatches artist pro toddler; do
    export OUT="$BASE/$w"; mkdir -p "$OUT"
    python3 "$HERE_LIB/jbfirst.py" $w || bad=1
done
export OUT="$BASE"; cat "$BASE"/*/result.txt > "$BASE/result.txt"
[ "$bad" = 0 ]
