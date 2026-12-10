#!/usr/bin/env bash
# DOOR-2 DR2-d (12-09): the lobby hero, its Recent card and the Library card picture a project by its cover, never the
# editor's generated black spacer. Plain javac, no Gradle, no Android. See ProjectCoverTest.java.
# Usage:  bash tools/jvm-harness/run-projectcover.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-projectcover.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/NoFilmCanvas.java \
  app/src/main/java/com/fadcam/ui/faditor/project/ProjectCover.java \
  tools/jvm-harness/ProjectCoverTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/project/ProjectCoverTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.faditor.project.ProjectCoverTest