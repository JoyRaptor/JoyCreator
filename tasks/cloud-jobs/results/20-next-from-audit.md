Picked: Capture tablet layout, ranked #14 (Capture / SHELL-61), first slice: a reading column on wide windows

# Job 20 result (fourth run)

## Why this pick
Ranked #1 to #10, #12 and #15 are landed or covered by other result notes or open branches (the Joybot "Done" row is on
another branch). #11 is large, #13 waits on the owner's front-door pick. #14 has two halves. The disk-full half is already built
(`RecordingRoomWatch`, `StorageProbe`, STATE row 116 with a Note 9 proof), so the audit's "nothing found" was wrong for it.
The Capture tablet half is what is left.

## What was wrong
On a tablet or a wide window the Capture page (camera home, and screen-record home which extends it) had no wide-window rule:
the phone layout stretched across the whole screen. Settings pages already keep to a 640 dp reading column; Capture did not.

## What changed
- `app/src/main/java/com/fadcam/ui/HomeFragment.java`: now `implements ContentColumn.Page`, so `MainActivity`'s existing
  `ContentColumn.watch` centres it in the 640 dp column on a wide window. `FadRecHomeFragment` inherits it.
  Phones held upright add zero padding, so the phone look is unchanged. Background still fills the window.
- `tools/jvm-harness/run-capture-column.sh`: new check (source check plus `SizeClassTest`, 33 pass).

## Test
Failing first, on today's code: `FAIL: .../HomeFragment.java is not a ContentColumn.Page (Capture stretches across a tablet)`.
After the change: `capture-column: source checks pass`, `33 passed, 0 failed`.
`:app:compileDefaultDebugJavaWithJavac` compiles (run with `--no-configuration-cache`).
The test is a source check, not a layout test: there is no emulator here.

## Needs the real phone / a tablet
- Note 9: Capture looks exactly as before (no extra side padding).
- A tablet (or split-screen wider than 640 dp): the Capture page sits in a centred column, the preview still draws and records,
  and the storage/recording cards are not squashed.

## Not done
- A real two-column Capture layout (preview on one side, cards on the other, `sw600dp` resources) needs seeing on a tablet; this
  is the cheap safe slice only.
- Tablet layouts for the rest of the shell (SHELL-61) beyond Lobby, Library, Settings and now Capture.
