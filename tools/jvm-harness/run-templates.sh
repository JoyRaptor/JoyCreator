#!/usr/bin/env bash
# P095 template gallery: template parsing, slot listing, refusals, plans, "copies made, template unchanged", pack ids.
# The template core (com.fadcam.ui.studio.templates: TemplateSpec, TemplatePlan, TemplateCopier, TemplateShelf) is
# android-free apart from gson.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-templates
rm -rf "$OUT"; mkdir -p "$OUT"
T=app/src/main/java/com/fadcam/ui/studio/templates
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
# @argfiles with ';' (as run-adjust.sh): MSYS mangles a bare ';' class path; the cloud's linux shims swap it for ':'.
ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT"; printf -- '-cp "%s"\n' "$GSON"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$RUNARGS"

javac @"$ARGS" "$T/TemplateSpec.java" "$T/TemplatePlan.java" "$T/TemplateCopier.java" "$T/TemplateShelf.java" \
  tools/jvm-harness/TemplatesTest.java || exit 1
[ -f "$OUT/TemplatesTest.class" ] || { echo "no TemplatesTest class: the compile did not run"; exit 1; }
java @"$RUNARGS" TemplatesTest || exit 1

# The door: Studio's "Start new project" sheet offers the gallery, and the new-project flow opens it.
grep -q "onStartFromTemplate" app/src/main/java/com/fadcam/ui/faditor/VideoSourceBottomSheet.java \
  || { echo "FAIL: the source sheet has no template row"; exit 1; }
grep -q "TemplateGallerySheet.show" app/src/main/java/com/fadcam/ui/studio/NewProjectFlow.java \
  || { echo "FAIL: the new-project flow does not open the gallery"; exit 1; }
echo "ok   Start new project offers Start from a template"
# A template project is made like every new project (true layer order).
grep -q "StudioLayerOrder.newProject" "$T/TemplateMaker.java" || { echo "FAIL: TemplateMaker skips StudioLayerOrder.newProject"; exit 1; }
echo "ok   template projects start through StudioLayerOrder.newProject"
