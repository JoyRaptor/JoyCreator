#!/usr/bin/env bash
# AVA-z, room garbage while walking. Two parts, both pure Java, built like run-avatar-walk.sh (WalkerTest's hands and PNG pictures):
#  1. WalkerAllocProbe: bytes one frame of Topps walking allocates in the walker and in the solver (numbers, no pass/fail).
#  2. SolverHashCheck: the solver's whole output, bit for bit, hashed per scenario (the walk, every golden case live and still)
#     and compared with avatar-solve-hashes.txt, written before the garbage cut; also fails if a frame's output changes after
#     the next frame is solved (scratch leaking out to a caller that keeps it).
# Usage:  bash tools/jvm-harness/run-avatar-walkeralloc.sh            (probe + check against the baseline)
#         bash tools/jvm-harness/run-avatar-walkeralloc.sh write      (probe + write the baseline: only for a deliberate change of output)
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-walkeralloc
BASE=tools/jvm-harness/avatar-solve-hashes.txt
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/perform/Walker.java \
  app/src/main/java/cc/joycreator/avatar/perform/DepthWalk.java \
  tools/jvm-harness/WalkerTest.java \
  app/src/main/java/cc/joycreator/avatar/file/ToppsUpgrade.java \
  tools/jvm-harness/OldTopps.java \
  tools/jvm-harness/CharacterSolverTest.java \
  tools/jvm-harness/WalkerAllocProbe.java \
  tools/jvm-harness/SolverHashCheck.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" WalkerAllocProbe || exit 1
if [ "${1:-}" = "write" ]; then
  java -Djava.awt.headless=true -cp "$OUT" SolverHashCheck write "$BASE"
else
  java -Djava.awt.headless=true -cp "$OUT" SolverHashCheck check "$BASE"
fi
