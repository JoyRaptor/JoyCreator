#!/usr/bin/env bash
# P043 weld mode: a look's font.weld makes each line one piece, phone and look book alike, with a room toggle.
# (The look book itself was checked in a browser 12-09: "Joy Day" 6 pieces, welded 1, same field width; two lines 2.)
set -u
cd "$(dirname "$0")/../.." || exit 1
T=app/src/main/java/cc/joycreator/textlab
grep -q 'f.weld = o.optBoolean("weld", false)' $T/TlText.java || { echo "FAIL: the phone's font ignores weld"; exit 1; }
grep -q 'font.weld && !lines\[li\].isEmpty() ? Collections.singletonList(lines\[li\])' $T/TlGlyphs.java || { echo "FAIL: the phone's layout does not weld"; exit 1; }
grep -q "const whole = font.weld ||" tools/textlab-web/tl-glyphs.js && grep -q "whole && line.length ? \[line\]" tools/textlab-web/tl-glyphs.js || { echo "FAIL: the look book does not weld"; exit 1; }
grep -q 'setWeld(!welded)' $T/TextLabActivity.java || { echo "FAIL: the room has no Join the letters row"; exit 1; }
echo "ok   weld on the phone, in the look book and in the room"
