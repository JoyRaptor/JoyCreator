#!/usr/bin/env bash
# IdeaEngineTest — Joybot's suggestion tree, off device. Pure Java: only the androidx
# annotation stubs are needed, so this compiles in seconds and never touches Gradle.
#
# Usage:  bash tools/jvm-harness/run-ideas.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-ideas
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ProjectFacts.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Idea.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Recipe.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/IdeaEngine.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HowTos.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PlayerIdeas.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PlayerEditIdeas.java \
  app/src/main/java/com/fadcam/ui/player/PlayerHands.java \
  app/src/main/java/com/fadcam/ui/player/LookPart.java \
  app/src/main/java/com/fadcam/ui/library/LibraryItem.java \
  app/src/main/java/com/fadcam/ui/library/LibraryKind.java \
  app/src/main/java/com/fadcam/ui/library/Find.java \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/his/UndoNoun.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/his/WhoseStep.java \
  app/src/main/java/com/fadcam/ui/library/VideoKeep.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEdit.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEdits.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEditWords.java \
  app/src/main/java/com/fadcam/ui/player/edit/EditTrail.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/StoryBoardIdeas.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Outcome.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Fillers.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ChapterTitles.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/SlideFlow.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HelpBook.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HelpWords.java \
  app/src/main/java/com/fadcam/launch/LaunchList.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HonestClaim.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HonestTongue.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PlainTrouble.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CellTags.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JobKey.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/DrawingFacts.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/SpriteOptions.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CaptureRules.java \
  app/src/main/java/com/fadcam/fadrec/ui/BubbleCorner.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Greeting.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/InkAlign.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/TipBook.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JoybotWords.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/KeyCatcher.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/SetupTalk.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/WhatHere.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/AiProviders.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ToolDocs.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ToolRouter.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Preflight.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Shape.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CreateTree.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/LobbyGuide.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/RoomIcons.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JokeBook.java \
  app/src/main/java/com/fadcam/ui/lobby/TrickWords.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/RoomColours.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/SlideContract.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/SlideDesigns.java \
  tools/jvm-harness/HonestTongueCases.java \
  tools/jvm-harness/IdeaEngineTest.java || exit 1
[ -f "$OUT/IdeaEngineTest.class" ] || { echo "no IdeaEngineTest class — compile did not run"; exit 1; }
java -Dstdout.encoding=UTF-8 -cp "$OUT" IdeaEngineTest
