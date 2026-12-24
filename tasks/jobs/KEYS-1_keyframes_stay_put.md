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
