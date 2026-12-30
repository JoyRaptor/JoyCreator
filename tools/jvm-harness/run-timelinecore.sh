#!/usr/bin/env bash
# The timeline's small parts: what rides on what, transitions through undo, the timer's text, sound tapes, the colour of each kind
# of object, a bent title's export, and sprites' preset keys and grid finder. No runner named these until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
. tools/jvm-harness/pure-java.sh
H=tools/jvm-harness
pure_java timelinecore - $H/AnchorMathTest.java $H/TransitionIndexTest.java $H/TimerTextTest.java $H/ShapedTapeTest.java \
  $H/TextFxBendTest.java $H/SpritePresetStamperTest.java $H/DetectorTest.java || exit 1
# By itself: its timeline item is a stand-in, which the tests above must not see.
pure_java objectpalette $H/stubs-palette $H/ObjectPaletteTest.java
