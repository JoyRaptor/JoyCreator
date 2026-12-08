# STU-3: Timeline bookmarks and regions

**Milestone:** M1  ·  **State:** 🟡 ✔ landed 10-28 (b3c2b23b0 + the popup-over-export fix 46f865348); every check below agent-passed on the Note 9 10-28 (screens in `C:/Temp/qa-marks-20261028/`); left: the owner tries it, STATE help, Joybot's `add_marker`  ·  **Owner:** lead  ·  **Checked:** 2026-10-28

## Why it matters
The owner asked for it on 10-23 (tapping and holding the playhead timestamp did nothing). It gives named
bookmarks, In/Out regions, looping a region and exporting just a region: everyday editing comfort.

## Done when
- [ ] On `joy-creator`, built, and phone-proven on the Note 9: tap the timestamp drops a bookmark; hold
      opens the marks popup; named marks; In/Out regions; loop a region; export a region (video and audio-only);
      undo and redo; reopen keeps everything.
- [ ] The owner has tried it and is happy with the feel.
- [ ] STATE row, with help mapping; Joybot's `add_marker` can then be switched on (it was held until marks join undo).

## Where it stands
Built by a Codex session on 10-23/24 in the main folder and **never committed**. Saved on 10-27 in
`rescue/main-folder-20261027` (`94a5f7e69`). Codex's own notes (in that branch's `tasks/todo.md` and
`tasks/road_map.md`) say:
- 68 focused checks pass (migration, save-failure protection, saved undo, loop boundaries, export planning);
- built into an APK on 10-24 and the new code confirmed inside it;
- **on the Note 9: tap drops a bookmark and hold opens the menu (proven)**; a popup-height layout bug was being fixed when the session stopped (10-24 13:02);
- not yet proven: playback loop timing, exported region files, the rest of the popup.
- Owner-approved design: `tasks/SPEC_TIMELINE_MARKS_20261023.md` (in the rescue branch).

## What is left
- [ ] Re-apply the rescue branch's markers changes onto current `joy-creator`: new `ui/faditor/markers/**`,
      `strings_timeline_marks*.xml`, `tools/jvm-harness/markers/**`, and the edits to `FaditorEditorActivity`,
      `ExportManager`, `ExportService`, `EditorTimelineView`, `AudioLayerSync`. Diff each against the rescue base
      `fb8042841` to see exactly what Codex changed.
- [ ] Land the spec file too.
- [ ] Finish the popup-height fix; run `tools/jvm-harness/markers/run.ps1`.
- [ ] Build, then the phone checks above; then ask the owner to try it.
- [ ] STATE row; tell the Joybot lead `add_marker` can go live.

## Files and traps
- Big edits to the same editor file as STU-2: do one, push, then the other.
- Codex also completed a half-done `WaveformOverlayView` refactor to get the build through; check that change is in the rescue branch.

## Phone check 2026-11-04 (agent, Note 9, fresh `joy-creator` build, sandbox project "S3 undo check")

- Tap on the pink playhead timestamp chip drops a bookmark (chip flashes, Undo count 1). The bottom-left time keeps Jump to Time, as specced.
- Hold on the chip opens "Marks & regions": Bookmarks 1 / Regions 0, "Bookmark 1" at 2s with a rename pencil, previous/next arrows, Set In / Set Out, Bookmark at playhead, Loop off, Export 0.
- Set Out at 8s showed "Region Out captured" and the pill read "Out 8s . set In".
- Not done: finishing a region (Set In after Out), Loop timing, region export (video and audio-only), rename, reopen-keeps-marks, undo of a mark. Phone 28.6 C, no throttling.

## 12-04: seen on the cloud emulator (side session, Studio unbuilt asks)
- Cloud jobs 06 and 20 had built every region band, the "End region here" chip and previous/next mark. The whole flow
  (drop a mark from the time chip, Set In, tap outside, scrub, End region here) works on the cloud emulator.
- Added: a mouse or pen resting on a ruler mark names it (`markers/MarkTip`). The chip covered a timeline row; it now
  sits just above the timeline (`markers/ChipPlace`). Tests: `tools/jvm-harness/run-marks.sh`.
- Still owed on a phone: the checks listed above (loop timing, region export, rename, reopen, undo).

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator, after the 12-04 changes: bookmark, rename, Undo twice and Redo twice, region (Set In, then End region here), **Loop** keeps playback inside the region (without a loop it ran on to 19 s), reopen keeps marks and loop (runs 48103306515, 48109540039; [marks](../screens/phone-sweep-20261208/marks_1.jpg), [more](../screens/phone-sweep-20261208/marks_2.jpg), [loop](../screens/phone-sweep-20261208/marks_loop.jpg)).
- ⬜ **Region export** cannot run on the emulator (FFmpegKit has no emulator build; the loudness pass before export stops the app there). Phone owed, with `add_marker` through the bridge.
