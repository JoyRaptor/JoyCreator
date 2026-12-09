# SHELL-20 + STU-1n (12-09): the live pill opens a running export when tapped, shows its percent, and a dead export
# process makes every screen say the export failed (the editor offers Retry) instead of "Exporting" forever.
# The export process is frozen with SIGSTOP so a short picture export stays "running" as long as the checks need,
# then killed with SIGKILL the way the 12-09 Kaleidoscope driver abort killed it. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tr -d '\r'; }
say() { echo "$*" | tee -a "$OUT/result.txt"; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-30}"; }
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
expid() { adb shell pidof "$PKG:export" | tr -d '\r '; }
sig() {   # sig <signal> <pid>: as the app itself (debug build), else as root
    adb shell run-as "$PKG" kill "-$1" "$2" 2>/dev/null || adb shell su 0 kill "-$1" "$2" 2>/dev/null
}
to_lobby() { adb shell am start -n "$PKG/com.fadcam.MainActivity" >/dev/null; settle 5; }
pill_text() { dump; python3 - <<'PY'
import re, xml.etree.ElementTree as ET
t = ET.parse('/tmp/ui.xml')
for n in t.iter('node'):
    s = n.get('text') or ''
    if re.match(r'^(Exporting|Export (finished|failed))', s): print(s); break
PY
}

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
seed_picture_project || { say "FAIL setup: no picture project"; exit 0; }
settle 3; shot project

# 1. start an export, freeze its process once some progress has been sent
tap 953 47   # the export icon (top bar, right of the title); a text match landed on the lobby (run 48394165058)
settle 4; shot export_sheet; texts export_sheet 50
tap_text "Export Now" || tap_text "=Export" || tap_text "Export video" || tap_text "Start export" || tap_text "=Save"
PID=""
for i in $(seq 1 40); do PID=$(expid); [ -n "$PID" ] && break; sleep 0.5; done
[ -n "$PID" ] || { say "FAIL setup: no :export process"; texts no_export 40; exit 0; }
sleep 3
sig STOP "$PID"; echo "froze :export pid $PID"
shot editor_exporting

# 2. the lobby shows the pill with a percent
to_lobby; shot lobby_pill
P=$(pill_text); echo "pill: '$P'"
case "$P" in
    Exporting*%) say "PASS pill shows the export with its percent: $P" ;;
    Exporting*)  say "LOOK pill shows the export but no percent: '$P' (lobby_pill.png)" ;;
    *)           say "FAIL no export pill in the lobby: '$P' (lobby_pill.png)"; texts lobby 40 ;;
esac

# 3. tapping the running pill opens the exporting project
tap_text "Exporting" >/dev/null 2>&1; settle 5; shot pill_tapped
F=$(front); echo "front after tap: $F"
case "$F" in *FaditorEditorActivity*) say "PASS tap on the running pill opens the editor" ;;
             *) say "FAIL tap on the running pill did not open the editor: $F (pill_tapped.png)" ;; esac

# 4. a frozen (alive) export is not called dead
to_lobby; settle 9
P=$(pill_text)
case "$P" in Exporting*) say "PASS an alive export stays 'Exporting' past the watch's two looks: $P" ;;
             *) say "FAIL the pill changed while the export process was alive: '$P'" ;; esac

# 5. back in the editor, kill the export process: the editor says it failed and offers Retry
tap_text "Exporting" >/dev/null 2>&1; settle 5
sig KILL "$PID"; echo "killed :export pid $PID"
settle 12; shot editor_after_kill; texts editor_after_kill 40
if has "stopped unexpectedly"; then say "PASS editor says the export stopped unexpectedly"; else say "FAIL editor shows no failure after the export process died (editor_after_kill.png)"; fi
if has "Retry"; then say "PASS editor offers Retry"; else say "FAIL no Retry offered (editor_after_kill.png)"; fi
key 4; settle 2

# 6. the lobby's pill says failed, and a tap hides it
to_lobby; shot lobby_failed
P=$(pill_text)
case "$P" in "Export failed"*) say "PASS lobby pill says the export failed: $P" ;;
             *) say "FAIL lobby pill after the death: '$P' (lobby_failed.png)" ;; esac
tap_text "Export failed" >/dev/null 2>&1; settle 3; shot lobby_dismissed
P=$(pill_text)
[ -z "$P" ] && say "PASS tap hides the failed pill" || say "FAIL pill still up after a tap: '$P'"

adb logcat -d | grep -E "EXPORT_FAILURE|ExportDeath|FATAL|AndroidRuntime" | tail -20
echo "script done"
