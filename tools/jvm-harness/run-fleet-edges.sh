#!/usr/bin/env bash
# FleetEdgeTest: adding a phone, at the edges (late, twice, another phone, the last moment). Pure Java.
# Its own run, beside run-fleet.sh: the lines marked OPEN in the test fail until the fleet's owner has looked at them.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/fleet
OUT=tools/jvm-harness/out-fleet-edges.$$
trap 'rm -rf "tools/jvm-harness/out-fleet-edges.$$"' EXIT
FILES="FleetKey.java FleetGuard.java FleetHost.java FleetLine.java FleetJoin.java SoundMatch.java AngleNames.java"
mkdir -p "$OUT/cls"
javac -nowarn -encoding UTF-8 -d "$OUT/cls" $(for f in $FILES; do echo "$S/$f"; done) tools/jvm-harness/fleet/*.java 2>&1 | grep -v '^Note'
# The PC breaks socket pairs in its default temp folder (see lessons: AF_UNIX); keep them in our own.
java -Djdk.net.unixdomain.tmpdir="$OUT" -cp "$OUT/cls" FleetEdgeTest
