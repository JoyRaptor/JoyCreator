# Pen buttons: side button and remote button (W1-P030, W1-P031), 2026-12-09

Status: built; checked with the events Android sends, cloud emulator (`jb_pen_buttons`, `jb_lock_sketch` 51565244236) and the Note 9 (queue 1460), 12-24 (`PenButtonBench`, bench case `penbuttons`). Left: the owner's own pen.

## What it does for the artist

Open Joybot's menu, group **Pen**, section **Pen buttons**. Five rows; tap a row to go to its next choice, and "Off" turns it off.

| Row | Default | Other choices |
|---|---|---|
| Side button, one press | Flip the knife between laying and scraping | Off, swap to your previous colour, undo |
| Side button, two quick presses | Off | swap colour, flip knife, undo |
| Remote button, one press | Undo | Off, play or pause, onion skin |
| Remote button, held | Off | play or pause, onion skin, undo |
| Remote button, two quick presses | Off | onion skin, play or pause, undo |

- Neither button does anything while a line is being drawn, and a press that was waiting for a second press is forgotten.
- The side button is read while the pen hovers (a press with the tip on the glass is still the old lasso / eyedropper gesture of R42, untouched).
- Knife flip = the knife's "Pressure" step (lays more paint / digs deeper), kept in the brush's saved settings. A brush that is not a knife says so in plain words.
- "Colour pair" = the two most recent colours (there is no stored pair): each press swaps between them.
- Remote: only plain Android key events are read (camera, headset hook, play/pause, stylus-button keycodes). Samsung's SDK is not available, so true air motions (swipes, circles) are NOT built.

## Where the code is

- Rules, pure: `joybrush/core/.../input/PenTricks.kt`, `ClickResolver.kt`, `PenTrickMapper.kt`; `chrome/KnifeFlip.kt`.
- Events: `joybrush/androidkit/.../input/PenTrickAdapter.kt` (fed from the canvas's existing raw-event tap, so `JbCanvasView` is untouched).
- Wiring and the settings rows: `JoyBrushActivity.kt`; `BoardRuntimeController.togglePlaySelected` / `toggleOnionSelected`.
- Tests: `PenTrickMapperTest`, `KnifeFlipTest` (core).

## Checked 12-24 (jb-lines)

- `tools/cloud/emulator/scripts/jb_pen_buttons.sh`: the side button flips the knife and back; held, or the pen leaving with it down, is not a press; two quick presses
  swap the colour and one still flips; mid-stroke it does nothing; drawing with it held selects; the four remote keys undo; held plays; everything off does nothing.
- Presses are timed by when Android says they happened, so a busy screen never turns a hold into a press (`PenTrickAdapterTest`).
- A headset's play button sends the same keys as a remote and undid the last stroke: it is told apart by its name (`PenTrickMapper.isHeadset`).

## Owed (the owner's own pen)

1. Hover the pen over the page with a palette knife in hand and click the pen's side button: does the knife switch between laying paint and scraping, and does it feel handy?
2. Draw a line, hold the pen away from the phone and click its button: does the line go away (Undo)? Swipes and circles in the air are not built: they need Samsung's own pen kit. If nothing happens, Pen diagnostics shows which key the pen sent; add it to `PenTrickMapper.REMOTE_KEYS`.
