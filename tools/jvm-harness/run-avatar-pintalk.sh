#!/usr/bin/env bash
# PinTalkTest: "pins 1 and 2 follow my shoulders, 4 and 5 sway" (P112). Pure Java, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-pintalk
rm -rf "$OUT"; mkdir -p "$OUT/stub/androidx/annotation"
for a in NonNull Nullable; do echo "package androidx.annotation; public @interface $a {}" > "$OUT/stub/androidx/annotation/$a.java"; done
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') "$OUT"/stub/androidx/annotation/*.java \
  app/src/main/java/com/fadcam/ui/faditor/avatar/face/FacePoints.java \
  app/src/main/java/cc/joycreator/avatar/face/{FacePins,Shrugs}.java \
  app/src/main/java/cc/joycreator/avatar/file/{PinTalk,PinName,ShapeOps,Reshape,LimbOps,Js}.java \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  tools/jvm-harness/PinTalkTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" PinTalkTest "$@"
