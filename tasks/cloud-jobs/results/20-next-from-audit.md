Picked: Library font tiles show a real sample line (audit Table 1 row 3, job 14 step 3.1) (Library; queue position 1)

Ranked items 1-15 each already have a result note, a branch or a landing. The VisLab "unreadable look" row (VL-01) is already
fixed on joy-creator (`StudioVis.cannotDraw`, commit 27059ab1a); the audit row is stale.

**What was wrong:** a font tile in the Library drew the font's name and just "Aa". A symbol or capitals-only font could show
boxes, and a good font told you little about itself.

**What changed**
- New `app/src/main/java/com/fadcam/ui/library/LibraryFontSample.java` (pure Java): picks the longest sample line the font can
  fully draw ("The quick brown fox 123", then shorter or capitals-only versions, down to "Aa"), or none.
- `LibraryThumbs.bind` uses it (asks the font with `Paint.hasGlyph`). If the font draws none of it, the tile keeps the kind's
  glyph instead of boxes. Removed the now-unused `library_font_sample` string.
- Test `tools/jvm-harness/LibraryFontSampleTest.java`, runner `run-libraryfontsample.sh`.
- Audit row marked "built by cloud job 20 run 47239917161, phone check owed".

**Test:** failed first because the class did not exist (`20-fontsample-fail-first.txt`: javac "file not found"); then 5/5 pass
(`20-fontsample-pass.txt`). `:app:compileDefaultDebugJavaWithJavac` compiles; `run-libraryclassifier.sh` has 0 failures.

**Needs the Note 9:** look at Library with a few fonts (a script font, a capitals-only font, a symbol font): the tile text may
be too long for a small tile (it wraps; not checked on a screen).

**Not done:** no animated or cached font previews (job 14 decisions); `tasks/STATE.md` not changed (small tile detail).
Picked: Avatar room round shape per layer, PARITY row 21: Turns, Nods, lies flat, stands off, keeps its shape, on the back (Avatar; queue position 27, slot 7)

Most of the ranked list is built or taken, and several audit rows are stale (VisLab unreadable-look fallback, tablet puppet drawer, named pins). "Retire AvatarToggleView" waits on an owner call. Row 21 was open, phone-free to build and not named by any other branch.

## What was wrong
The Avatar room could only make the head round (Turns, Nods). A body could not turn like a ball. A part inside a round shape had no way to be Stays put, Painted on or Sticks out, or to lie flat, stand off, keep its shape or sit on the back. The solver already reads all of those; only the controls and the edits were missing.

## What changed
- `app/src/main/java/cc/joycreator/avatar/file/RoundShape.java` (new, pure Java): the edits. Switching mode drops settings that no longer apply (flat only for Sticks out, keep only for Painted on), so no stale value steers the solver.
- `app/src/main/java/cc/joycreator/avatar/ui/RoundSections.java` (new): "Round shape" for a body (turn it like a round thing, Turns, Nods, turn right round) and "On the round shape" for a part inside one. Every control has a hover label and is one named undo step.
- `ui/PartsView.java`: one line to show the block on any part's card. The head keeps its own block.
- `tools/jvm-harness/RoundShapeTest.java`, `run-avatar-round.sh` (added to `run-studio-all.sh`), `tasks/avatar/PARITY.md` row 21 (now 🟡), audit row marked built.

## Tests
- Failing first: `bash tools/jvm-harness/run-avatar-round.sh` on the old code did not compile (no `RoundShape`). Output: `tasks/cloud-jobs/results/20-round-fail-first.txt`.
- After: `RoundShapeTest: 26 passed, 0 failed` (`20-round-pass.txt`).
- Neighbours pass: avatar-partops 58, avatar-stack 13, avatar-look, avatar-edit 29.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeded.

## Needs the real phone (Note 9)
Everything on screen: the two new blocks on a part card, and the parts actually sliding round, lying flat or showing on the back in Perform. Nothing was seen on a screen.

## Not done
- No planted-fault run of the test.
- Hard-coded English in the new block, matching the neighbouring Set up sections, so a later strings pass should move it.
- Other open avatar rows (6, 24, 25, 33, 36) are untouched.
