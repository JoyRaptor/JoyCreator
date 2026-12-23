# JB-FINGERS: finger and pen modes in JoyBrush

**Milestone:** JoyBrush everyday use  ·  **State:** 🔨  ·  **Owner:** jb-tools  ·  **Checked:** 2026-12-23

## Why it matters (for the user)
A pro wants the pen to draw and the fingers to steer; a child wants every finger to paint; someone recording a lecture wants the
page to stay put. One tap, or one word to Joybot, changes the whole set, and each person can make a set of their own.

## Done when
- [ ] Three modes come with it (Draw, Present, Kids), plus any number of the person's own: save, rename, copy, delete, back to default.
- [x] Changing a setting changes the mode you are in and is remembered; switching loses nothing of another mode.
- [ ] A mode is switched from settings, from Joybot (asked or tapped) and by a gesture; the new mode's name shows for a moment.
- [ ] Each finger gesture's job can be chosen; a drag shows its value while it runs; no two gestures can claim the same move (tested).
- [x] Kids: every finger paints at once, one Undo for the lot, and it takes a two-second hold to leave.
- [x] Two-finger zoom and turn, quick taps and palm rejection keep working in every mode (tested).
- [x] The modes file is plain text in the person's own folder and survives a reinstall.
- [x] STATE.md row.

## Where it stands: what existed before (2026-12-23, `8be3f7b4f`)
| Gesture or setting | What it did | Where |
|---|---|---|
| One finger | Paints until a pen has been seen, then slides the page; Select can take it ("one finger selects", off) | `JbCanvasView.penSeen`, `CanvasGestures.fingersNavigate`, `SelectTool.fingerSelects` |
| One finger held | Colour picker while painting (fixed time) | `Eyedropper.HOLD_MS` |
| Two fingers | Move, zoom, turn; tap = Undo | `CanvasGestures` |
| Three / four fingers | Tap = Redo / hide the buttons; a drag moves the page | `CanvasGestures.tap` |
| Side button, remote button | Five slots with a choice each | `PenTricks.kt`, Joybot's panel > Pen |
| Pen button held and tapped | Colour picker | `PenButtons.kt` |
| Eraser end | Always erases | `JbCanvasView.startStroke` |
| Smoothing, stabilizer | Sliders | Joybot's panel > Pen |
| Palm | A finger is ignored while the pen hovers and just after it lifts | `PALM_GRACE_MS` |

Nothing let anyone choose a finger's job, lock turning or zoom, set the hold time or a pressure range, or paint with several
fingers. Draft spec JB-2.02b (2026-09-29) covered taps and a cycling "tool finger"; this card replaces it.

**Concepts (public manual):** same kind of table: one finger's job with a stylus, a job for two-, three- and four-finger taps,
zoom and turn each on or off, hold with its own time, eraser end, pressure range. It has no saved modes, and nothing about a finger
drag that changes a value or walks through history. Those two are ours.

## Rules that keep gestures apart
1. The number of fingers down at once names the gesture; adding a finger promotes it and cancels what the fewer fingers had begun.
2. One or two fingers: up within a quarter second without moving = tap. Still for the hold time = hold, and then the drag is off. Moved = drag.
   Three or four fingers never land, press and lift together: their tap is timed from the last landing to the first lift and may roll
   14 dp; a drag needs all but one finger going the same way; one that was over at once is put back and counts as the tap.
3. Two fingers dragging is always the page's; only its zoom and turn can be switched off.
4. Three and four fingers choose up/down or sideways in the first few millimetres and keep it until they lift.
5. A pen always wins, and a palm is offered to nobody.
6. With every finger painting, no other finger gesture exists.

## What is left
- [x] Inventory, Concepts study, working page ([page](../joybrush/design/finger_modes_page.html))
- [x] JBF-m1 (3): modes, their file and the rules above in core, with tests; Draw default
- [x] JBF-m2 (3): the canvas obeys the mode: jobs, locks, live values, pen range, hold times
- [x] JBF-m3 (3): Kids: several strokes at once, one Undo
- [x] Second round (12-23, no row): more ways to ask (`FingerWords`, `FingerVocabulary`: it answers only when it knows every word), the side button
      held selects or nudges, Last tool (`core/chrome/LastTool`), sloppy taps, how to leave Kids, a shorter page
- [ ] JB-2.11b (3): hold at the end of a stroke to tidy it into a shape. The shape finder and the hold are built and tested
      (`core/shape/HoldToShape`, `ShapePerfecter`) but nothing on the canvas uses them. Needs: the pen's points and a clock fed to it, the tidy
      shape shown before the pen lifts, the rough stroke taken back and the shape laid with the same brush as one Undo (wet watercolour and oil
      cannot simply be taken back), a hold time of its own in the mode, a check with a real pen. Not shown anywhere until it works
- [ ] JBF-m4 (3): the settings screen in Joybot's place, after the owner's look at the page
- [x] JBF-m5 (2): asked of Joybot, with no AI: `ChatPane.fingerOrder`, `FingerTalk` (what may be an order), the `joybrush_fingers` tool, help `joybrush_fingers`; emulator walk `joybot_fingers`. Present is not offered at a recording: it would ask every time

## Files and traps
- `androidkit/CanvasGestures.kt`, `JbCanvasView.kt` (jb-paint and jb-lines also work here), `JoyBrushActivity.kt`.
- Joybot's words and buttons are joybot-closeout's; JoyBrush offers the calls through `JoybotEnv`.
- A resting hand never reaches the gestures: `androidkit/input/RestingHand` stands before the canvas and before the whole window. A finger that
  lands while the pen touches, or hovers or lifted under 0.4 s ago (page only), or is still down when the pen lands, is no finger. Test with `jb_rest_bench`.
- The canvas engine holds one stroke at a time: Kids must not start a second engine stroke.
- A finger beside the first in Kids is a lane of the same stroke (`FingerPens.kt`, `MediaCanvas.addFinger`); fill, smudge and
  push cannot share one, so theirs are laid when the last finger lifts and joined into the same Undo.
- A finger's stroke older than eight seconds ends when the next finger lands, so a hand that never leaves the glass still saves.
- Emulator walks: `jbfinger` and `jbfinger_kids` (`tools/cloud/emulator/jbfinger.py`). The emulator's picture of the buttons can
  stand still while the page goes on (seen 12-22 too, `jbout.py walk_frozen`): trust the checks, not a missing banner.
