#!/usr/bin/env bash
# PoseKeysLooksTest (AVA-j): pose keys dropped on a take (saved, played as a hold that melts in and out, Studio's clock) and saved
# looks (capture, wear back, save and reload). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-keyslooks.sh
#         PLANT=keys|save|looks|undo bash tools/jvm-harness/run-avatar-keyslooks.sh   (a planted fault in a copy: the test must FAIL)
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-keyslooks
rm -rf "$OUT"; mkdir -p "$OUT/plant"
SRC=app/src/main/java/cc/joycreator/avatar
KEYS=$SRC/perform/PoseKeys.java; TAKE=$SRC/perform/Take.java; LOOKS=$SRC/file/Looks.java
case "${PLANT:-}" in
  keys)  sed 's/if (keys == null || keys.isEmpty()) return;/if (true) return;/' "$KEYS" > "$OUT/plant/PoseKeys.java"; KEYS=$OUT/plant/PoseKeys.java ;;
  save)  sed 's/if (!keys.isEmpty()) j.put("keys"/if (false) j.put("keys"/' "$TAKE" > "$OUT/plant/Take.java"; TAKE=$OUT/plant/Take.java ;;
  looks) sed 's/if (root != null) put(root, hide/if (false) put(root, hide/' "$LOOKS" > "$OUT/plant/Looks.java"; LOOKS=$OUT/plant/Looks.java ;;
  undo)  sed 's/if (same(cur, seen)) return null;/if (true) return null;/' "$LOOKS" > "$OUT/plant/Looks.java"; LOOKS=$OUT/plant/Looks.java ;;
esac

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  "$LOOKS" \
  "$TAKE" \
  "$KEYS" \
  app/src/main/java/cc/joycreator/avatar/perform/Moods.java \
  app/src/main/java/cc/joycreator/avatar/perform/TakeRecorder.java \
  app/src/main/java/cc/joycreator/avatar/perform/Inputs.java \
  app/src/main/java/cc/joycreator/avatar/perform/Walker.java \
  app/src/main/java/cc/joycreator/avatar/perform/DepthWalk.java \
  app/src/main/java/cc/joycreator/avatar/face/FaceDrive.java \
  app/src/main/java/cc/joycreator/avatar/face/MaskDrive.java \
  app/src/main/java/cc/joycreator/avatar/perform/Stick.java \
  app/src/main/java/cc/joycreator/avatar/perform/Behaviours.java \
  app/src/main/java/cc/joycreator/avatar/studio/TakeClock.java \
  tools/jvm-harness/PoseKeysLooksTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" PoseKeysLooksTest
