# PRIV-backup, the proof on an emulator: what a move to a new phone carries, held against tools/backup_inventory.txt.
# Android 12 or newer only (profile phone33). Sourced by run.sh; needs the rooted shell run.sh asks for.
#
#   1 the app is opened once and a small project is made; then every line of the list gets a made-up seed in its place:
#     each store of settings, each database, each folder under files/ and in the app's folder on shared storage. Every
#     value is made up ("made-up-for-the-test", code 000000); nothing here is or looks like a real secret.
#   2 a move: Android's local transport, told to act as a move (is_device_transfer=true), then "bmgr backupnow"
#   3 the app's data is cleared (an emulator, nobody's phone) and the move is restored
#   4 what came back is listed and compared with the list: "never" and "stays" must be gone, "travels" and "transfer" there
#   5 the app is opened on what came back
#   6 without the move parameter (the cloud backup's way) the backup must refuse, because android:allowBackup is false
#   7 only told, not counted: what Google's own move transport says, where the emulator has it
#
# Where the commands come from: "bmgr enable true", "bmgr transport com.android.localtransport/.LocalTransport",
# "settings put secure backup_local_transport_parameters" and "bmgr backupnow <package>" with its line
# "Package <package> with result: Success" are on Android's page "Test backup and restore". The value is_device_transfer=true
# is NOT on that page: it is a parameter of the local transport in Android's own source (Android 12 and newer). The page's
# own way for a move is Google's transport (step 7), which needs Google's services signed in. "bmgr restore <token> <package>"
# and "bmgr list sets" are bmgr's own, not on the page either.
# What this cannot say: what a phone maker's own moving tool does; a move of many GB; Android 12 itself (this is 13).
. "$HERE_LIB/lib_app.sh"
LIST=tools/backup_inventory.txt
DATA=/data/data/$PKG
EXT=/data/media/0/Android/data/$PKG/files
LOCAL=com.android.localtransport/.LocalTransport
D2D=com.google.android.gms/.backup.migrate.service.D2dTransport
ok=0; bad=0
pass() { ok=$((ok + 1)); echo "PASS $*"; }
fail() { bad=$((bad + 1)); echo "FAIL $*"; }
# The app put to rest WITHOUT "am force-stop": Android gives a force-stopped app no backup at all ("Backup is not
# allowed", the same words as a refusal), so a stopped app would prove nothing either way.
rest() {
    key KEYCODE_HOME; settle 2
    adb shell "am kill $PKG; for p in \$(pidof $PKG); do kill -9 \$p; done" >/dev/null 2>&1; settle 3
    echo "at rest: $(adb shell dumpsys package "$PKG" | tr -d '\r' | grep -o 'stopped=[a-z]*' | head -1), running: $(adb shell pidof "$PKG" | tr -d '\r')"
}
move_now() {   # move_now <name>: one "bmgr backupnow" with what Android wrote about it, into $OUT/<name>.txt and <name>_logcat.txt
    adb logcat -c
    ADB_TIMEOUT=300 adb shell bmgr backupnow "$PKG" | tr -d '\r' | tee "$OUT/$1.txt"
    adb logcat -d -v brief | grep -iE "backup|PFTBT|D2d|compat" | grep -ivE "GmsBackup|chimera" | tail -60 > "$OUT/$1_logcat.txt"
    grep -iE "$PKG|eligib|allowed|Ignoring|operation" "$OUT/$1_logcat.txt" | tail -8
}
door() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" "$@" >/dev/null; }
files_now() {   # files_now <name>: every file of the app, inside and on shared storage, into $OUT/<name>.txt
    { adb shell "cd $DATA 2>/dev/null && find . -type f" | sed 's#^\./#in/#'
      adb shell "cd $EXT 2>/dev/null && find . -type f" | sed 's#^\./#shared/#'; } | tr -d '\r' | sort > "$OUT/$1.txt"
    echo "$1: $(wc -l < "$OUT/$1.txt") files"
}

SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "Android API $SDK, package $PKG"
if [ "${SDK:-0}" -lt 31 ]; then
    echo "FAIL this walk needs Android 12 or newer (profile phone33): a move reads device-transfer only there. Nothing was tested."
    echo "RESULT backup_move: 0 passed, 1 failed"; exit 1
fi
[ "$(adb shell id -u | tr -d '\r')" = 0 ] || { echo "FAIL no rooted shell: the app's files cannot be seeded or listed. Nothing was tested."; echo "RESULT backup_move: 0 passed, 1 failed"; exit 1; }

