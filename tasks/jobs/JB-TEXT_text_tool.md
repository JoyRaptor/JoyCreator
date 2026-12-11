# JB-TEXT: a text tool in JoyBrush (POSTSHIP W1-P037)

**Milestone:** post-ship wave 1  ·  **State:** 🟡 built, not phone-proven  ·  **Owner:** JoyBrush text worker (Claude Sonnet 5.5, side session of the 12-09 orchestrator)  ·  **Checked:** 2026-12-09 against branch `claude/jb-text-tool-20261209`

## Why it matters (for the user)
Words on a drawing, dressed in the same TextLab looks Studio titles wear: type a few words, pick a look by its
picture, and the lettering lands on the layer you are painting on, ready to move and size like any pasted paint.

## Plan (smallest honest slice)
Reuse, do not rebuild:
- **Drawing the words:** TextLab's own engine through `StudioTextLab.renderBlocking` (the exact path Studio titles
  use; `TextLabRenderer` is called, never edited: it is held by the TEXT-1 worker). Output `CLEAR`: see-through
  letters with the look's finish, drawn at the look's settled moment (`LookExport.PICTURE_AT`, light still).
- **Picking a look:** `TextLookShelf` (built-in packs, installed packs, own looks) shown as `LookChipRow` picture
  chips with `TextLabPreviews` sheets, the same row the TextLab room uses.
- **Putting it on the layer:** JoyBrush's G9 paint paste (`JbCanvasView.pastePaint` -> `PaintLift.paste`): written at
  once as ONE undo step, floating in the Select box, so the existing handles move, scale, rotate, flip it.

New, small pieces:
1. `joybrush/core/.../text/TextStamp.kt` (pure, unit tested): picture pixels -> premultiplied tiles + coverage,
   where to put it (centred on the view), what letter size to ask for.
2. `joybrush-android/.../text/JbTextLooks.kt`: the bridge object (JoyBrush cannot reach the app's TextLab), the
   app installs its host at start-up, as `JbPopups` already does.
3. `joybrush-android/.../text/TextToolDialog.kt`: words field + look chips + Place, through the kit pop-up (`JbAsk`).
4. `app/.../textlab/JoyBrushTextLooks.java`: the app side: shelf, chips, drawing.
5. Wiring: a Text button in the tool strip (hover label + spoken name), `SelectController.placePaint`, one line in
   `FadCamApplication`.

## Done when
- [x] A Text button in the JoyBrush strip opens a pop-up: type words, pick a look, Place.
- [x] The words are drawn by TextLab's engine and land on the active layer as ONE undo step, in the Select box.
- [x] Pure logic unit-tested on the JVM (`TextStampTest`).
- [ ] Phone check on the Note 9 (steps below).
- [x] STATE.md row added (proof level: built, cloud-tested, not phone-proven).

## Where it stands
Built on `claude/jb-text-tool-20261209`, code commit `dd5d6a530` (12-09). Cloud results on that commit: jb-core
PASS 3144 tests (incl. `TextStampTest`, run 48443005287), jb-android PASS 757 tests (run 48444253633; the first try
died in Gradle's configuration cache before compiling, a runner fault, rerun clean), debug APK built (run
48443059884). `python -B tools/check_ui_gate.py`: all 7 checks clear. Not installed on any phone; not merged to `joy-creator`.

## What is left
- [ ] Note 9 check: open a drawing, tap Text (the "T" under the bucket), type "Hello", pick two different looks
      in turn, Place: the lettering appears in the middle of the screen in the Select box; drag a corner to scale;
      drag inside to move; tap a brush; Undo removes the move, Undo again removes the text; the layer is exactly as before.
- [ ] Check a locked layer refuses in words, and a fire look (Flame) still reads as a still.
- [ ] Later slices (not this job): editable text that stays text (re-open and retype), own colour/font knobs,
      text along a path, live look preview at the canvas size.

## Files and traps
- `ToolStripView`, `JoyBrushActivity` (strip host only), `SelectController`, `CanvasSelectionHost`: shared JoyBrush
  UI files; the edits are small additions, nothing removed.
- `PaintFloat` refuses more than 128 tiles: the picture is capped at 2048 px a side (about 81 tiles at most).
- TextLab draws on its own GL thread; the first look compiles shaders (a second or two on the Note 9).

## Ink as letters (W1-P037's last 3 points, 12-11, jb-tools)
The owner's idea: hand-drawn ink becomes the "letter" a TextLab look dresses. TextLab already does this in its own
room (TX-k: `TlInk`, `TextLabRenderer.setInk`); JoyBrush only needs a door to it.

Plan:
1. Select some paint, More (⋮) › **Text look…**: the same look chips as the Text tool, then **Dress**.
2. The selected paint, as it stands now (`PaintLift.copy`), goes to TextLab as the drawing. The app draws it in the
   look at the drawing's own size (`StudioTextLab` ink request; the ink's height in the picture = its height on the
   page) and says where the marks sit in the picture, so the dressed picture lands exactly over the old marks.
3. **ONE undo step:** a new `PaintLift.replaceWith(clip)` takes the old paint away and writes the dressed picture in
   one write, then floats it in the Select box (as a paste does). If the drawing changed meanwhile, it is refused in
   words and nothing is written.
4. Tests first: `PaintLift` replace (one step, old paint gone, new paint there, stale refused) in jb-android;
   the placement maths in `TlInkTest` (run-tlink.sh).

- [x] fail-first tests red (jb-android run on f5ab2ff6b: the 3 PaintDressTest checks failed on the stubs; TlInkTest red locally)
- [x] built and landed (3fa922981 + 445bfa2b3): jb-android 834/0, jb-androidkit 1546/0, the debug APK builds, TlInkTest 16/16
- [x] Note 9 (agent, 12-11): queue 108 found a real fault: the dressed picture (Titan's reflection, bubbles, margins) was past the
      128-tile limit of one paint move and was refused in words; fixed by keeping the marks plus a quarter of their height
      round them (`TlInk.keep`, red on a stub first). Queue 109 PASS: the Text tool's placed words, More › Text look… › Dress:
      dressed in Titan over their marks, one Undo brings the placed words back, a second Undo leaves the sketch as before.
- [ ] Owner's try with a real pen scribble (adb cannot draw with the pen; the same paint path as the placed words).
- [x] Help: `joybrush_words` names Text look… and Dress in all 13 languages (12-11, DOC-1n commit a875c8858)
