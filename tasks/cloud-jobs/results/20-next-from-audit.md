Picked: Library-wide B-roll index (Joybot, BOT-4 M8, audit Joybot table row 17)

Run 47170127978, queue position 44, slot 4. The ranked list's items all have result notes, landed work or open branches
(the Studio scrubber, routing, before/after and others are taken by open `cloud-job/20-*` branches), so I took the fifth open
table item that needed no owner pick and no phone to build: row 17.

## What was wrong
Joybot could look at pictures only in the small "b-roll bucket" folder (`tag_broll_assets`). Everything else in the Library
(photos, recordings, clips, images in the Joy Creator folder) was never looked at, so he could not answer "find my beach shots".

## What changed
- `app/.../ai/joybot/LibraryTagIndex.java` (new, pure Java): decides what to tag next (never tagged or replaced, newest first,
  fonts skipped), keeps tags only while size and time still match, prunes entries of deleted files, ranks search
  hits (whole tag 3, part of tag 2, sentence 1), and sets the pace: smaller batches and a 3.2 s gap for free models, and a
  cool-down after "slow down" that grows 1, 2, 4... minutes up to 30.
- `app/.../ai/LibraryTagStore.java` (new): saves the index in one private file, written through a temp file so a kill keeps the old one; also remembers the cool-down across runs.
- `app/.../library/LibraryMediaScan.java` (new): lists the Library's pictures and videos from the Joy Creator folder.
- `AIToolExecutor.java`: two new Joybot tools, `tag_library_media` (batch, cached, paced, stops politely on 429) and
  `find_library_media` (search; says how many items are still waiting). `ToolRouter.java`: both filed under "media".
- Docs: audit row 17, BOT-4 card line, `tasks/STATE.md` row.
- Old `tag_broll_assets` is untouched.

## Tests
- `tools/jvm-harness/LibraryTagIndexTest.java` with `run-libindex.sh` (36 checks).
- Failed first: before the class existed the run stopped with `file not found: .../LibraryTagIndex.java`
  (`tasks/cloud-jobs/results/20-libindex-fail-first.txt`). After: "LibraryTagIndexTest: all passed".
- Neighbours: `run-actions.sh` 8/0, `run-ideas.sh` 1419/0, `run-promptbudget.sh` 50/0.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Needs the real phone (Note 9)
Ask Joybot with a seeing model and a key to "tag the library", then "find beach shots". Check that the folder scan is quick, the 429
wait message reads well, and video frames get tagged. Never run against a real model here.

## Not done
- No on-screen button or progress card; it is reachable only by asking Joybot.
- In-app items (drawings, sprite sheets) are not indexed, only pictures and videos in the Joy Creator folder; the old b-roll bucket's own tags are not merged in.
- The idea engine does not yet offer "index your Library"; help topic pending.

---

# Earlier run (kept from the landed note)

Picked: Keyboard shortcuts in the sprite editor (SpriteLab), audit table row 9 (SPRITELAB_PARITY)

Slot 4 (queue 24). The items above it (capture, export range, bookmarks, Library, scrubber, routing, before/after, loud moments,
AI launchers, "done" per item, zoom readout) were landed or taken by other branches, so this one was untouched. The audit's
"Show me around" and trick rows are stale: both already exist.

**What was wrong:** the sprite editor could only be nudged by touch. A plugged-in keyboard did nothing.

**What changed**
- `app/.../sprite/SpriteKeys.java`: a small pure key map. Arrows nudge 1 pixel, Shift makes it 10; Space plays; Delete or Backspace
  takes the current frame out of the roll; Ctrl+Z undoes, Ctrl+Shift+Z or Ctrl+Y redoes.
- `SpriteSheetEditorActivity.dispatchKeyEvent`: uses the map. Typing in a text field is left alone. A held arrow is one undo
  step (it reuses the drag's step); Space and Delete ignore key-repeat.
- `tools/jvm-harness/SpriteKeysTest.java`, `run-sprite-keys.sh`; STATE row; audit row marked built.

**Test:** failing first: the test did not compile on old code (`results/20-sprite-keys-fail-first.txt`: "package ... sprite does
not exist"). After: `SpriteKeysTest: all passed`.

**Needs the real phone:** a keyboard on the Note 9 or tablet: arrows, Shift, Space, Delete, Ctrl+Z. The keys' effect on the
activity itself (not the map) is only compile-checked here. No hover label or help topic yet (help pending).

**Not done:** other sprite-editor keys (frame step, zoom). App compile: see the final line below.

**App compile:** `:app:compileDefaultDebugJavaWithJavac` passed (exit 0).
