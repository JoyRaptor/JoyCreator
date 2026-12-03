Picked: Help answers for the STATE features that say "Help: pending" (Joybot, audit table 2 row 8, BOT-2 core), the 12-03 rows slice

# Job 20 result (run 47170396862, queue position 38)

## Why this pick
My slot was the 9th open ranked item. Items 1-10 already had result notes or branches, and 11-12 and 15 were taken by other
open `cloud-job/20-*` branches. I checked the Joybot rows too: the Tricks tool (row 7: `TrickWords`, `do_trick`, STATE row) and
"Show me around" (row 4: `LobbyGuide` tour, `joybot_tour` help) are already built, so those audit rows are stale. Row 93
(retire `AvatarToggleView`) is tied to an open owner call. So I took row 8, help coverage, which no one had touched.

## What was wrong
Ten features landed this week on `joy-creator` (and in the STATE catalogue) said "Help: pending", so asking Joybot about
them got a wrong answer or none: "export from the playhead" got the plain Export answer, "End region here" got nothing,
"screen recording in landscape" got the generic screen-record answer, "add eyelids to my avatar" got the one-line Avatar text.

## What changed
- `app/src/main/java/com/fadcam/ui/faditor/ai/joybot/HelpBook.java`: 10 new topics, each naming controls by the exact words
  in the strings: `export_range`, `studio_region_chip`, `record_orientation` (also says Android 14+ asks every take),
  `capture_tablet`, `avatar_eyelids`, `avatar_limbs`, `avatar_arrange`, `avatar_colour_sets`, `sprite_split_keeps`,
  `sprite_frames_folder`. (The Capture Profiles row is hidden, so it has no answer.)
  The Avatar answers take "Take me there" to the Avatar room and disappear if the launch list hides it, like the other topics.
- `tools/jvm-harness/IdeaEngineTest.java`: 23 natural questions that must find each topic.
- `tasks/STATE.md`: 10 rows now point at their help topic instead of "Help: pending".
- `tasks/audits/UNBUILT_ASKS_20261202.md`: row 8 marked as a slice built by this job, phone check owed.

## Test
- Failed first, on today's code: `20-help-gaps-fail-first.txt` (23 failed, 1419 passed; the questions found the wrong topic or none).
- After: `20-help-gaps-pass.txt` (`bash tools/jvm-harness/run-ideas.sh`: 1463 passed, 0 failed). This suite also holds the
  existing 148-topic checks (unique ids, valid routes), so no old question changed its answer.
- App compile: see the line at the bottom.

## Needs the real phone (Note 9)
Ask Joybot each of the questions in the harness list and read the answer against the screen. Nothing else changes.

## Not done
Help for the JoyBrush layer ops, Home recorder, Joy packs, Settings hub v2 and the other "pending" rows (Avatar rows 22-29 are
not built yet; the face-capture rows are older). Those remain open under row 8. The sprite keyboard help waits for its own
branch to land.

App compile: `./gradlew :app:compileDefaultDebugJavaWithJavac` finished with no errors.
