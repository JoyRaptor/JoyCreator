#!/usr/bin/env bash
# FleetEdgeTest: adding a phone, at the edges (late, twice, another phone, the last moment). Pure Java.
# Its own run, beside run-fleet.sh.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/fleet
OUT=tools/jvm-harness/out-fleet-edges.$$
trap 'rm -rf "tools/jvm-harness/out-fleet-edges.$$"' EXIT
# Without the compiler every planted fault would read as not caught: say what is missing, and stop.
type -P javac >/dev/null 2>&1 || { echo "FAIL no javac on PATH: nothing was compiled, so nothing was run"; exit 1; }
FILES="FleetKey.java FleetGuard.java FleetHost.java FleetLine.java FleetJoin.java SoundMatch.java AngleNames.java"
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" $(for f in $FILES; do echo "$1/$f"; done) tools/jvm-harness/fleet/*.java 2>&1 | grep -v '^Note'
  # The PC breaks socket pairs in its default temp folder (see lessons: AF_UNIX); keep them in our own.
  java -Djdk.net.unixdomain.tmpdir="$OUT" -cp "$OUT/cls" FleetEdgeTest
}
mkdir -p "$OUT"
run $S; REAL=$?
bad=0
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  for f in $FILES; do cp "$S/$f" "$OUT/f/"; done
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" 2>&1 | grep -q "^FAIL"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "a joined phone waits while a question in its name is up" FleetGuard.java 's/if (was == null || !FleetKey.same(sign, FleetKey.sign(was.secret, run, what, count))) return Answer.WAITING;/return Answer.WAITING;/'
fault "nothing waits while a question is up" FleetGuard.java 's/if (was == null || !FleetKey.same(sign, FleetKey.sign(was.secret, run, what, count))) return Answer.WAITING;//'
fault "a question past its minute stays up" FleetGuard.java 's/if (ask != null \&\& nowMs - ask.at >= ASK_MS) ask = null;//'
# A joined phone whose app began again, while a question in its name is up.
fault "the wait does not say where the camera stands" FleetHost.java 's/return plain(425, "run " + guard.run);/return plain(425, "waiting");/'
fault "a question in its name reads as answered" FleetHost.java 's/return plain(425, "run " + guard.run);/return plain(401, "run " + guard.run);/'
fault "a line that is told to wait learns nothing" FleetLine.java 's/if (r.code != 401 \&\& r.code != 425) throw r;/if (r.code != 401) throw r;/'
fault "a line that is told to wait asks on" FleetLine.java 's/ \&\& !w\[1\].equals(word)) {/) {/'
# A yes in the last moment of the minute.
fault "a yes in the last moment is taken" FleetJoin.java 's/until = end - FleetGuard.LAST_MS;/until = end;/'
fault "the camera's yes in the last moment is taken" FleetGuard.java 's/nowMs - shown.at >= ASK_MS - LAST_MS/nowMs - shown.at >= ASK_MS/'
# An answer that is not signed, naming a count or a run.
fault "a count that is only named is kept at once" FleetLine.java 's/n = after(word, Long.parseLong(w\[2\]));/n = after(word, Long.parseLong(w[2])); count = n;/'
fault "a count of any length is tried" FleetLine.java 's/FIGURES = "\\\\d{1,12}"/FIGURES = "\\\\d{1,15}"/'
fault "a run word that is only named moves the count" FleetLine.java 's/word = w\[1\];/word = run = w[1]; count = 0;/'
fault "a line that began again never finds the count" FleetLine.java 's/ \&\& Long.parseLong(w\[2\]) >= n) {/ \&\& false) {/'
# A name from another phone.
fault "a name of wide spaces is shown blank" FleetGuard.java 's/\[\\\\p{C}\\\\p{Z}\]+/[\\\\p{C}\\\\p{Zl}\\\\p{Zp} ]+/'
fault "a name is cut through a picture letter" FleetGuard.java 's/n.substring(0, whole(n, 24))/n.substring(0, 24)/'
fault "a name is cut between a letter and its mark" FleetGuard.java 's/if (!joined(next)) break;/if (true) break;/'
fault "a name is cut through a flag" FleetGuard.java 's/if (flag(c) \&\& end < s.length() \&\& flag(s.codePointAt(end))) end += 2;//'
exit $(( REAL != 0 || bad != 0 ))
