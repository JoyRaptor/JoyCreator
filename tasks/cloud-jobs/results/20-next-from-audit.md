Picked: Before/after thumbnails on a Joybot result card (Joybot table row 16, BOT-4 M6) (Joybot)

# Job 20 result (queue position 16)

## Why this pick
Slot 6 of the open list. Ranked items 1-10 already have cloud results, 11 and 15 and the Joybot routing and AI-launcher
items are taken by open `cloud-job/20-*` branches, and 12-14 had slices built or wait on the owner. "Tricks tool" (row 7)
turned out to be already built (`JoybotDirector.trick`, `do_trick`; the audit row is stale), so I took row 16.

## What was missing
After Joybot changed a project, his card said it in words only. You could not see what changed.

## What changed
- `ai/joybot/BeforeAfter.java` (new, pure): picks the moment to show: a new slide or clip, a new text/picture/visualizer
  layer, a new transition (at its seam), an opening title, or captions turned on. Cuts, transcripts and filler removal give
  "none" (one frame can't show them), so those cards have no pictures.
- `ProjectFacts` / `ProjectFactsReader`: now also record where each layer starts and where each transition sits.
- `DirectRunner.Result`: carries the moment and the project before and after.
- `JoybotChatViews.addBeforeAfter` / `fillBeforeAfter`: two labelled pictures ("Before", "After", hover text) between the
  sentence and the buttons, house colours.
- `ChatAssistantActivity.addBeforeAfter`: draws both frames off the main thread with the export's own compositor
  (`ComposedFrame`), scaled down; if neither can be drawn the row is removed. Undo is unchanged (still one step).
- Docs: audit row 16, BOT-4 card, `tasks/STATE.md` row (help mapping pending).

## Test: failed first, then passed
- New `tools/jvm-harness/BeforeAfterTest.java` + `run-beforeafter.sh` (12 checks). First run, before the class existed:
  `error: file not found: .../joybot/BeforeAfter.java` (compile failure = fail). After: `12 pass, 0 fail`.
- Neighbours: `run-ideas.sh` 1419 passed, 0 failed; `run-actions.sh` 8 passed, 0 failed.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passes.

## Needs the real phone (Note 9)
Make a change with Joybot (add a slide, a title, captions) and look at the card: both pictures appear, Before then After,
no stutter while they draw, long-press shows the hover text. Not seen on a device.

## Not done / notes
- Only the direct ideas (DirectRunner) get pictures; changes the AI model makes through tools in a free chat, and the review
  card for a computer AI, do not yet.
- `run-joybot-bench.sh` fails to compile in this runner on an unrelated file (`HandoffHost` / `RoomShot`), so I could not run it.
- Help topic for this is still pending.
