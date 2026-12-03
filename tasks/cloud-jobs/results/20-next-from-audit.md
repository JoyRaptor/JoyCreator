Picked: Before/after thumbnails on a Joybot result card (Joybot table row 16, BOT-4 M6) (Joybot)

# Job 20 result (queue position 12)

## Why this pick
Slot 2 of the open items. The ranked list's items are landed, covered or taken by the other nine runs (#11 scrubber by three
branches, #14 slice, #15 loud moments, Joybot "Done" per item, model routing twice, AI-app launch buttons). The Tricks tool
(table row 7) turned out to be built already (`do_trick`, `TrickWords`, STATE row "Show me a trick"), so the audit was wrong
there. Before/after thumbnails (row 16) were open, medium, and nobody had them.

## What was wrong
A Joybot result card said what changed in words only. You could not see the difference without opening the Studio.

## What changed
- New `joybot/BeforeAfter.java`: pure logic that picks the moment to show (first clip that is new, moved, longer or shorter;
  frame one for a title, canvas, text/picture layer, transition or captions) and returns nothing when the change isn't
  visible (a transcript, silences, audio, no picture at all).
- New `joybot/FrameGrab.java`: a small frame of the video at a project time, using the editor's own time mapping (trims, speed,
  loops); pictures work too; a slide gives none.
- `DirectRunner`: reads the pair after a changing run (before from the project as it was, after from the saved one).
- `JoybotChatViews.beforeAfter` / `addBeforeAfter`: two tiles, Before and After, with hover labels, the moment named below
  ("At 0:30") and a note that it is the footage only. An empty before says "Nothing here yet". No pair if either frame can't be read.
- `ChatAssistantActivity.showDirectResult`: puts the pair in the card above Undo / Show me. No off switch.
- `tools/jvm-harness/BeforeAfterTest.java`, `run-beforeafter.sh`. STATE row, BOT-4 card tick, audit row marked
  "built by cloud job 20-next-from-audit-47166345412, phone check owed".

## Test
Failing first (on today's code, `BeforeAfter` does not exist): `error: file not found: .../BeforeAfter.java`
(`results/20-beforeafter-fail-first.txt`). After: `14 passed, 0 failed`. Neighbours: `run-ideas.sh` 1419 passed, 0 failed;
`run-actions.sh` 8 passed, 0 failed. `:app:compileDefaultDebugJavaWithJavac` compiles (`--no-configuration-cache`).

## Needs the real phone (Note 9)
- Run a Joybot job that cuts or adds a clip: the card shows Before and After, sensible frames, no stretching, sensible height.
- Transcribe-only jobs show no pair. Run from the lobby too.
- Check a long project: grabbing two frames shouldn't make the card slow to appear.

## Not done
- Pictures are the source footage, not the composited frame (no captions or layers); that needs the export compositor.
- A cut in the middle of a clip is shown at that clip's start, which may look the same; a finer pick needs the cut positions in the facts.
- No Help topic yet (pending).
