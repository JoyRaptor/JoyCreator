# The Lobby's and the Library's first five minutes on a fresh install (tools/cloud/emulator/lobfirst.py): what a stranger sees, and a toddler.
# Each walk clears the app first, writes into its own folder, and a fault in one does not stop the next.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
BASE="$OUT"; bad=0
for w in recon library toddler; do
    export OUT="$BASE/$w"; mkdir -p "$OUT"
    python3 "$HERE_LIB/lobfirst.py" $w || bad=1
done
export OUT="$BASE"; cat "$BASE"/*/result.txt > "$BASE/result.txt"
[ "$bad" = 0 ]
