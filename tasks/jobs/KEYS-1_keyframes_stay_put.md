# KEYS-1: keyframes stay with what they belong to

**Milestone:** Studio  ·  **State:** ✅  ·  **Owner:** ux-grp-build  ·  **Checked:** 2026-12-24 against `42d09303cb`

## Why it matters (for the user)
Animating is moving things and then changing your mind. Whatever is moved, cut, trimmed or sped up must go on doing what it did.

## The rule
Moving a thing takes all its keys along. Trimming an end moves none (the owner: "Keyframes only move if I'm dragging the object on
the timeline or moving individual keys"). Speed stretches them with the footage. One Undo puts all of it back.

## Fixed
- Moved things left keys behind: look and bend keys, and the effect, mask and blur keys of a picture-in-picture or a film clip,
  also when the film under them changed length, in a copy, and on Undo.
- A film clip's effect, mask and blur keys slid off its footage when a clip before it was cut, trimmed, sped up or dragged.
- A text, picture or sprite cut in two started its move, entrance or bend again on the second piece.
- A sound's volume, pan and card keys did not follow its speed.
- Moving one key of a ready-made move threw the others away; Clear all keyframes left some behind.
- Dragging a diamond on a picture-in-picture, an effect layer or a visualizer had no Undo.
- The exported title froze when only its outline, glow, shadow or size had keys.

## Proof
`run-clipkeys.sh`, `run-layersplit.sh` and `run-keyride.sh` failed on the old code. `KeyframesFilmTest` (motion-emu `keyframes`, run 51555611284)
exports a film and compares it with the paused preview at four moments: top row preview, below it the film, then the same on the old rule
([picture](../screens/keyframes-film-20261224/preview_and_film.png)). Not run on a phone.

## Limits
- An entrance or exit cut in its middle can take at most half of a short piece.
- A timer or count-down starts again on the second piece.
- Keys cannot be copied from one object to another; nothing in Studio does that yet.

## Files and traps
- Two clocks: text, picture and sprite keys count from the thing's own start; effect, mask, blur and picture-in-picture keys are on the
  film's clock. `model/KeyRide` and `model/ClipKeys` know which is which; ask them.
- A move is `setTimeRange` / `moveOverlayTo` / `setStartMs`; a trim is `placeTimeRange` / `trimStartMs`. Never use one for the other.
- `CompositeExportOverlay` redraws a title only when `TextOverlayItem.momentStamp` changes: a new property with keys must be in it.

## After the restart (12-24, 11:50): messy film, then transitions

Branch `claude/messy-lanes`, code at 58082b42d5 (base joy-creator 9f202624e0). **Nothing of this is landed.**

- **Done, on the branch:** `StudioMessyFilmTest` (`messy`: six long random edits, each undone, redone, saved and reopened) and
  `StudioCutShortTest` (`cutshort`: a call, a turn, leaving, during ten drags; 3 of 3 in run 51606808047, but "putting a clip
  elsewhere" only scrolled there, so that one is unproven). Red without the fixes: run 51606706070, 6 of 6 fail.
  Fixes to 83238e75b9: Studio suite 437/0 (51614960764); `messy` still 4 of 6 failing (51614882390).
- **Half done:** 58082b42d5 fixes what that run found: lanes come back with Undo, the black tail is measured last, cut halves
  rejoin their group on Redo, no layer lands on another. Not proven yet.
- **Cloud runs to read:** 51626189298 and 51626190412 (`messy` and the Studio suite on 58082b42d5; the log's name says which);
  51615138400 (`messy` on 12e4541328: older fixes, but the first with the exported film against the paused preview: grep `FILM`).
- **Next:** 1. Owner's answer 12-24, ahead of the hunt: a tap selects a transition, a double-tap opens its card and closes it
  again, by the shared `DoubleTapDrawer` path (agree with studio-bugs, whose timing fix lands first); hold as for other objects if
  it makes sense; easy to hit zoomed out without stealing the clips' taps; reader actions and hover labels match; test first;
  before/after picture in the shared notes. Not started. 2. Read the runs, fix the rest, rebase, `defaultDebug`, land, records.
  3. `StudioReaderTest.trimsTransitionsAndSwitches` hangs on closing in the avatar-emulator workflow (51600749138, reported by the
  ACC-1h session): something may redraw for ever after "Change the kind"; `TransitionPreviewCardView` is the first to look at, not
  yet looked into. ACC-1h renames `TimelineAccess.Stop.key` to `Stop.id`.
- **For the owner, not built:** deleting a clip in gap mode leaves its linked partner, while ripple mode asks about both.
