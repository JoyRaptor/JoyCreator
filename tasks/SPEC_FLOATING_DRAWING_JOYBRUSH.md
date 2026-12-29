# Drawing on the screen with JoyBrush (FLD-f): step 1 landed 12-25, the rest is design

Written 2026-12-24 from the code. The floating recorder is the owner's favourite tool, so this is the order of work and its gates,
not a go-ahead. Every line of [HOVER_WIDGET_CONTRACT.md](HOVER_WIDGET_CONTRACT.md) stays true at each step.

## What it is for

Real JoyBrush brushes (pressure, tilt, pencil, marker, ink) over any app, in the film, and the drawing opens in JoyBrush afterwards
with its layers. The buttons, the Fan, Layers, Pages and the project list stay as they are.

## What the code allows today

| Need | Today | So |
|---|---|---|
| JoyBrush's canvas without its room | `JbCanvasView(context)` takes only a Context; pen, palm and finger rules are inside it | It can probably live in the recorder's window; never tried there |
| See-through to the app below | The paper is always drawn, solid; "transparent" is a grey checkerboard | JoyBrush needs a true see-through background. JoyBrush lane's file, small change, new test |
| Make and save a drawing without the room | `JbArchive.save(file, contents)` writes a `.joybrush` file on its own | Sending a drawing to JoyBrush needs no canvas at all |
| Two canvases at once | Only the brush preview does it, in the same room. Some shared state is set per process | To be tested: JoyBrush open under the floating recorder |
| Arrow, star, rectangle; words edited in place; pull to the middle while moving | JoyBrush lacks arrow and star tools, and guides for moved things | Words and shapes stay ours, on top of the paint |
| Cost while recording | No figure for an empty canvas. A cold first watercolour frame took 1.5 s on the Note 9 | Measured before anything is offered |

## The design

1. **One door between recorder and canvas.** The recorder talks to a small interface: colour, width, pen or eraser, page, layer, undo,
   board, hide, save. Today's canvas is the first thing behind it. Nothing looks or acts differently.
2. **JoyBrush only while the pen is in hand.** Drawing on: the JoyBrush canvas comes up in the drawing window. Drawing off: it leaves a
   plain picture behind and lets go of the graphics memory. Drawings stay on the screen, cost nothing, and survive a graphics failure.
3. **Paint is JoyBrush's, things are ours.** Each layer holds its paint and, above it, its words and shapes as today. The one change a
   person could notice: in a layer, paint can no longer lie over a word. A new layer on top does that.
4. **Falls back by itself.** Too little memory, no graphics, or a slow phone: today's canvas is used, and it says so once.
5. **Old drawings are never rewritten.** `project.fadrec` stays and opens as before. Paint goes in a `.joybrush` file beside it. An old
   drawing's lines stay lines of the old kind, above the new paint; "Open in JoyBrush" makes a copy.
6. **A choice.** Recorder settings: "Draw with: Simple pen / JoyBrush". Simple stays the default until the owner says otherwise.

## Steps, each worth landing alone

| Step | What a person gets | Points | Passes when |
|---|---|---|---|
| 1. Open in JoyBrush (LANDED 12-25, from JoyBrush's own Files menu; the button in the recorder's list is widget code and comes with step 2 or later) | A button in the drawing list: a copy opens in JoyBrush, one layer for each layer, see-through, right names and strengths; each page its own board | 1 | Every page compared picture to picture with the screen; the original's bytes unchanged |
| 2. The door (LANDED 12-25; [results](PLAN_FLDF2_THE_DOOR.md)) | Nothing | 1 | Whole hover contract green, classic and Fan |
| 3. JoyBrush in the window, in a test build (built 12-25, emulator only; Note 9 queued) | Nothing yet | 1 | On the Note 9, silent: the app shows through, the film holds its picture rate within 1 a second of today's, first mark no later than today's, memory back after drawing is switched off, a take of 20 minutes, JoyBrush itself open below |
| 4. The choice in settings ([brush options](FLDF_BRUSH_OPTIONS.html)) | Pencil, ink pen, marker and highlighter with pressure and tilt | 2 | Whole contract on both canvases; killed app loses no more than today; turned phone; old drawings open |

If step 3 fails its measures, steps 1 and 2 stand and the rest stops there.

**Step 3 on the emulator (12-25, software graphics, so only the comparison counts), today's canvas against JoyBrush:** first mark 1570 and
1800 ms, the next 1290 and 754, the third 1452 and 1034; screen refreshes while drawing 5.5 and 7.8 a second, while filming 1.7 and 2.1.
The app shows through, JoyBrush open below is unharmed, and a drawing put away and taken up again is the same to the pixel.
**Found, to solve before step 4:** JoyBrush's Undo list goes when drawing is switched off; today's canvas keeps it.

## For the owner, when awake

- Is step 1 alone already worth having? It touches nothing on the screen.
- Which brushes belong in the Fan? Suggested: pencil, ink pen, marker, highlighter. That gets a picture of options first.

## Who else it touches

The JoyBrush lead owns `JbCanvasView` and the paper: the see-through background is theirs to make or to approve.