echo "######## 1: the app once, a small project, then a seed for every line of the list"
start_clean
through_intro; settle 3
door -e room studio --es seed_test "TEST_move"; settle 14
rest
PROJECTS=$(adb shell "ls $DATA/files/faditor/projects 2>/dev/null" | tr -d '\r' | grep -c .)
echo "projects made in the app: $PROJECTS"
[ "$PROJECTS" -gt 0 ] && pass "1 a small project was made in the app" || fail "1 no project was made in the app (the seeds below still stand in for one)"
APPUID=$(adb shell stat -c %u "$DATA" | tr -d '\r')
echo "the app's user number: $APPUID"

python3 - "$LIST" "$PKG" "$DATA" "$EXT" "$OUT" <<'PY' || { echo "FAIL the list could not be read. Nothing was tested."; echo "RESULT backup_move: $ok passed, $((bad + 1)) failed"; exit 1; }
import json, sys
lst, pkg, data, ext, out = sys.argv[1:6]
MADE_UP = "made-up-for-the-test"
PREFS = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n%s</map>\n"
def one(name, value): return '    <string name="%s">%s</string>\n' % (name, value)
# The stores that must never travel get what they would really hold, made up: a joined phone, the remote's code, the
# computer's code, a lock entry. The others get one marker each.
SPECIAL = {
    "joy_fleet": one("me", "TESTphone0000") + one("cams", "[{&quot;id&quot;:&quot;TESTphone0001&quot;,&quot;name&quot;:&quot;TEST phone&quot;,&quot;secret&quot;:&quot;%s&quot;}]" % MADE_UP),
    "app_prefs": one("remote_pairing_code", "000000") + one("remote_auth_password_hash", MADE_UP) + one("remote_auth_sessions", "[]"),
    "joy_bridge": one("code", "000000"),
    "pin__preferences": one("pin__saved_locked_password", MADE_UP),
    "JoyTalkLink": one("kind", "TEST") + one("base", "http://localhost:1") + one("secret", MADE_UP),
    "JoyAiSecrets": one("api_key_enc", MADE_UP),
}
want, seeds = [], []          # (kind, name, verdict, the file that stands for it), (path on the phone, words)
for line in open(lst, encoding="utf-8"):
    parts = [p.strip() for p in line.split("|")]
    if line.lstrip().startswith("#") or len(parts) != 4 or parts[0] not in ("prefs", "database", "file", "external"):
        continue
    kind, name, verdict = parts[:3]
    if kind == "prefs":
        rel = "in/shared_prefs/%s.xml" % (pkg + "_preferences" if name == "(default)" else name)
        words = PREFS % (SPECIAL.get(name, "") + one("TEST_seed", MADE_UP))
    elif kind == "database":
        rel, words = "in/databases/" + name, "TEST"
    else:
        last = name.rsplit("/", 1)[-1]
        leaf = name if "." in last else name + "/TEST_seed.txt"      # a file by its name, a folder by a marker inside it
        rel, words = ("in/files/" if kind == "file" else "shared/") + leaf, MADE_UP
    want.append((kind, name, verdict, rel))
    seeds.append((rel, words))
# What no line of the list or the rules names must stay too, and so must the folders Android never carries.
for rel in ("in/files/TEST_unlisted/TEST_seed.txt", "in/databases/TEST_unlisted.db", "in/TEST_unlisted_root.txt",
            "shared/TEST_unlisted/TEST_seed.txt", "in/no_backup/TEST_seed.txt", "in/cache/TEST_seed.txt"):
    want.append(("unlisted", rel, "stays", rel))
    seeds.append((rel, MADE_UP))
json.dump(want, open(out + "/want.json", "w"))
sh = ["set -e"]
for rel, words in seeds:
    path = (data + "/" + rel[3:]) if rel.startswith("in/") else (ext + "/" + rel[7:])
    folder = path.rsplit("/", 1)[0]
    sh.append("mkdir -p '%s'" % folder)
    sh.append("cat > '%s' <<'SEED'\n%sSEED" % (path, words if words.endswith("\n") else words + "\n"))
open(out + "/seed.sh", "w", newline="\n").write("\n".join(sh) + "\n")
print("seeds: %d (%d lines of the list, 6 that no line names)" % (len(seeds), len(seeds) - 6))
PY
adb push "$OUT/seed.sh" /data/local/tmp/backup_seed.sh >/dev/null
adb shell "sh /data/local/tmp/backup_seed.sh && echo seeded" | tail -2
# The seeds were written by root: hand them to the app, as if it had written them.
adb shell "chown -R $APPUID:$APPUID $DATA/shared_prefs $DATA/files $DATA/databases $DATA/no_backup $DATA/cache $DATA/TEST_unlisted_root.txt; restorecon -R $DATA >/dev/null 2>&1"
adb shell "chown -R $APPUID:ext_data_rw $EXT 2>/dev/null || chown -R $APPUID:1078 $EXT; restorecon -R /data/media/0/Android/data/$PKG >/dev/null 2>&1"
files_now before
python3 - "$OUT" <<'PY' && pass "1 every seed is in its place before the move" || fail "1 seeds missing before the move: the comparison below is weaker for them"
import json, sys
out = sys.argv[1]
have = set(open(out + "/before.txt").read().split("\n"))
gone = [w for w in json.load(open(out + "/want.json")) if w[3] not in have]
for w in gone[:20]: print("  not seeded:", w[0], w[1], w[3])
sys.exit(1 if gone else 0)
PY

