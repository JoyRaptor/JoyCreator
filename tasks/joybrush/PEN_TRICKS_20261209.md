# Pen buttons: side button and remote button (W1-P030, W1-P031), 2026-12-09

Status: built, unit-tested in the cloud, NOT tried with a pen. Needs a pen on the Note 9.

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

## Owed (needs the pen, after the rush)

1. Hover the S Pen over a palette knife, press the side button: note says "Knife: scraping" and the next stroke digs; press again, "laying paint".
2. Set the double-press row to swap colour: two quick presses swap colours, one press waits a moment then flips the knife.
3. Press the button mid-stroke: the stroke is not affected.
4. Remote: find which keycode the Note 9's remote sends (Pen diagnostics) and confirm it is one of the four handled; if not, add it to `PenTrickMapper.REMOTE_KEYS`.
5. Hold the remote with Play set: an animation clip plays; hold again stops it.
