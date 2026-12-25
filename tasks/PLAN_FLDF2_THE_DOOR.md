# FLD-f step 2, the door: plan and results (landed 2026-12-25)

## Results

- **Contract after the change:** 104 of 104 on the cloud phone (HoverMenu 18, HoverDraw 18, HoverPanels 10, HoverBubble 5, FanMenu 25,
  FanDraw 18, FanPanels 10).
- **Before, same code without the door:** 94 of 94 in six classes; the run was cut off at two hours in FanPanels. All seven had passed the
  day before, on two older commits; the pictures compared are from those runs, not from the same code.
- **Pictures:** 129 pairs compared, 47 with some difference. The 24 largest were looked at: the date and weather, file names with the time
  in them, Joybot's pose, the moving visualiser, the test camera, the keyboard's row, and a dark backdrop there in one and not the other
  (23 and 43; taken to be caught as it fades). The 23 smaller ones were judged by size and place only. Nothing seen comes from the
  drawing surface.
- **A broken door is noticed:** with undo, colour and hide broken on purpose, 6 of 18 HoverDraw tests fail.
- **The method bodies** of `AnnotationView` are unchanged: the class line and 33 `@Override` are the only edits.
- **Not done:** check 4 below (step 1's lesson, pixel for pixel, before and after), and the nine lines marked (hand) in the contract
  (S3, R2, R8, R9, D11, W10, W11, W15, V7). They need a real phone and a person, so these pictures cannot show them. Only D11, the S Pen,
  goes through the door.
- **Taking it out:** no longer one plain revert, since step 3's test canvas is built on it; revert step 3's commit first.

The plan as it was written:

Written 2026-12-25 from the code at `3c915d93b3`. Design: [SPEC_FLOATING_DRAWING_JOYBRUSH.md](SPEC_FLOATING_DRAWING_JOYBRUSH.md).
Promise: [HOVER_WIDGET_CONTRACT.md](HOVER_WIDGET_CONTRACT.md) (118 lines).

**What it is.** Today the recorder holds its drawing surface by its exact kind (`AnnotationView`). The door is a list of what any
drawing surface must be able to do; today's surface is the first and only one behind it. Nothing looks or acts differently.

**How.** A new abstract class `ScreenCanvas extends View` with the 33 things the recorder and the Fan already ask for (colour, width, pen,
eraser, undo and its counts, page, layer, board, hide, select, snap, redraw, "something changed"). Because it is still a View, putting it
in the window, turning it on and off, and measuring it stay exactly as they are.

## Which lines change

| File | Lines today | Change |
|---|---|---|
| new `ScreenCanvas.java` | none | The list, about 60 lines, no behaviour |
| `AnnotationView.java` | 1 class line; 33 method heads | "extends View" becomes "extends ScreenCanvas"; `@Override` on each. No method body changes |
| `AnnotationService.java` | 94, 1169 | The kind of the field, and of `canvas()` |
| `AnnotationService.java` | 882 | `new AnnotationView(this)` moves into one small method that chooses the surface (one choice for now) |
| `FanHost.java` 20, `FanCards.java` 163 and 178, `FanPanel.java` 209 | 4, and 3 import lines | The kind only |

So 10 lines of the recorder and the Fan. The other 160 or so places that use the drawing surface are not edited.

## Which of the 118 it touches

- **Go through the door (45):** S6, S8 · D1 to D11 · O1 to O13 · L2 to L9 · P2 to P5 · J1, J4 to J7 · F2, F8.
- **Do not (73):** the tab, the menu, the compact bar, recording, the webcam bubble, the visualiser, the settings, and the rest.
- D11 (a real S Pen) is the only one of the 45 checked by hand.

## Checked before and after

1. **Before:** all seven contract classes on the unchanged code, from the same base: HoverMenu, HoverDraw, HoverPanels, HoverBubble,
   FanMenu, FanDraw, FanPanels. Their pictures are kept.
2. **After:** the same seven, all green, and the pictures laid side by side with the ones from before.
3. **Do the tests notice a broken door?** Three broken builds, each of which must fail: undo that does nothing, a colour that is not passed
   on, "hide drawings" that is not passed on.
4. **Same picture:** step 1's lesson (every kind of line, words, shape, layer and board) drawn before and after, pixel for pixel.
5. **Same methods:** a small check that every method body in `AnnotationView.java` is the same text as before.
6. **S Pen (D11), by hand:** one line with the pen, when somebody is at the phone. Nothing in how touches arrive is edited.

## How it is switched back

- It lands as one commit of its own that nothing else is built on, so taking it out is one revert, with no saved file or setting to undo.
- No switch in the settings yet: with one surface there is nothing to choose. "Simple pen / JoyBrush" comes with step 4, and Simple stays
  the default until the owner says otherwise.
- `project.fadrec` is written by the same code in the same form.

## Found while looking, for step 3 and 4 (not part of this)

The recorder changes the drawing behind the surface's back in 11 places (adding words and shapes, a layer's eye, lock, strength and order)
and then only says "something changed, draw again". That is enough for today's surface, which draws everything again. JoyBrush's
would have to work out what changed. Better solved when step 3 has shown it is worth having.
