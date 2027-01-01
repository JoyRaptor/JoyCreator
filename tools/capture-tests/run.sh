#!/usr/bin/env bash
# The new Capture screen's pure rules (REB-CAM step 2): mode memory and its order, elapsed time, time left,
# the three facts' words, the first-times hint, the pinch and the brightness slide; the lens row and how a lens
# opens (FR1-lens2, LensOpen); the teleprompter's
# key map, speed strip curve, motion and placement (DOC-1d/e/q, on the markdoc engine); the recorder's once-per-take start gate. Plain javac, no Gradle.
set -euo pipefail
cd "$(dirname "$0")/../.."

# The switch that holds the pictures back until a take is closed (tests only) stands off in the app: it is declared without a value,
# the old recorder heeds it, and nothing outside the emulator's tests names it.
late=$(grep -rhE 'picturesLateForTest' app/src/main --include=*.java | sed 's/^ *//; s/\r$//' | LC_ALL=C sort; grep -rlE 'picturesLateForTest' app/src --include=*.java | grep -vE '^app/src/(main|androidTest)/' || true)
want='if (filmless || EngineWait.picturesLateForTest) return;
public static volatile boolean picturesLateForTest;'
if [ "$late" != "$want" ]; then
  echo "FAIL the app itself touches the tests' late pictures:"; echo "$late"; exit 1
fi
echo "ok   the pictures come when they are ready in the app"
# CAP-oldsound: the old recorder's sound encoder is emptied in one place, and whoever empties it or lets go of it holds the same guard.
f=app/src/main/java/com/fadcam/opengl/GLRecordingPipeline.java
if [ "$(grep -c 'audioEncoder.dequeueOutputBuffer' $f)" != 1 ] || [ "$(grep -c 'audioEncoder.release()' $f)" != 2 ] \
  || [ "$(grep -c 'if (audioEncoder != null) synchronized (soundOut) {' $f)" != 2 ] \
  || ! grep -A 4 'private void takeSounds() {' $f | tr -d '\r\n ' | grep -q '^privatevoidtakeSounds(){synchronized(soundOut){if(!audioRecordingEnabled||audioEncoder==null'; then
  echo "FAIL the sound encoder is emptied or let go of without the guard"; exit 1
fi
echo "ok   nothing empties the sound encoder once it is let go of"
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
P=app/src/main/java/com/fadcam/ui/capture/prompter
javac -encoding UTF-8 --release 11 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/capture/CaptureRule.java tools/capture-tests/CaptureRuleTest.java \
  app/src/main/java/com/fadcam/ui/capture/LensRule.java tools/capture-tests/LensRuleTest.java \
  app/src/main/java/com/fadcam/ui/capture/LensOpen.java tools/capture-tests/LensOpenTest.java \
  $P/PrompterKeys.java $P/PrompterSpeed.java $P/PrompterMotion.java $P/PrompterPlace.java \
  $P/PrompterWords.java $P/TickerOrder.java $P/PrompterTake.java \
  studiokit/src/main/java/com/fadcam/markdoc/*.java tools/capture-tests/PrompterTest.java \
  app/src/main/java/com/fadcam/services/TakeStartGate.java tools/capture-tests/TakeStartGateTest.java \
  app/src/main/java/com/fadcam/services/ZoomClamp.java tools/capture-tests/ZoomClampTest.java \
  app/src/main/java/com/fadcam/services/EarlyFailover.java tools/capture-tests/EarlyFailoverTest.java
java -cp "$OUT" CaptureRuleTest
java -cp "$OUT" LensRuleTest
java -cp "$OUT" LensOpenTest
java -cp "$OUT" PrompterTest
java -cp "$OUT" TakeStartGateTest
java -cp "$OUT" ZoomClampTest
java -cp "$OUT" EarlyFailoverTest
