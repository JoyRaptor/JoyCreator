#!/usr/bin/env bash
# FleetEdgeTest: adding a phone, at the edges (late, twice, another phone, the last moment). Pure Java.
# Its own run, beside run-fleet.sh. A line "KNOWN FAULT, still there" is a fault that waits for its mend: the run stays
# green while it is there and fails the day it is mended, so the check gets turned round.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/fleet
OUT=tools/jvm-harness/out-fleet-edges.$$
trap 'rm -rf "tools/jvm-harness/out-fleet-edges.$$"' EXIT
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
exit $(( REAL != 0 || bad != 0 ))
