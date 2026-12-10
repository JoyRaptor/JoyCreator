# JoyBrush tools lane, 12-09 (claude/jb-tools-20261209)

## TWN-b: "Tween to next frame" is a tick box
- Cloud emulator run 48382203758 (phone profile, app built from 440771de9): the frame menu shows a house tick box above
  its rows (off = outlined, on = cyan with the tick cut out), hover label "Tween to next frame: this frame's lines slide
  into the next frame while the clip plays and in exports". One tap ticks it and leaves the menu open; after Back, frame 1's
  strip cell is cyan with a cyan x2 (held 2 ticks in the same step); one Undo put both frames back.
- Host tests: `BoardPanelsKitTest.aMenuSettingIsATickBoxThatStaysOpenAndSaysWhereItStands`, `FrameTweenToggleTest`.

## TWN-c: Play all export carries tweens
- `SceneAnimExportPlan` samples the screen's own player step (`ClipPlaybackScheduler.step`) when a clip tweens;
  `SceneAnimExportRunner` swaps in the engine's redrawn tiles for each clip showing an in-between.
- Host: `SceneAnimExportTest` (three new cases: every in-between carried, plain frames with a warning without the engine,
  a GIF keeps each in-between). Cloud jb-androidkit 1494/0, jb-core 3131/0, jb-android passed.
- **Note 9** (phone queue entry 63, APK 4dd0fdf20, 12-09 15:46-15:51, CPU peak 60 C during the probe, no throttling seen):
  `tweenProbe` passed every phase incl. the new `play_all_export_carries_in_betweens`:
  `{"pngFrames":5,"gifPictures":5,"sameAsClipExport":true}` (Play all PNG frames are byte-identical to the clip's own
  PNG frames export, in-betweens included).

## SEL-f: copy paint to other apps
- Copy or Cut of a paint selection also puts a PNG (the selection's box, straight alpha, clear around the shape) on the
  phone's clipboard through the app's FileProvider; Joy Brush keeps pasting its own exact copy.
- Host: `PaintClipPictureTest` (premultiplied to straight colour, two tiles, empty selection).
- **Note 9** (same run): `selectPaint` bench 11/11 passed, and after its More > Copy the app cache held
  `jb-clipboard/<time>-Joy Brush paint.png` (4589 bytes). Not checked: pasting it into another app (needs a person).
