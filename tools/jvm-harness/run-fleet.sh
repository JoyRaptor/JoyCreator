#!/usr/bin/env bash
# FleetTest: several phones as cameras (who may use a phone as a camera, signed requests, lining up by sound). Pure Java.
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/fleet
OUT=tools/jvm-harness/out-fleet.$$
trap 'rm -rf "tools/jvm-harness/out-fleet.$$"' EXIT
FILES="FleetKey.java FleetGuard.java FleetHost.java FleetLine.java FleetJoin.java SoundMatch.java AngleNames.java"
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" $(for f in $FILES; do echo "$1/$f"; done) tools/jvm-harness/fleet/*.java 2>&1 | grep -v '^Note'
  # The PC breaks socket pairs in its default temp folder (see lessons: AF_UNIX); keep them in our own.
  java -Djdk.net.unixdomain.tmpdir="$OUT" -cp "$OUT/cls" FleetTest
}
mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  for f in $FILES; do cp "$S/$f" "$OUT/f/"; done
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" 2>&1 | grep -q "^FAIL"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "answers with the screen shut" FleetGuard.java 's/if (!open) return Answer.CLOSED;//'
fault "signature not checked" FleetGuard.java 's/if (!FleetKey.same(sign, .*return Answer.STRANGER;//'
fault "a request counts twice" FleetGuard.java 's/ || s.recent.contains(count)//'
fault "old requests count" FleetGuard.java 's/count <= s.high - WINDOW || //'
fault "No lets it in" FleetGuard.java 's/if (!yes) {/if (false) {/'
fault "Yes goes to whoever asks now" FleetGuard.java 's/shown == null || ask != shown || !open/shown == null || ask == null/;s/shown.id, shown.name, shown.secret/ask0.id, ask0.name, ask0.secret/;s/^        ask = null;\r*$/        Ask ask0 = ask; ask = null;/'
fault "fingerprint not checked" FleetGuard.java 's/if (!FleetKey.commitHolds(ask.commit, half, nonce)) {/if (false) {/'
fault "a second ask replaces the first" FleetGuard.java 's/ || (ask != null \&\& nowMs - ask.at < ASK_MS \&\& !ask.id.equals(id))//'
fault "nagging" FleetGuard.java 's/nowMs < restUntil || //'
fault "run not signed" FleetKey.java 's/run + "\\n" + what/what/'
fault "address not signed" FleetKey.java 's/run + "\\n" + what + "\\n" + count/run + count/'
fault "count not signed" FleetKey.java 's/ + "\\n" + count));/));/'
fault "names not cleaned" FleetGuard.java 's/if (n.length() > 24) n = n.substring(0, 24).trim();//'
fault "answers cross unlocked" FleetHost.java 's/new Reply(200, FleetKey.seal(secret, guard.run, what, count, body))/new Reply(200, body)/'
fault "answers not tied to the request" FleetKey.java 's/c.updateAAD((run + "\\n" + what + "\\n" + count)/c.updateAAD((run)/'
fault "looking can record" FleetHost.java 's/        if (post) {/        if (post || "\/fleet\/record".equals(uri)) {/'
fault "any word for a take" FleetHost.java 's/if (take != null \&\& !FleetGuard.isId(take)) return null;//'
fault "talks to the internet" FleetLine.java 's/if (!(to instanceof Inet4Address).*$/if (false) {/'
fault "sure of anything" SoundMatch.java 's/best >= SURE \&\& best > next \* 1.25f/true/'
fault "loudness instead of rises" SoundMatch.java 's/Math.max(0f, (float) (Math.log(loud\[i\] + 1e-3) - Math.log(loud\[i - 1\] + 1e-3)))/loud[i] * 0f/'
fault "offset the wrong way" SoundMatch.java 's/Math.round(at \* 1000.0/-Math.round(at * 1000.0/'
fault "two phones, one name" AngleNames.java 's/taken.contains(n)/n.isEmpty()/'
# The phone's own name is often a person's: nothing in the fleet may read it (12-23).
if grep -rnE "device_name|DEVICE_NAME|bluetooth_name" $S; then echo "FAIL the phone's own name is read"; bad=1; fi
exit $(( REAL != 0 || bad != 0 ))