echo "######## 2: a move (the local transport, told to act as a move)"
adb shell bmgr enable true
adb shell bmgr list transports | tr -d '\r'
WAS=$(adb shell bmgr list transports | tr -d '\r' | sed -n 's/^ *\* *//p' | head -1)
adb shell bmgr transport $LOCAL | tr -d '\r' | tee "$OUT/transport.txt"
grep -q "Selected transport" "$OUT/transport.txt" && pass "2 the local transport is selected" || fail "2 the local transport could not be selected"
adb shell settings put secure backup_local_transport_parameters 'is_device_transfer=true'
echo "parameters: $(adb shell settings get secure backup_local_transport_parameters | tr -d '\r')"
move_now move_backup
SWITCH=no
if grep -qF "Package $PKG with result: Success" "$OUT/move_backup.txt"; then
    echo "TOLD as this Android comes, a move takes the app although allowBackup is false"
else
    # Android's page: whether a move asks allowBackup differs between makers. Android has a switch for it per app
    # (a compatibility change); with it on, this Android treats the app as such a maker's phone would.
    echo "TOLD as this Android comes, a move does NOT take the app: $(grep -m1 "$PKG" "$OUT/move_backup.txt")"
    adb shell dumpsys platform_compat | tr -d '\r' | grep -i "ALLOW_BACKUP" | head -4
    adb shell am compat enable IGNORE_ALLOW_BACKUP_IN_D2D "$PKG" | tr -d '\r' | tail -2
    adb shell dumpsys platform_compat | tr -d '\r' | grep -i "ALLOW_BACKUP" | head -4
    SWITCH=yes
    door -e room studio; settle 6; rest          # the switch ends the app; it is opened once more so that it is not left stopped
    move_now move_backup
fi
if grep -qF "Package $PKG with result: Success" "$OUT/move_backup.txt"; then pass "2 the move took the app (the switch for a move set by hand: $SWITCH)"
else fail "2 the move did not take the app, with the switch either. What follows then proves nothing about the rules"; fi

echo "######## 3: the app's data cleared, then the move restored"
adb shell bmgr list sets | tr -d '\r' | tee "$OUT/sets.txt"
TOKEN=$(sed -n 's/^ *\([0-9a-fA-F]\{1,\}\) *:.*/\1/p' "$OUT/sets.txt" | head -1)
echo "restore token: ${TOKEN:-none found, trying 1}"
adb shell pm clear "$PKG" >/dev/null; adb shell "rm -rf /data/media/0/Android/data/$PKG/files/*"; settle 3
files_now cleared
[ "$(grep -c TEST_seed "$OUT/cleared.txt")" = 0 ] && pass "3 nothing of the seeds is left after clearing" || fail "3 seeds were left after clearing: what 'came back' may never have gone"
ADB_TIMEOUT=300 adb shell bmgr restore "${TOKEN:-1}" "$PKG" | tr -d '\r' | tee "$OUT/move_restore.txt"
grep -q "restoreFinished: 0" "$OUT/move_restore.txt" && pass "3 the restore finished" || fail "3 the restore did not say it finished"
settle 5

echo "######## 4: what came back, against the list (differences first)"
files_now after
python3 - "$OUT" <<'PY'; DIFF=$?
import json, sys
out = sys.argv[1]
have = set(open(out + "/after.txt").read().split("\n"))
want = json.load(open(out + "/want.json"))
wrong, right = [], {}
for kind, name, verdict, rel in want:
    should, there = verdict in ("travels", "transfer"), rel in have
    if should != there:
        wrong.append("%-9s %-34s is '%s' on the list, and it %s" % (kind, name, verdict, "CAME BACK" if there else "did NOT come back"))
    else:
        right[verdict] = right.get(verdict, 0) + 1
