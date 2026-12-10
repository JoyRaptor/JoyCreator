# STU-2: After an undo, the preview keeps showing a removed slide

**Milestone:** M1  ·  **State:** 🟡 ✔ landed 10-28 (77d27970c re-applied on the current editor; 1a7a8637e keeps the playhead inside after a shortening redo); agent-checked on the Note 9  ·  **Owner:** lead  ·  **Checked:** 2026-10-28

## Why it matters
Ask Joybot for a title slide, undo it, and the slide stays on screen. It looks like undo failed.

## Done when
- [ ] The fix is on `joy-creator` and phone-proven: Joybot makes a cinematic title slide, open the editor,
      tap Undo, and the preview shows the video, not the slide. Redo brings the slide back.
- [ ] STATE row updated.

## Where it stands
Fix `f46e45c67` ("undo/redo puts the preview back on the right kind of clip") lives only on branch
`claude/dazzling-satoshi-75a363`. It was type-checked, never built, never phone-tested. It adds
`refreshPreviewSurfaceAfterUndoRedo()` at the end of every undo and redo in `FaditorEditorActivity`; the
method is **not** on `joy-creator` (checked 10-27).

## What is left
- [ ] Re-apply the change on current `joy-creator` (the editor has moved a lot since 10-14; cherry-pick will
      likely conflict, so re-apply by hand: about 70 lines in one place).
- [ ] Make sure ordinary undos (volume, text colour) do not move the player (the old "undo snaps to the start" bug).
- [ ] Build, phone test as above, STATE row.

## Files and traps
- `FaditorEditorActivity.java` is about 46k lines and touched by many lanes: small, unique anchors only;
  STU-3 also edits it heavily, so do these one after the other.

## Phone check 2026-11-04 (agent, Note 9, build of `joy-creator` at the commit below)

Added a text layer in the sandbox project "S3 undo check", pressed Done, then Undo: the toast said "Undid: Add text overlay", the layer left the timeline, the text left the preview at once, and Redo became available (undo 0 / redo 1). Phone 28.5 C at the end, no throttling seen. Not covered: the owner's exact Joybot title-slide case (needs an AI key and Wi-Fi), and ordinary undos such as volume or text colour.
0b39ba0b7

## 12-10: proven on the emulator

- The fix was already in (77d27970c refresh after every undo/redo; 1a7a8637e playhead after a shortening redo). New emulator test `motion/emu/StudioUndoPreviewTest` (`tests=undo` on the stu7 motion emulator workflow): Joybot title slide undo takes it off the preview and redo brings it back; a volume or text colour undo/redo leaves the playhead at 2500 ms.
- Runs: honest 48495199832 and 48512442851 pass. Fail-first: old `updateCurrentTimeDisplay(0)` fails 48498769621 (playhead 1900, expected 2500); refresh removed fails 48512453434 ("after Undo the slide has left the preview").
- Not covered: undo while playing, the real Joybot render. Owed after the rush: Note 9 look (STU-2a).
