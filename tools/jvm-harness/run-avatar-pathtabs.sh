#!/usr/bin/env bash
# PathTabsTest (AVA-e): the path tabs with the chair in a scene. Pure Java for ScenePath, plus wiring checks in the source.
# Usage:  bash tools/jvm-harness/run-avatar-pathtabs.sh          (the real run)
#         bash tools/jvm-harness/run-avatar-pathtabs.sh plants   (each planted fault must make the test FAIL)
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-pathtabs
SRC=app/src/main/java/cc/joycreator/avatar/scene/ScenePath.java

run() {  # run <source file to compile>
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1" tools/jvm-harness/PathTabsTest.java || return 2
  java -cp "$OUT/cls" PathTabsTest
}

if [ "${1:-}" != "plants" ]; then
  rm -rf "$OUT"; mkdir -p "$OUT"
  run "$SRC"; exit $?
fi

rm -rf "$OUT"; mkdir -p "$OUT/plant/cc/joycreator/avatar/scene"
P="$OUT/plant/cc/joycreator/avatar/scene/ScenePath.java"
bad=0
plant() {  # plant <name> <sed expression>
  sed -e "$2" "$SRC" > "$P"
  if cmp -s "$SRC" "$P"; then echo "PLANT $1: the fault changed nothing (bad plant)"; bad=$((bad+1)); return; fi
  if run "$P" > "$OUT/plant.log" 2>&1; then echo "PLANT $1: test still PASSES (the check cannot fail)"; bad=$((bad+1)); else echo "plant $1: caught ($(grep -c '^FAIL' "$OUT/plant.log") FAIL)"; fi
}
plant no-chair-on-scene     's/new Tab(nameOr(sceneName, sceneFallback), !itemTaken, true)/new Tab(nameOr(sceneName, sceneFallback), !itemTaken, false)/'
plant scene-always-here     's/new Tab(nameOr(sceneName, sceneFallback), !itemTaken, true)/new Tab(nameOr(sceneName, sceneFallback), true, true)/'
plant item-tab-never-added  's/if (itemTaken) out.add/if (false) out.add/'
plant item-wears-chair      's/new Tab(nameOr(itemName, itemFallback), true, false)/new Tab(nameOr(itemName, itemFallback), true, true)/'
plant item-not-here         's/new Tab(nameOr(itemName, itemFallback), true, false)/new Tab(nameOr(itemName, itemFallback), false, false)/'
plant tap-here-puts-down    's/return t.tappable() \&\& t.chair ? Tap.PUT_DOWN : Tap.NOTHING;/return t.chair ? Tap.PUT_DOWN : Tap.NOTHING;/'
plant tap-no-bounds         's/index < 0 || index >= tabs.size()/index < 0/'
plant blank-name-shown      's/name == null || name.trim().isEmpty() ? fallback : name.trim()/name == null ? fallback : name/'
plant no-trim               's/: name.trim();/: name;/'
plant equals-ignores-here   's/label.equals(t.label) \&\& here == t.here \&\& chair == t.chair/label.equals(t.label) \&\& chair == t.chair/'
plant equals-ignores-label  's/label.equals(t.label) \&\& here == t.here/here == t.here/'
plant mutable-list          's/return Collections.unmodifiableList(out);/return out;/'
plant tappable-inverted     's/return !here;/return here;/'
plant dive-tab-here         's/return new Tab(nameOr(sceneName, sceneFallback), false, true);/return new Tab(nameOr(sceneName, sceneFallback), true, true);/'
plant dive-tab-no-chair     's/return new Tab(nameOr(sceneName, sceneFallback), false, true);/return new Tab(nameOr(sceneName, sceneFallback), false, false);/'
plant dive-tap-any          's/return sceneTab != null \&\& sceneTab.chair \&\& sceneTab.tappable() ? Tap.TO_SCENE/return sceneTab != null ? Tap.TO_SCENE/'
plant perform-stays         's/return stageIdx == 3;/return false;/'
plant all-leave             's/return stageIdx == 3;/return true;/'
plant objects-dive          's/return "cast".equals(kind) \&\& stageIdx >= 0 \&\& stageIdx < 3;/return kind != null \&\& stageIdx >= 0 \&\& stageIdx < 3;/'
plant perform-dives         's/stageIdx >= 0 \&\& stageIdx < 3;/stageIdx >= 0 \&\& stageIdx < 4;/'
echo "planted faults not caught: $bad"
[ "$bad" = 0 ]
