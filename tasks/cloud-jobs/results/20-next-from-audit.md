Picked: Key-colour picker samples the wrong pixel after a reorder (Sprite editor, audit SpriteLab table row 13, FUTURE A5; queue 45, slot 5)

Slot 5 of the open Joybot items were already built (the audit is stale there): the tricks tool (`do_trick`, 8 harness checks pass), "Show me around" (`LobbyGuide.tour`, `startTour`) and the "What can I do" buttons. I did not rebuild them; the audit rows 4 and 7 of the Joybot table should be marked built. I took a genuinely open, phone-free-testable bug instead.

## What was wrong
In the sprite editor, picking the background colour (the eyedropper) read the pixel straight under your finger on the sheet image. But after you swap cells, or nudge/scale/rotate one, the grid shows each slot's own drawing somewhere else, so the pixel you saw and the pixel read were different. You sampled the neighbour.

## What changed
- `app/.../sprite/SpritePick.java` (new, pure Java): undoes the slot-to-drawing swap and the nudge/scale/rotate to find the art pixel really shown under the tap; returns nothing if a nudge left a gap there.
- `SpriteGridEditorView.handleTap`: the colour-pick branch now uses it (not for image-sequence sheets, which keep the old read).
- `tools/jvm-harness/SpritePickTest.java` + `run-sprite-pick.sh`.
- Audit row 13 marked built; STATE row added.

## Test
Failing first (stub returning the old behaviour): 5 of 6 failed (`20-pick-fail-first.txt`). After the fix all 6 pass (`20-pick-pass.txt`): plain, reordered, nudged, scaled 2x, rotated 90 degrees, gap.

## Needs the real phone (Note 9)
Swap two cells with different background tints, then pick the background colour on each; check it matches what is shown. Try after a nudge too.

## Not done
No Help topic (a fix). The other Joybot audit rows I found already built should be reconciled by whoever owns the audit.

App compile (:app:compileDefaultDebugJavaWithJavac): passed.
