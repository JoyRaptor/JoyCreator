#!/usr/bin/env bash
# UpdatesTest: version order, the release feed, the update checker and the release-notes parser. Needs only a JDK.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-updates
rm -rf "$OUT"; mkdir -p "$OUT"
P=app/src/main/java/cc/joycreator/updates
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs \
  $P/ReleaseVersion.java $P/UpdateAnswer.java $P/ReleaseFeed.java $P/Fetcher.java $P/HttpReply.java $P/HttpFetcher.java \
  $P/UpdateChecker.java $P/OnlineNotes.java $P/NotesBlock.java $P/NotesSpan.java $P/NotesParser.java \
  $P/NotesInline.java $P/WebLinks.java $P/ReadProgress.java \
  tools/jvm-harness/UpdatesTest.java 2>&1 | grep -v "^Note" ; [ -f "$OUT/UpdatesTest.class" ] || { echo "COMPILE FAILED"; exit 1; }
java -cp "$OUT" UpdatesTest || exit 1
F=app/src/main/java/cc/joycreator/updates
need() { grep -q "$1" "$2" || { echo "FAIL  $3"; exit 1; }; echo "PASS  $3"; }
need "BuildConfig.PLAY_BUILD" $F/Updates.java "the app's checker knows the Play build"
need "OnlineNotes.fetch(FETCHER, BuildConfig.PLAY_BUILD)" $F/Updates.java "the online notes know the Play build"
need "setShowOnboarding(false)" $F/WhatsNewScreen.java "leaving What's New remembers it was seen"
