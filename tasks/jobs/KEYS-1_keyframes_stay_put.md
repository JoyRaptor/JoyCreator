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

## The messy film, transitions and slowed clips (12-24, landed 7ed7f45988)

- **Messy film** (`StudioMessyFilmTest`, motion-emu `messy`): six long random edits, every act undone, redone, saved and reopened. All
  six 0 wrong (run 51669682860); the two exported ones match the paused preview at 16 of 16 moments. It found and fixed: Undo of a removed effect
  layer closed Studio; lanes, lengths, the black tail, groups and riders did not come back exactly; a copy was lost on Redo; a cut could
  land in the wrong clip where clips overlap; what rode a clip deleted in gap mode was left behind.
- **Cut short** (`StudioCutShortTest`, `cutshort`): a call, a turn or leaving halfway through a drag. "Putting a clip elsewhere" was
  proven with the speed work below.
- **Export** (`StudioMessyExportTest`, `messyexport`): a film clip at another speed whose own sound is not used (muted, or filmed
  without any) got silence as long as its source. Slowed, the export never ended (error after 5 minutes); sped up, all later film sound was
  late (2 s after a 4 s clip at 2x). `ExportManager.paceSilence` puts the speed on the silence.
- **Transitions** (`StudioTransitionTapTest`, `transitions`): a tap selects, a double-tap opens its card and the next closes it, an open drawer
  follows, a kind tapped there changes that one, a length reads "0.6 s" (was 00:00). `TransitionTouch` finds it zoomed out and leaves each
  clip two thirds of itself. A hold does nothing: it belongs to its two clips. [Before and after](../screens/transition-tap-20261224/before-after.png).
- **Gap mode** asks about a linked partner as ripple mode does; one Undo brings back both and the link.
- **At rest:** 45 hidden cards of the transitions bar moved all the time, so Studio never counted as idle (a reader test hung on it). They
  drew nothing: 66 ms of processor in 5 s, now 2. No large battery cost was there.
- Studio suite 443/0; `twotaps` 51675762375, `reader` 51677741929. Not run on a phone.

## Speed, and a clip carried elsewhere (12-25, landed 4aff74a48a)

- **Speed** (`run-speedmoments.sh` 106/0; `StudioSpeedTest`, `speed`): titles, sound, layers, effects and keys over a clip stay on the moment of
  footage they were on (`model/SpeedSpan`); what lands on another thing in its lane gets a lane of its own; one Undo for the whole visit to the
  Speed sheet. A layer follows by its start and keeps its own length.
- **Exports of sped and slowed clips** (`speedexport` 25/0, `muxer`): pictures at an even pace, no export that stops for good (a writer change in
  `tools/cloud/media3-fadcam.patch`), and a blend into a short fast clip is the same in preview and film.
- **A clip carried elsewhere** while a call, a turn, leaving or a kill cuts in (`cutshort` 274/0): dropped or put back, never half.
- **Preview**: it no longer plays into a surface that is gone.
- **Messy film** again, all six 0 wrong (runs 51735655497 and 51753707593). A question with Joybot moving on it never lets the screen fall idle, so
  the test waits five seconds at most now.
- Not run on a phone. Joybot stops at 4x where the slider goes to 10x. There is no plain "reverse" for a clip, only the ping-pong loop.