print("DIFFERENCES: %d" % len(wrong))
for w in wrong: print("  DIFF " + w)
for v in ("never", "stays", "travels", "transfer"): print("as the list says, %-8s: %d" % (v, right.get(v, 0)))
known = {w[3] for w in want}
extra = sorted(h for h in have if h and h not in known)
print("came back and is no seed (the app's own project, or something the walk does not know): %d" % len(extra))
for e in extra[:40]: print("  also back: " + e)
with open(out + "/against_list.txt", "w") as f:
    f.write("DIFFERENCES: %d\n" % len(wrong) + "\n".join(wrong) + "\n")
    for kind, name, verdict, rel in want: f.write("%s | %s | %s | %s\n" % (kind, name, verdict, "back" if rel in have else "gone"))
sys.exit(1 if wrong else 0)
PY
[ "$DIFF" = 0 ] && pass "4 every 'never' and 'stays' line is gone and every 'travels' and 'transfer' line is back" || fail "4 the move and the list differ (the DIFF lines above)"
for never in joy_fleet app_prefs joy_bridge pin__preferences JoyTalkLink JoyAiSecrets; do
    grep -qx "in/shared_prefs/$never.xml" "$OUT/after.txt" && fail "4 $never came back" || pass "4 $never did not come back"
done
adb shell "grep -rl -e made-up-for-the-test -e 000000 $DATA/shared_prefs 2>/dev/null" | tr -d '\r' | sed "s#$DATA/##" > "$OUT/made_up_back.txt"
if grep -qE "^shared_prefs/(joy_fleet|app_prefs|joy_bridge|pin__preferences|JoyTalkLink|JoyAiSecrets)\.xml$" "$OUT/made_up_back.txt"; then fail "4 a made-up code or secret is in a store that came back"; else pass "4 no made-up code or secret of the six stores is in anything that came back"; fi
BACK=$(adb shell "ls $DATA/files/faditor/projects 2>/dev/null" | tr -d '\r' | grep -c .)
echo "project folders back: $BACK (made in the app: $PROJECTS, plus the seed's one)"
[ "$BACK" -ge $((PROJECTS + 1)) ] && pass "4 the project made in the app came back" || fail "4 the project made in the app did not come back"

echo "######## 5: the app opened on what came back"
adb logcat -c
through_intro; settle 6; shot after_move
dump after_move; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -16
adb shell pidof "$PKG" | grep -q . && pass "5 the app runs on what came back" || fail "5 the app is not running after the move"
adb logcat -d -s AndroidRuntime:E | grep -A12 "FATAL" | head -30 > "$OUT/after_move_crash.txt"
[ -s "$OUT/after_move_crash.txt" ] && { cat "$OUT/after_move_crash.txt"; fail "5 the app stopped on what came back"; } || pass "5 no stop on what came back"
[ "$SWITCH" = yes ] && adb shell am compat reset IGNORE_ALLOW_BACKUP_IN_D2D "$PKG" | tr -d '\r' | tail -1
door -e room studio; settle 6; rest

echo "######## 6: the cloud backup's way (no move parameter) must refuse"
adb shell settings put secure backup_local_transport_parameters 'is_encrypted=true'
echo "parameters: $(adb shell settings get secure backup_local_transport_parameters | tr -d '\r')"
move_now cloud_backup
if grep -qF "Package $PKG with result: Success" "$OUT/cloud_backup.txt"; then fail "6 the cloud backup took the app, though allowBackup is false"
elif grep -q "$PKG" "$OUT/cloud_backup.txt"; then pass "6 the cloud backup refused the app: $(grep -m1 "$PKG" "$OUT/cloud_backup.txt")"
else fail "6 the cloud backup said nothing about the app, so nothing is proved"; fi

echo "######## 7: only told, not counted: Google's own move transport, the way Android's page tests a move"
if adb shell bmgr list transports | tr -d '\r' | grep -qF "$D2D"; then
    adb shell settings put secure backup_enable_d2d_test_mode 1
    adb shell bmgr transport $D2D | tr -d '\r'; adb shell bmgr init $D2D | tr -d '\r'
    move_now d2d_backup
    echo "TOLD Google's move transport said: $(grep -m1 "$PKG with result" "$OUT/d2d_backup.txt" || echo nothing about the app)"
    echo "TOLD its restore was not tried: the page restores by installing the app again with Google's services signed in, which this emulator is not"
    adb shell bmgr init $D2D >/dev/null 2>&1; adb shell settings put secure backup_enable_d2d_test_mode 0
else
    echo "TOLD this emulator has no Google move transport; only the local transport's move was tested"
fi

# as it was
adb shell settings delete secure backup_local_transport_parameters >/dev/null 2>&1
[ -n "$WAS" ] && adb shell bmgr transport "$WAS" >/dev/null 2>&1
adb shell rm -f /data/local/tmp/backup_seed.sh
echo "RESULT backup_move: $ok passed, $bad failed"
echo "script done"
[ "$bad" -eq 0 ]
