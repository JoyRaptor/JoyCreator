# STU-8v: the merged Move tab, build spec (owner picks locked 12-18)

Card: [STU-8](../jobs/STU-8_studio_pattern_fixes.md) (STU-8u/8v rows; the owner's words are quoted there).
Options page (the look to match, true size): [UI-Studio-Move-drawer-options.html](UI-Studio-Move-drawer-options.html)
(artifact "Studio Move drawer options"). Picks line: `A3 B2 C5 D2 E4 F1 G3 H1 I2 J1 K5`.

## What it replaces

One `ObjectDrawer.Tab`, titled **Move**, lanes icon (`ic_lanes_24`), replaces BOTH today's **Lanes** tab
(`buildLanesTab` / `refillLaneMoveRow`) and the **Move in time** tab (`moveInTimeTab` / `TimeMovePanel`) in
every object drawer that had either: text/sticker, image overlay, sprite, picture-in-picture (overlay clip),
sound clip, and any other drawer that builds one of those two tabs (check every call site of both).
Where a drawer had only one of the two, it still gets the whole Move tab, with the parts that do not
apply to that object left out (for example a sound clip has no picture lanes if sounds live in their own
band: its lane group then works within the sound band, by the same rules).

The old TimeMovePanel's scrub-to-move is not lost: dragging on the timeline still moves; holding a flag
types a time (as the marker chips do today).

## Layout (A3, I2, B2)

One horizontal strip that scrolls sideways if it does not fit, three groups separated by a thin divider, each
with a small header in tiny caps above it (I2): **LANE**, **TIME**, **LINE UP**. Square icon-only buttons
(B2): the drawer's 40 dp touch size, round-square, `Kit` fill and ring, every button with a hover label
(tooltip + content description). Drawer padding as today's tabs (14 dp sides, 10 dp bottom).

## LANE group (C5, D2, K5)

Four buttons, in this order: **Up, in front** / **New lane above** / **Down, behind** / **New lane below**.

- **Up, in front** (hop): goes to the nearest lane ABOVE that is free over the object's time, hopping over
  any lane whose objects are in the way. If no lane above is free, a new lane is made at the very top and
  it goes there. Down, behind = the mirror. One undo step each (lane creation + move together).
  On the top lane, Up is not offered; on the bottom lane, Down is not offered (as today's edge rule).
  A hop is never refused, so D2's faint state only applies to a button that cannot act at all.
- **New lane above / below** (insert): a new lane is made directly above (below) the object's own lane,
  between it and its neighbour, and the object moves into it; nothing else changes lane. Use the drop-into-gap
  path `stageCreateLayerAndMoveItem(item, fromTrack, insertionIndex)` (visual-band index of its lane for above,
  +1 for below), recorded as ONE undo action, like `moveItemToNewLane` records its staged move.
- Toasts say what happened: "Moved up, in front", "Hopped over the <name> into lane <n>", "No free lane above,
  so a new lane was made on top", "Into a new lane above".
- Icons (K5, two colours): `tasks/design/move-drawer-lane-icons-final.js` holds the four SVGs. The lane bars
  are green, the arrow is the ink colour. On the phone the green and the ink come from colour resources
  (palette / theme), never a hex written in the drawable or the room's code. Icons must not be tinted as one
  colour by the button (that would erase the two colours): set no tint, or tint only the ink layer.

## TIME group (E4, F1)

Three buttons: **Start here** / **Full length** / **End here**. Icons from the options page's E4 set
(arrow over the ribbon toward a playhead line drawn in the playhead's colour; both-way arrows for Full length;
for a clip: the bar shown moved with an outline where it was). The playhead colour is the timeline
playhead's own colour resource.

The rule depends on the object's kind:

- **No fixed length** (text, sticker, image, sprite, visualizer, adjustment layer, solid colour, a still
  picture placed as an overlay clip): Start here moves the object's FRONT edge to the playhead, stretching or
  pulling it in; End here moves its END edge. The other edge stays put. An edge stops at a neighbour on its own
  lane (it grows only as far as the gap). If the playhead is past the other edge (or within the minimum
  length), it is refused with a toast saying why.
- **Video and sound clips** (their length is their footage): Start here SLIDES the whole clip, same length,
  so its start lands on the playhead; End here slides it so its end lands on the playhead. If the slid clip
  would overlap something on its lane, it hops in front to the nearest free lane above, or a new top lane,
  exactly like Up, in front, all in ONE undo step.
- **Full length**: grows both ends until something stops it: a neighbour on its lane, the start or end of the
  film, and for a video or sound clip the end of its footage (it undoes the clip's trims, front and back, as far
  as the neighbours allow). A side with room keeps growing when the other side is blocked. A SECOND tap when it
  already fills its gap (and is not already the whole film / all its footage) moves it into a free lane in front
  (or a new top lane) and makes it run the whole film (for a clip: all its footage), ONE undo step
  (owner did not answer this part; listed for his phone check).
- Hold a time button: type a time (keep today's marker-chip hold behaviour).
- Reuse today's per-family edge functions where they already do the right thing
  (`setOverlayRangeEdgeAtPlayhead`, `setVisualizerRangeEdgeAtPlayhead`, `setAudioRangeEdgeAtPlayhead`, the
  shared trim rule `ItemOps`/`ItemOpsBind`, `MIN_LEN_MS`), and add what is missing (sprite, PiP, adjustment;
  slide for clips; footage-bounded fill). One undo step per tap; keyframes keep their place relative to the
  object (shift them when the object's start moves, as `applyTextOverlayMove` / the visualizer do).

## LINE UP group (G3, H1)

- A target chip: **"To <name> ›"**: the nearest other object in time (by distance between centres), tap to cycle
  to the next nearest. Starts on the nearest each time the tab opens.
- Three buttons: **Start** / **Centre** / **End** (H1 time-edge icons from the options page: a vertical line with
  two bars meeting it at the left, centre, right). Each MOVES the selected object (keeps its length) so its start
  / centre / end lines up with the target's. If that spot is taken on its lane, it hops in front (same rule).
  One undo step.
- **Several objects selected** (owner 12-18): Start / Centre / End line them all up with EACH OTHER: the first
  selected stays put, the others move to match it; no target chip is shown. One undo step for all of them.
  If multi-select does not reach the drawer today, make the rule work where multi-selection lives and note what
  is missing.

## Model (pure Java, tested off the phone)

Put every decision above in a small plain-Java class next to `LaneRules` (for example
`model/MovePlan.java`): hop row (or "make a new top/bottom lane"), the free room around an object on its lane,
stretch-edge, slide-to-playhead, fill (elastic and footage-bounded), align start (target / each other), nearest
order. The activity only gathers numbers and applies the answer. Harness test beside `LaneRulesTest`
(`tools/jvm-harness/MovePlanTest.java` + `run-moveplan.sh`), added to the Studio suite list the cloud runs
(`run-studio-all` or wherever the 53 suites are listed). **Fail first:** write the tests against a stub, see them
fail, then implement; include control checks showing today's behaviour (refused lane step, trim-only flags).

## Files

- Keep `FaditorEditorActivity` changes small: one builder for the tab and the glue that applies `MovePlan`
  answers. The tab's view goes in its own small class under `ui/faditor/tools/` (house rule: modular, small files).
- **Do not touch** (other sessions hold them): the play/pause handler in initToolbar, `updatePlayheadPosition`'s
  loop wrap, `advanceToSegment`, the GL transition's second player and animator, `player/FaditorPlayerManager`,
  `audio/AudioLayerSync`, anything under export or `gltransitions/`.
- New strings in a strings file of their own (English is enough; translations fall back).
- New vector drawables for the 11 icons (4 lane, 3 time stretch + 2 clip slide, 3 align), generated from the SVGs.

## Proof before landing

1. MovePlan harness green after failing first; all Studio suites green on the cloud
   (`tools/cloud-build.ps1 test <branch> studio`), cloud build `defaultDebug` green.
2. Note 9 queue check (`C:\Temp\phone-queue`, arm64 APK): open a project with three objects on lanes, open the
   Move tab of each kind (title, picture, sprite, PiP, sound), press every button, screenshot the drawer and the
   timeline after each, confirm one Undo reverses each press. Restore anything changed.
3. Docs: STATE row, POINTS rows STU-8u/8v (subtract only what is proven), BOARD row, card ticked.
