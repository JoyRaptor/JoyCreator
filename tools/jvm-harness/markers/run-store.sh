#!/usr/bin/env bash
# The marks' own file: old marks taken over, unknown fields kept, a broken or newer file, Undo, loops, export plans. The same test
# as run.ps1, with the org.json that is in the repository in place of a downloaded one.
set -e
here="$(cd "$(dirname "$0")" && pwd)"; cd "$here/../../.."
src=app/src/main/java/com/fadcam/ui/faditor/markers
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
javac -nowarn -encoding UTF-8 -d "$out" $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  tools/jvm-harness/markers/stubs/android/util/AtomicFile.java tools/jvm-harness/markers/stubs/com/fadcam/FLog.java \
  tools/jvm-harness/markers/MarkerWorkspaceChecks.java \
  $src/MarkerWorkspace.java $src/MarkerWorkspaceStore.java $src/MarkerLoopPolicy.java $src/RegionExportPlan.java
java -cp "$out" com.fadcam.ui.faditor.markers.MarkerWorkspaceChecks "$out/projects"
