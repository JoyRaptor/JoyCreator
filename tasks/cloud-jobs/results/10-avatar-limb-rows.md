# Job 10 result: Avatar arms and legs (PARITY rows 7, 8, 10, 11, 12, 26)

**Short version:** the limb card from the web pilot is now on the phone room, built and compiled, and its logic is tested on the
PC. **Nothing was seen on a phone or emulator**, so I marked the rows 🟡 (built, not seen), not ✅.

## What was wrong
Open an arm or leg in the room and all you got was a strip of drawings that you could look at. There was no resting pose, no flip
elbow, no copy or remove, no hose bending, no walking switches, and the pins on the picture had no names.

## What changed
- `app/.../avatar/file/LimbOps.java` (new): every edit the limb card makes, as plain data: resting pose, flip, joint/hose, stretch,
  wobble, thickness, bend to reach, cross-fade, loop, where the hand rests, foot bar, arms can become feet, this leg walks, step
  timing, copy a limb (new ids, next hand key, a quarter-turn on in step timing, slid 30 px), move the whole limb, remove (riders
  go with it; the body's own two arms and legs cannot be removed), add what it holds or wears, "one shoulder for all", pin names.
- `ui/LimbSections.java` (new): the card. **Set up:** numbered drawings, ‹ ›, Resting pose, Flip elbow/knee, This arm/leg (Copy,
  Move the whole arm, Remove), In its hand / On its foot. **Motion:** Showing now strip, Flip, Mend its pins, At the elbow / Like a
  hose, loop frames, Bend to reach, Swap drawings, Cross-fade, Stretch, hose sliders (when close, always arcs, Wobble, Thickness),
  elbow softness, where the hand rests, foot bar, Walking (arms can become feet, this leg walks, Step timing, wrist height or
  lets go when lifted). Every control has a hover label and is one undo step.
- `ui/PinsLayer.java`: pins now show their names (Shoulder, Elbow, Hand / Hip, Knee, Foot, Turns about, Tip), plus the green Heel
  and Toe, the amber "Rests here" pin, a small round flip dot, and one dot for "Move the whole arm". The shoulder moves on every
  drawing together (the pilot's default).
- `ui/PartsView.java`, `ui/MotionSections.java`: hook the card in; drawings are numbered "1. name".
- `AvatarRoomActivity.java`: runs the limb edits as single undo steps, picks a picture for what the limb holds, Mend its pins
  (opens Set up with that drawing), generalised `movePin` to any dotted pin path.
- `strings_avatar_room.xml`: five new step and toast words.
- `tools/jvm-harness/LimbOpsTest.java`, `run-avatar-limbs.sh` (added to `run-studio-all.sh`); PARITY rows, STATE row.

## The tests
The new code has no "before", so the failing-first proof is planted faults on the finished test (54 checks):
- copy that keeps the old ids: 9 checks failed;
- body arms made removable: 4 checks failed;
- both restored: 54 passed, 0 failed.
Also run and passing: avatar-stick 39, walk 2, edit 29, reshape 23, solve 54, stack 13, format 81, english-lint, and
`check_joybrush_docs.py`. `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Still needs the real phone (Note 9)
Everything on screen: the two cards, the pin names, the flip dot, the Move-the-whole dot, the picture picker for "Add a hand",
dragging a copied limb, hose bending as you drag. Hover labels are written but not seen.

## Not done / limits
- No new emulator test and no screenshots (none available in this job); `AvatarCardsTest` does not yet open a limb card.
- **Showing now** shows the drawing on show when the card is built; it does not update live while the character moves.
- The Showing now strip and drawings are text chips ("1. name"), not little pictures like the pilot's thumbs (Set up drawings do have pictures).
- "Add a hand" uses the whole picture as chosen (shrunk to 256 px), no trim to the painted part, no choosing several drawings at once.
- "Guess pins again" for a limb already existed; "One shoulder for all" is always on (no switch).
- Rows 7, 8, 10, 11, 12, 26 are 🟡, not ✅, until seen on a phone. No help topic written (pending).
