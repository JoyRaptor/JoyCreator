#!/usr/bin/env bash
# VOX-2 RoomEchoTest: the "Remove room echo" step (LocalVQE mask on the 48 kHz voice) off device, with the real model.
# Needs the desktop ONNX Runtime jar (same version as the app's onnxruntime-android), fetched once.
# Optional: ECHO_IN16 / ECHO_CLEAN48 / ECHO_REF (raw f32le) compare against the bake-off render; ECHO_SAVE keeps ours.
# Usage:  bash tools/jvm-harness/run-roomecho.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
JARS="${JC_HARNESS_JARS:-$HOME/.cache/jc-harness-jars}"
fetch() { mkdir -p "$JARS"; [ -s "$JARS/$2" ] || curl -fsSL --retry 6 --retry-delay 10 --retry-all-errors "$1/$2" -o "$JARS/$2" || { rm -f "$JARS/$2"; return 1; }; echo "$JARS/$2" | sed 's|^/c/|C:/|'; }
ORT=$(fetch https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.32.0 onnxruntime-1.32.0.jar) || { echo "could not fetch onnxruntime jar"; exit 1; }
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
# Classes outside the repo: with a relative class folder under "C:/+Projects/..." Java on Windows did not
# find ONNX Runtime's classes in the jar (12-17, NoClassDefFoundError), with an absolute temp folder it does.
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
case "$SEP" in ";") OUT_CP=$(cd "$OUT" && pwd -W);; *) OUT_CP=$OUT;; esac
A=app/src/main/java/com/fadcam/ui/faditor/audio
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$ORT" \
  $A/EchoModel.java $A/OrtEchoModel.java $A/RoomEcho.java $A/DeepFilterNet.java $A/DfnDsp.java $A/DfnModel.java \
  app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java \
  tools/jvm-harness/RoomEchoTest.java || exit 1
java -Xmx2g -cp "$OUT_CP$SEP$ORT" com.fadcam.ui.faditor.audio.RoomEchoTest
