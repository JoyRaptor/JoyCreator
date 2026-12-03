Picked: Avatar room stage buttons "Hold this pose" and "Onion skin" (Avatar, PARITY rows 28 and 29; queue position 33, slot 3)

Why this one: the ranked list's top items all had result notes or open branches (many duplicates of the same few picks), and
cloud job 11 had explicitly left rows 28 and 29 undone. No open branch names them. Job 11 thought each needed a solver change;
it did not: the solver already draws "onion" ghosts, and Hold only needs a frozen copy of the signals.

## What was wrong
The Avatar room had no way to freeze the living pose to mend a pin while the character is bent, and no way to see the
neighbouring drawing of a set faintly while lining one up.

## What changed
- `app/src/main/java/cc/joycreator/avatar/ui/StageAids.java` (new, no Android): `hold(Signals)` makes a frozen copy;
  `onionSet(root, handId)` says which set to ghost (the set in hand, or the set a drawing in hand belongs to; none for a lone drawing).
- `ui/SolverStage.java`: `setOnion(setId)` feeds the solver's existing onion option (30% strength).
- `AvatarRoomActivity.java`: two round buttons in the stage-tools column. Onion skin (layers icon) in Set up and Arrange;
  Hold this pose (pause icon) in Motion and Perform. Held pose also shows in Set up and Arrange so a pin can be mended while bent.
  A "Held pose ×" chip at the top of the stage lets it go (the button does too). On = solid cyan; hover labels from the spec.
  No off switch for the feature itself; it is always there.
- `res/values/strings_avatar_room.xml`: the hover words, the chip, a "nothing next to this one" toast.
- Tests: `tools/jvm-harness/StageAidsTest.java`, runner `run-avatar-stageaids.sh`.
- Docs: `tasks/avatar/PARITY.md` rows 28/29, `tasks/STATE.md` row `avatar.stage-aids`, audit row marked.

## Failing first, then passing
`tasks/cloud-jobs/results/20-stageaids-fail-first.txt` (class missing, so the test cannot even build), then
`20-stageaids-pass.txt` (9 checks, ALL OK: frozen copy survives later movement, hands/pins/stances/face numbers kept, onion
set chosen for a set, a drawing in a set, none for a lone drawing or nothing in hand).

## Needs the real phone (Note 9)
Look at the two buttons and hover labels; Onion with a set in hand shows faint neighbours; Hold in Motion freezes the pose,
Set up shows it, the chip lets it go. Whether the chip collides with other overlays on a narrow phone.

## Not done / limits
- Held pose is not kept when leaving the room, and does nothing while a scene is open.
- Onion ghosts the other drawings of a set; it does not use the pilot's cyan/magenta tint or "See-through"/"Solid" sliders.
- Not in the landmarks screen (spec lists it there).
- `:app:compileDefaultDebugJavaWithJavac` passes. Neighbour suites `run-avatar-partops.sh` (45) and `run-avatar-solve.sh` (54) pass.
