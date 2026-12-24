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
- [x] JB-2.11b (3, jb-lines, 12-23): hold still for 0.8 s at the end of a stroke and it settles into a line, circle, oval, box, triangle, arc or
      curve; still down, the pen sizes and turns it. The stroke is finished as drawn (one step), taken back beside it (`GlPaintEngine.takeBackNewest`,
      also for wet watercolour), and the shape is drawn with the same brush (second step). `shapeHoldMs` in the mode (300-2000, 0 = off; none in Kids);
      Joybot knows it. Proof: cloud emulator 12-23 (run 51506139111): lines, paint, a mirror and one brush of every kind, wet watercolour and oil too, each two steps, both Undos and both Redos the same picture again; a written o, a slow line, Kids and switched off leave the stroke alone. Note 9 (queue 1456, 12-24): all 15 cases, filmed; a shape in heavy oil is choppy while it is dragged to size (JB-2.11c). Not owner-tried
- [ ] JBF-m4 (3): the settings screen in Joybot's place, after the owner's look at the page. Include a row "Hold to tidy a shape" (`FingerSettings.shapeHoldMs`: 800 as shipped, 300 to 2000, off = 0; not in Kids)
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

## After the restart (jb-paint, 2026-12-24 10:55): L6-c and JB-2.11c
Branch `claude/jb-paint-l6c`, code at `d9559cfff9`. Nothing of either is on joy-creator yet; both rows stay open.
- **Written:** L6-c, `gl/StampWarm.kt`: a stamp brush paints a few dabs on a spare tile when it is picked, so its first stroke does not pay
  for the first use (Note 9 queue 1440, Chalk 120 px: 58 then 81 ms). JB-2.11c, `gl/media/MediaRestore.kt`: a pencil or oil stroke taken
  back reads only the tiles it reached (all, about 40, before; still all with water about). Neither gain is proven on the phone.
- **Green:** cloud `jb-androidkit` 1730 tests, 0 failed (run 51616812499).
- **To read:** cloud `jb-android`, run 51617965362 (its first try stopped on a Gradle set-up error, no test ran).
- **Queued on the Note 9:** `jbpaint-l6c-ab` (first strokes, old and new), `jbpaint-shape-ab` (held shapes: `all` = old, `changed` = new;
  `check` must say 0 differ, `none_check` is its control and must differ), `jbpaint-undo-probe` (undo and redo exact). They hold the
  build of `d692269ac8`: the same paint, plus one timing mark since removed.
- **Next:** read the three results (`fr.py <results folder>` reads the frame lines). Land each fix only if its run is good: rebase, tests,
  push, then POINTS, STATE, ROADMAP and this card. If a held shape is still slow, draw it lighter while the pen drags.
- **Open in L6-c:** every stroke's lift also has one slow frame (Chalk 46 to 68 ms in `commit`). The new marks `commit.tiles`, `commit.line`
  and `commit.install` in `jbpaint-l6c-ab` say which part; not fixed.
- Scripts: `jb-paint-l6c-20261224/` in the shared side-session notes folder.
