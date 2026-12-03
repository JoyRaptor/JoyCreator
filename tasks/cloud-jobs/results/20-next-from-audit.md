Picked: Before/after thumbnails on a result card (Joybot table row 16; BOT-4 M6) (Joybot)

# Job 20 result (run 47165909694, queue position 15)

## Why this pick
Ranked #1 to #10 are landed; #11 is taken by four open branches; #12, #14, #15 have slices landed or on branches; #13 waits on
the owner. The audit's Joybot "Tricks tool" (row 7) is already built (`do_trick`, STATE row "Show me a trick"), so I skipped it.
Rows 11, 15 and 20 are taken by open branches. Row 16 (before/after thumbnails) is unbuilt and named by no branch.

## What was wrong
When Joybot changed your video his result card said it in words only ("Added a visualizer."). You could not see what had changed
without opening the Studio.

## What changed
- `joybot/BeforeAfter.java` (new, pure Java): decides when pictures are worth showing (only a change you can see: visualizer, title,
  text/picture layer, transition, captions on, new clip or slide, new canvas; not a transcript, cut or sound change) and which moment
  to show (just after the new thing starts, else the middle, always inside the video).
- `JoybotEyes.thumb`: a small frame from the export's own compositor.
- `DirectRunner`: after a run that changed something visible, draws the same moment before and after (on the worker thread) into
  `Result.beforePic/afterPic`. If either picture can't be drawn, neither is shown.
- `JoybotChatViews.beforeAfter` and `ChatAssistantActivity.showDirectResult`: two labelled pictures under the card title, hover
  labels and screen-reader text; Undo, Show me and the rest are unchanged. Always on, no switch.
- Docs: audit row 16, `STATE.md`, BOT-4 card.

## Tests
- Failing first: `tasks/cloud-jobs/results/20-beforeafter-fail-first.txt` (the class did not exist). Then
  `bash tools/jvm-harness/run-beforeafter.sh`: 15 passed, 0 failed (`20-beforeafter-pass.txt`).
- Neighbours: `run-ideas.sh` 1419 passed, `run-actions.sh` 8 passed. `./gradlew :app:compileDefaultDebugJavaWithJavac` passed.

## Needs the real phone (Note 9)
Run a Joybot step that adds a visualizer or title in the Studio chat and look at the card: do Before and After show, at the right
moment, and how long the first render takes on a long raw recording. Check landscape/tablet width.

## Not done
No phone look. Help topic mapping pending. The picture is of the video frame only; it doesn't mark what changed in it.
