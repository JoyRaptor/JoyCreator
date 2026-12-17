#!/usr/bin/env bash
# The voice recorder's pure model (REB-CAM step 3): appended takes, punch-in overwrite, named
# bookmarks, one undo per change, the overwrite guard, clock/skip/A-B/silence rules, JSON save.
# Step 4: the recording view's pure rules (elapsed clock, reels, look key, part names, bookmark
# strip) and the recording folder. Step 5: the saved view's pure rules (player time map, A-B,
# skip silences, speeds, scrubbing, WAV levels). Plain javac, no Gradle.
# The package also holds the Android engine and views; only files with no Android import are
# compiled here.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
PURE=$(grep -L -E '^import (android|androidx|com\.fadcam\.(R|FLog|vislab|visualizer|joyfolder|ui\.faditor|ui\.dialogkit))' \
  app/src/main/java/com/fadcam/ui/capture/voice/*.java || true)
# shellcheck disable=SC2086
javac -encoding UTF-8 --release 11 -d "$OUT" $PURE \
  tools/voice-tests/VoiceModelTest.java tools/voice-tests/VoiceViewRulesTest.java tools/voice-tests/VoicePlayRulesTest.java tools/voice-tests/VoiceBounceTest.java
java -cp "$OUT" VoiceModelTest
java -cp "$OUT" VoiceViewRulesTest
java -cp "$OUT" VoicePlayRulesTest
java -cp "$OUT" VoiceBounceTest
