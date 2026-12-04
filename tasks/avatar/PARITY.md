> **Handoff 11-28: read `tasks/avatar/HANDOFF_ROOM_20261128.md` first (open rows, audit items, tests, traps).**

# Avatar Studio: pilot v31 vs the phone room (parity list)

Made 11-27 by reading the pilot (`tools/avatarlab/`) against the phone room (`app/src/main/java/cc/joycreator/avatar/`,
`strings_avatar_room.xml`). Each gap was grepped on both sides. Sizes: S a label or one control, M a section, L a whole feature.
Status column is kept current by the room session; âœ… = built (not tried on a phone unless said), â¬œ = open, âž– = decided not to.
Skipped on purpose: Landmarks (replaces "Match two angles"), face-capture internals, downloads, scenes (slice 3), Export (top bar).

| # | Status | Area | Pilot label (file) | Phone | Size |
|---|---|---|---|---|---|
| 1 | ðŸŸ¡ | Set up, eyes | Eyes card: Looking, Blink by itself / About every / Eyes lead the head / Blink now / Hold the blink / Centre the blink (`al-cards.js`) | Looking, Blink by itself / About every / Eyes lead / Blink now built 11-27; Hold the blink built 11-28 (a tick box; Inputs check failed first); Centre the blink built and seen on the emulator 11-29 (AvatarBlinkShotsTest; failed first with no tap) | L |
| 2 | ðŸŸ¡ | Set up, eyelids | Add eyelids, Invisible / Drawn, tilt/cheek reach, Blink by closing the lids, Remove | Eyes card: Add eyelids, Invisible / Drawn, Tilt reach, Cheek reach, Blink by closing the lids, tilt one eye the other way, Remove built 12-03 (cloud job 09; `file/Lids`, LidsTest failed first; not seen on a phone); Show the lids and the Try sliders owed | M |
| 3 | ðŸŸ¡ | Set up, mouth | How it talks: Hinge / Squash / Swap, Open / Shut, Shuts to, Try: talk | hinge/squash/swap only, drawn open or shut, Swing, Shuts to, Try: talk, Same on every angle built and seen on the emulator 11-28; mouth shapes (rows 4) owed | M |
| 4 | âœ… | Set up, mouth shapes | Its shapes, This is the sound, Try a sound, Other mouths | none | M |
| 5 | âœ… | Set up, brows/jaw/nose | Lift, Drops, The face stretches with it, Depth | none | M |
| 6 | â¬œ | Set up, head angles | Its angles pad, Move the dots, Mirror, Copy/Rename/Remove angle, Tip, Size | only Landmarks | L |
| 7 | ðŸŸ¡ | Set up, arms/legs | numbered drawings, arrows, Resting pose, Flip elbow/knee | tile tap looks only; built 12-03 (cloud job 10), host-tested (LimbOpsTest), not seen on a phone | M |
| 8 | ðŸŸ¡ | Set up, limb actions | Copy this arm, Move the whole arm, Remove, In its hand / On its foot | none; built 12-03 (cloud job 10), host-tested (LimbOpsTest); the picture picker for "Add a hand" not tried | M |
| 9 | ðŸŸ¡ | Arrange, part and body | In front / Behind / Half and half, Comes in front from | stack + Very front/back; Changes over in stances only; built 12-03 (cloud job 11, `file/PartOps`, PartOpsTest): a limb drawing In front / Behind / Half and half, Behind is the, Changes over at; The hand comes in front, Comes in front from; not seen on a phone | M |
| 10 | ðŸŸ¡ | Motion, limb bending | At the elbow / Like a hose, Stretch, Wobble, Thickness, Bend to reach, Cross-fade, hand rests | none; built 12-03 (cloud job 10), host-tested; sliders not seen on a phone | L |
| 11 | ðŸŸ¡ | Motion, limb walking | arms can become feet, This leg walks, Step timing | none (Walker supports it); built 12-03 (cloud job 10), host-tested; Walker already read these keys | M |
| 12 | ðŸŸ¡ | Motion, Showing now | Showing now strip, Flip elbow, Mend its pins | none; built 12-03 (cloud job 10); the strip shows the drawing on show when the card is built, it does not live-update | M |
| 13 | âœ… | Motion, ground and walking | Drops to all fours, Jumps, Which limbs walk, Stride, Step height, Rise and fall, Heel to toe, Lean, Arm swing, Falls back, Smaller far away, Turns to face, Ground, Floats (`al-ground.js`) | none | L |
| 14 | ðŸŸ¡ | Set up, colour sets | From a picture, Add by hand, See it, Pick on the picture, Becomes/Reaches/More colour/Lighter, How it arrives (`al-tone.js`) | built 12-03 (cloud job 12): `file/Tone` (LimbOps-style edits, `run-avatar-tone.sh` 29 checks, failed first), `ui/ToneSections` on Set up, Keeps its own colours on each part, the set's button in Perform; host-tested and compiled, NOT seen on a phone. Differences: From a picture pairs the main colours biggest to biggest (the pilot also lays the picture over a rendered rest pose to vote spot by spot: not ported); Pick on the picture takes the main colour of the drawing you tap, not the exact pixel | L |
| 15 | âœ… | Perform, walking | Walking / Floating label and the walk settings | Walk settings chip under the pads (built 11-28); the chip reads Walk settings or Float settings by whether it has legs (11-28) | M |
| 16 | ðŸŸ¡ | Set up, shapes | Add pins around it, How far, Bouncy, Add a shape, Handles in Perform | Reshape with pins only (built 11-27); no named shapes | L |
| 17 | âœ… | Motion, follows | Follows: signal to property, Bouncy, Back and forth, How much | none | L |
| 18 | ðŸŸ¡ | Arrange, masks | Show only inside, Hide where | none; built 12-03 (cloud job 11, PartOpsTest): both, drawn / invisible, Remove; not seen on a phone | M |
| 19 | ðŸŸ¡ | Set up, carried / looks | Carried by, Its looks, Make this its usual look, Change its picture | none; built 12-03 (cloud job 11, PartOpsTest): all four, plus Turns with it, Loose wrist, Always in front; the picture picker not tried | M |
| 20 | ðŸŸ¡ | Motion, loop / stream | Loop speed; Stream (How many, Each lasts, Drifts, Fades out, Sways) | Loop speed built (job 10). Stream built (cloud job 20 run 47243800890): `file/Stream`, `ui/StreamSections` on Motion for any part in hand, all nine pilot sliders plus Each copy plays the loop once, one undo step each; `StreamTest` 30 checks failed first; not seen on a phone | M |
| 21 | ðŸŸ¡ | Set up, round shape | per layer: Turns, Nods, lies flat, stands off, on the back | built (cloud job 20, queue 27): "Round shape" on a body and "On the round shape" on a part inside one (`RoundSections`, `file/RoundShape`); phone check owed | M |
| 22 | ðŸŸ¡ | Set up, what it is | What is this?, Rename, Remove, Pin it again | Rename and Remove (built 11-28); What is this? (a list of parts; the layer gets that part's rig and its pins guessed, one undo step) and Pin it again (tail) built 12-03 (cloud job 20, PartOpsTest; not seen on a phone) | M |
| 23 | ðŸŸ¡ | Arrange, size and turn | Fit it by hand, readout, Size/Turn/Mirror sliders | readout "Moved, turned, size" and Put it back only when moved (built 11-28); Size and Turn sliders built and seen on the emulator 11-29 (AvatarFitMenuTest; failed first with no drag); Mirror built 12-03 (cloud job 11, PartOpsTest; not seen on a phone) | S |
| 24 | â¬œ | Whole stage | labelled body map, path tabs | chips row, one path line (spec A2) | L |
| 25 | ðŸŸ¡ | Arrange, stance row | picture per stance, A new stance sheet | built (cloud job 20, queue 58): every stance button wears a little picture (Standing, Sitting, Crouch, Lying down, All fours, or a plain figure) and "+ New" opens "A new stance" with Sitting, Crouch, Lying down, Blank and All fours; `Stances.addKind/kindOf/uniqueName`, `StanceIcon`, `StanceKindsTest` failed first; the new stance is empty (parts are placed by hand); not seen on a phone | M |
| 26 | ðŸŸ¡ | Set up, pins | named pins (Neck, Shoulder, Elbow, Hand, Hips, ...) | unnamed dots; built 12-03 (cloud job 10): pins carry their names on the picture, plus Heel, Toe, Rests here, a flip dot; head pin says Neck, torso Hips, tail Tail base (cloud job 20 run 47244077959, phone check owed) | M |
| 27 | âœ… | Hint line | per-stage coach lines | one line | M |
| 28 | ðŸŸ¡ | Stage buttons | Hold this pose, Held pose, Back to Set up | built (cloud job 20 run 47175566930): Hold button in Motion/Perform, "Held pose Ã—" chip, held in Set up too; phone check owed | S |
| 29 | ðŸŸ¡ | Stage buttons | Onion skin | built (cloud job 20 run 47175566930): Set up/Arrange button ghosts the other drawings of the set in hand; phone check owed | S |
| 30 | âœ… | Motion, swing | Make it move by itself, Bendy/Stiff, Hangs down, Hangs from | no way to add a swing | M |
| 31 | âœ… | Motion, body | Breathing toggle, How deep, Never quite still | Breaths a minute only | S |
| 32 | âœ… | Set up, facing | Drawn facing Left/Front/Right, See it flipped, Turn around by itself | tick only if not front | S |
| 33 | ðŸŸ¡ | Set up, body angles | Give the body its own angles, Follows the head | built (cloud job 20): Give the body its own angles, Follows the head, Mirror the other side on the torso's Set up card; phone check owed. Adding further angles by picture is not built | M |
| 34 | âœ… | Perform | Voice file | none (spec A7) | S |
| 35 | ðŸŸ¡ | Perform | Let go of everything (built 11-27); Show-off loop; voice meter | Let go only | S each |
| 36 | ðŸŸ¡ | Perform | More to turn pads; Turn right round | built 12-04 (cloud job 20 run 47245440438): Turn right round slider (shown when a round part can spin) and a pad per extra set with a dial; both recorded in takes, Let go of everything resets them; host-tested (InputsTest, SignalMapTest, TurnPadsTest), not seen on a phone | M |
| 35 | ðŸŸ¡ | Perform | Let go of everything (built 11-27); Show-off loop; voice meter | Let go built 11-27. Show-off loop (head looks round, tilts, sways, talks; a held pad wins; Let go switches it off) and the voice meter bar built 12-04 (cloud job 20 run 47246415752, host-tested, phone check owed). Hands waving in the loop not built | S each |
| 36 | â¬œ | Perform | More to turn pads; Turn right round | one head pad | M |
| 37 | âœ… | Perform words | Mood (eyelids and brows); Weather with readout; hover texts | Mood, Breeze, shorter hovers | S |
| 38 | âœ… | Perform take strip | lane bars, writing: head, face; recordingâ€¦ | a bar per lane and "writing: ..." (built 11-28, not seen; lane logic checked in InputsTest) | S |
| 39 | ðŸŸ¡ | Menu | Create new avatar card, open now/unsaved/built in, long-press Rename/Copy/Remove | long-press a card: Rename, Copy, Remove (built 11-28); open now / open, not saved / built in captions built and seen on the emulator 11-29; the Create new avatar card owed | M |
| 40 | ðŸŸ¡ | Menu | Add pictures, What can this do?, door sentences, One long card per part | door sentences, one prefix and What can this do? built 11-27; Add pictures to the open character and One long card toggle owed | M |

## Order of work (value to a user, then size)
Small first (37, 23, 31, 32, 35, 28), then 13 (Ground and walking: the walker is built, its settings are not), 40 + 39 (the menu), 1 to 5 (the
face cards), 14 (colour sets), 24 (body map), the rest. Each lands with its own check and a screenshot from `avatar-emu`.
