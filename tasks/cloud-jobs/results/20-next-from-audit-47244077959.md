Picked: Named pins, Neck and Hips (Avatar room, PARITY row 26; audit Avatar table; queue position 42, slot 2). Ranked items 1-15 all already had a result note or branch.

## What was wrong
Pins in the Avatar room's Set up were named for arms and legs (Shoulder, Elbow, Hand, Hip, Knee, Foot, Heel, Toe) but the head, torso and tail pins all said "Turns about", so the Neck and Hips from the pilot never appeared.

## What changed
- `app/.../avatar/file/LimbOps.java`: new `pivotName`: head = Neck, torso = Hips, tail = Tail base, else "Turns about"; `pinName` uses it.
- `app/.../avatar/ui/PinsLayer.java`: a head, torso or tail in hand names its own pin (before, the drawing inside was asked, which has no role).
- `tools/jvm-harness/LimbOpsTest.java`: five new checks on Topps.
- Docs: `tasks/avatar/PARITY.md` row 26 and the audit row marked "built by cloud job 20 run 47244077959, phone check owed".

## Test
Failing first (`results/20-namedpins-fail-first.txt`): `run-avatar-limbs.sh` gave 56 passed, 3 failed (head, torso, tail names). After the fix (`20-namedpins-pass.txt`): 59 passed, 0 failed. `:app:compileDefaultDebugJavaWithJavac` passes.

## Needs the Note 9
Open Avatar room > Set up with the head, body and tail in hand: dots should be labelled Neck, Hips, Tail base. Check the label sits sensibly on the picture.

## Not done
Arms' own turning point still reads "Turns about" (its Shoulder pin is the limb.a dot). The full pilot body-map and angle pads (rows 6, 24) are other items.
