Picked: Before/after thumbnails on a result card (Joybot, BOT-4 M6, table 2 row 16)

# Job 20 result (queue position 14, run 47165855344)

Why this one: slot 4 of the open list. Ranked items 1-11 and 15 are built or taken by other branches; "Show me around" and the
trick action turned out to be built already (the audit is stale there). Before/after cards were genuinely unbuilt.

## What was wrong
When Joybot changed your video (trim, cut, delete, add a clip) his result card only had words. You could not see what changed.

## What changed
- `BeforeAfter.java` (new, plain Java): compares the video clips of the project before and after, finds the first place the
  picture differs and names one source frame for each side. Cut at the end: the last kept frame against the first frame past it.
  Added or removed clip: the empty side says "Nothing here". Sound, text, layer or slide-only changes give no strip (better none
  than a wrong picture).
- `ProjectFacts` / `ProjectFactsReader`: each clip now carries its source and in-point. `DirectRunner.Result.before` keeps the before snapshot.
- `JoybotChatViews.addBeforeAfter`: the Before | After strip with hover labels, above the card buttons.
- `ChatAssistantActivity`: frames read on a background thread with `PartThumbs`, strip added when ready.
- Docs: `tasks/STATE.md` row, BOT-4 card ticked, audit row 16 marked "built by cloud job 47165855344, phone check owed".

## Tests
- Failing first: `tasks/cloud-jobs/results/20-beforeafter-fail-first.txt` (the class did not exist, test cannot compile).
- Passing: `tools/jvm-harness/run-beforeafter.sh` 12/12 (`20-beforeafter-pass.txt`).
- Neighbours: `run-ideas.sh` 1419 passed, 0 failed; `run-joybot-bench.sh --recipes` 13/0.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passes.

## Needs the real phone (Note 9)
Trim a clip via Joybot and look at the card: two pictures, labelled, hover text; delete a middle clip; add a clip. Frames are
source frames (not a rendered composite), so effects, text and canvas are not in them.

## Not done
Rendered composite frames (needs the compositor off-screen); before/after for text/layer/sound changes; help topic for the strip.
`run-joybot-bench.sh` without flags reports 0/65 for the "fake" provider; I did not investigate it (not touched by this change).
