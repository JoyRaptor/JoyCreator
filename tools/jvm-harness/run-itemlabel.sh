#!/usr/bin/env bash
# ItemLabelTest: the pure naming rules (drawer title, missing-file text, rename as one undo step). Needs only a JDK.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-itemlabel
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs app/src/main/java/com/fadcam/ui/faditor/model/ItemLabel.java \
  app/src/main/java/com/fadcam/ui/faditor/project/RelinkIndex.java tools/jvm-harness/ItemLabelTest.java 2>&1 | grep -v "^Note" ; [ -f "$OUT/ItemLabelTest.class" ] || { echo "COMPILE FAILED"; exit 1; }
java -cp "$OUT" ItemLabelTest || exit 1
F=app/src/main/java/com/fadcam/ui/faditor
need() { grep -q "$1" "$2" || { echo "FAIL  $3"; exit 1; }; echo "PASS  $3"; }
need "ItemLabel.spriteAuto" $F/layers/LayerRowRenderer.java "an unnamed sprite bar uses the sheet name"
need "NameChip" $F/timeline/EditorTimelineView.java "the main strip has a name chip"
need "ItemLabel.audioFileName" $F/FaditorEditorActivity.java "a picked sound is called by its file"
need "getTextOverlays" $F/project/ProjectIntegrity.java "picture layers are in the missing-file list"
need "RelinkIndex.ofImageLayer" $F/FaditorEditorActivity.java "picture layers are in the relink list"
need "ItemLabel.of(c.getName()" $F/ai/actions/ProjectCareActions.java "the care report says the person's name"
need "setOnLongClickListener" $F/tools/ObjectDrawer.java "holding the drawer name renames too"
