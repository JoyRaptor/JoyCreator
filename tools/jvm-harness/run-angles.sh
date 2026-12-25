#!/usr/bin/env bash
# AnglesTest (FLD-e): a take from several phones on the real Timeline, Clip and ProjectStorage: lining up, cutting to
# an angle, saving. Classpath as run-clippan.sh. Each planted fault must make it fail.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi
CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-angles.$$
trap 'rm -rf "tools/jvm-harness/out-angles.$$"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT/c" "$OUT/f/cc/joycreator/angles"
# jar comes with javac; unzip is not on every machine
(cd "$OUT" && jar xf ../../../app/libs/ffmpeg-kit-full-6.0-2.LTS.aar classes.jar && mv classes.jar ffmpeg.jar) || { echo "no classes.jar out of the ffmpeg library"; exit 1; }
CP="$CP;$OUT/ffmpeg.jar"
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
{ echo "-nowarn"; echo "-encoding UTF-8"; printf -- '-cp "%s"\n' "$CP"; printf -- '-sourcepath "%s"\n' "$SRC"; } > "$OUT/args"
printf -- '-cp "%s/f/c;%s/c;%s"\n' "$OUT" "$OUT" "$CP" > "$OUT/run"
javac @"$OUT/args" -d "$OUT/c" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/AnglesTest.java || exit 1
[ -f "$OUT/c/AnglesTest.class" ] || { echo "no AnglesTest class: the compile did not run"; exit 1; }
rm -f "$OUT"/c/android/os/Build.class "$OUT"/c/android/os/Build\$*.class
java @"$OUT/run" AnglesTest; REAL=$?

A=app/src/main/java/cc/joycreator/angles/Angles.java
bad=0
fault() { # name, sed expression: only Angles is compiled again, in front of the rest
  rm -rf "$OUT/f/c"; mkdir -p "$OUT/f/c"
  sed "$2" "$A" > "$OUT/f/Angles.java"
  if cmp -s "$A" "$OUT/f/Angles.java"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  javac -nowarn -encoding UTF-8 -cp "$OUT/c;$ANDROID_JAR" -d "$OUT/f/c" "$OUT/f/Angles.java" 2>&1 | grep error
  if java @"$OUT/run" AnglesTest 2>&1 | grep -q "FAIL"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "the angles are not lined up" 's/long at = p.startMs - zero;/long at = 0;/'
fault "the cut takes the file time, not the moment" 's/start(a) + sourceMs - a.getInPointMs()/sourceMs/'
fault "no way back when the phone stops" 's/until = back < 0 ? toMs : back;/until = toMs;/; s/if (c != null) out.add(new Piece(c, t, until));/if (c != null \&\& c.getLayerId().equals(wanted.layerId)) out.add(new Piece(c, t, until));/'
fault "the film keeps its own sound" 's/c.setAudioMuted(true);//'
fault "pieces stay hidden" 's/c.setHiddenObject(false);//'
fault "the speed is lost" 's/c.setSpeedMultiplier(speed);//'
fault "slivers allowed" 's/if (at > out - EDGE_MS) return null;//'
fault "undo leaves the blends moved" 's/tl.restoreTransitions(blends);//'
fault "titles lose their clip" 's/if (made.size() > 1) tl.reanchorAfterManualSplit(old.getId(), at, made.size());/if (made.size() > 1) return;/'
exit $(( REAL != 0 || bad != 0 ))
