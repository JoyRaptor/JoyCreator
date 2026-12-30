#!/usr/bin/env bash
# The transcript and caption core: merging a second run without losing edits, the pool that saves them, caption animation, the fit
# to a box. Four tests that no runner named until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
. tools/jvm-harness/pure-java.sh
H=tools/jvm-harness
pure_java transcripts - $H/TranscriptMergeTest.java $H/TranscriptPoolCodecTest.java $H/CaptionFitTest.java || exit 1
# By itself: its caption style is a stand-in (the test holds it to the app's own), which the tests above must not see.
pure_java captionanimator $H/stubs-caption $H/CaptionAnimatorTest.java
