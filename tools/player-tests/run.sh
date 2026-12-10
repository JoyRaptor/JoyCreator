#!/usr/bin/env bash
# The new player's pure rules (REB-REC): which gesture a finger started, seek / volume / brightness
# maths, skips, resume and "Start over", the clock and frame names. Plain javac, no Gradle.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
javac -encoding UTF-8 --release 11 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/player/PlayerRule.java tools/player-tests/PlayerRuleTest.java
java -cp "$OUT" PlayerRuleTest
