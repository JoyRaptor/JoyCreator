#!/usr/bin/env bash
# CardKeysTest - a sound card with many keys: light to read, and every sample as it was.
#
# Same classpath archaeology as run-resample.sh: real media3 classes resolve from the
# patched tree's compile jars, android.jar satisfies stub-level references.
# Each processor is driven through configure/queueInput/queueEndOfStream exactly like
# the export pipeline does, so a wrong implementation fails here instead of shipping.
# Negative controls prove the checks have teeth: a no-op copy must be caught.
#
# Usage:  bash tools/jvm-harness/run-cardkeys.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

# R.jar on the classpath. The FX processors themselves need nothing from resources, but the
# compile CLOSURE reaches them: wiring FxChain into MasterPlaybackEngine (the C1.E preview/export
# parity work) pulls in UI classes that reference R, and without it this harness died with 22
# "package R does not exist" errors while the app itself compiled fine. A harness that breaks
# when the feature it guards gets wired up is a harness that stops guarding exactly when it
# matters. Same path typecheck.sh uses.
RJAR="app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/defaultDebug/processDefaultDebugResources/R.jar"
[ -f "$RJAR" ] || echo "WARNING: no R.jar — run a real build once if R.* references fail"
CP="$ANDROID_JAR;$RJAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"

OUT=tools/jvm-harness/out-cardkeys
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

# The EQ as it was before EqKeys: today's EQ, with each of its three readings of a key done by EqBand.all.
FX=app/src/main/java/com/fadcam/ui/faditor/audio/fx
WAS="$OUT/EqAsItWas.java"
sed 's/EqCardProcessor/EqAsItWas/g; s/keys\.at(/EqBand.all(keyed, /g' "$FX/EqCardProcessor.java" > "$WAS"
[ "$(grep -o 'EqBand.all(keyed, ' "$WAS" | wc -l)" -eq 3 ] || { echo "FAIL  the EQ no longer reads its keys in three places: mend run-cardkeys.sh"; exit 1; }
javac @"$ARGS" "$WAS" tools/jvm-harness/CardKeysTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/audio/fx/CardKeysTest.class" ] || { echo "no CardKeysTest class — compile did not run"; exit 1; }
java @"$RUNARGS" com.fadcam.ui.faditor.audio.fx.CardKeysTest || exit 1
