#!/usr/bin/env bash
# RemoteFeedTest: Remote's page shows the camera only, and a screen recording is never lost to "watch only". Pure Java,
# plus a look at who asks to be on the page and who tells Remote a take began: only the camera's code may.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/com/fadcam
OUT=tools/jvm-harness/out-remotefeed.$$
trap 'rm -rf "tools/jvm-harness/out-remotefeed.$$"' EXIT
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" $S/streaming/RemoteFeed.java tools/jvm-harness/remotefeed/RemoteFeedTest.java || exit 1
java -cp "$OUT" RemoteFeedTest; bad=$?
asks=$(grep -rlE "\.showOnRemote\(\)" app/src/main/java | sort | tr '\n' ' ')
if [ "$asks" = "$S/media/TakeFilm.java $S/opengl/GLRecordingPipeline.java " ]; then echo "PASS  only the camera's recorders ask to be on the page"
else echo "FAIL  on the page: $asks"; bad=1; fi
if grep -rnE "RemoteStreamManager|WholePicture" $S/fadrec; then echo "FAIL  the screen recorder talks to Remote"; bad=1
else echo "PASS  the screen recorder does not talk to Remote"; fi
exit $bad
