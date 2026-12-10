#!/usr/bin/env bash
# The voice recorder's pure model (REB-CAM step 3): appended takes, punch-in overwrite, named
# bookmarks, one undo per change, the overwrite guard, clock/skip/A-B/silence rules, JSON save.
# Plain javac, no Gradle.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
javac -encoding UTF-8 --release 11 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/capture/voice/*.java tools/voice-tests/VoiceModelTest.java
java -cp "$OUT" VoiceModelTest
