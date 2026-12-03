# Job 21 result: Joybot flick, shouts, lift, scoot, notes, hops

Branch `cloud-job/21-joybot-flick-drag-notes-47163335547`. Built and tested on the PC only: **nothing here has been seen on a phone.**

## What was wrong or missing
1. A flick flung him with a plain spin and the "wheee!" word rode above his head.
2. Walls only made a squash and sparks, with no words.
3. He could not be picked up; a light edge touch did nothing special.
4. **Notes regression, cause found:** in `ChatAssistantActivity.onTyping` the notepad only started while his mood was exactly IDLE.
   - The chat leaves him in READ, TALK, SHOW, EXCITED or OOPS for a while after a reply, a card or an idea.
   - Some of those moods are never reset, so typing then did nothing.
   - The trigger code itself has not changed since 11-15 (`git log -L`); the surrounding mood changes made it fail.
5. Options arriving never made him react.

## What changed
Pure logic, tested on the PC (new files in `app/src/main/java/com/fadcam/ui/lobby/`):
- `JoybotNotes`: when typing starts and ends the notepad. Any calm mood now starts it. Working, thinking, nervous and voice listening are left alone.
- `JoybotShouts`: which shout (Yeet!, Oof whole; Weeeeee, Aghhhh, Yeeeeeeeeeeeee, Waaaaaa letter by letter), letter drops with gaps growing with speed, fade, wall words (ah, ow, oof, uh, ngk), the wall point of impact and the pop size.
- `JoybotTumble`: spin about three axes (roll plus two flips through scale 0, mirrored when past edge-on), squash and stretch, frame changes among the existing bow, cheer, shake, dizzy and roll moments, and a landing that always finishes the turn and ends upright and unmirrored.
- `JoybotGesture`: tells a tap, lift, walk, glide, flick and poke apart (zones: body, edge, bottom; thresholds in dp).
- `JoybotAway`: walk away from a slow finger, or glide with friction, dust off, rest a random 2.5 to 7 s, then walk or fly home.
- `JoybotLift`: held, then hover (0.7 to 1.9 s), then fall with a bounce or fly down with rings, land, return.
- `JoybotHops`: hops on about 4 in 10 option arrivals, never three in a row, never more than four arrivals without one; one hop, a double hop or (rarely) a flip.

Android side:
- `JoybotShoutLayer` (new) draws the left-behind letters and wall words over the chat.
- `JoybotRoam` (new) moves him for lift and scoot on the frame clock, so it works with phone animations off.
- `JoybotView`: the fling now tumbles and drops the shouts and wall words; rings can be lit.
- `JoybotTouch` uses `JoybotGesture`.
- `JoybotDirector`: the "wheee!" is gone and `optionsArrived` is added.
- `ChatAssistantActivity`: the notes trigger now uses `JoybotNotes`, and options arriving (idea chips, cards with two or more buttons) call the hop.
- Docs and harness: `tools/jvm-harness/JoybotPlayTest.java`, `run-joybot-play.sh`, a `tasks/STATE.md` row.

## Tests
- **Failed first** (`tasks/cloud-jobs/results/21-fail-first.txt`), on today's IDLE-only rule: typing in TALK, SHOW, READ, EXCITED and OOPS did not start notes (5 failures). Commit "Job 21: pure Joybot play logic..." holds that state.
- **Then passed:** `bash tools/jvm-harness/run-joybot-play.sh` gives 53486 checks, 0 failed.
- Neighbours: `run-joybot-flight.sh` (88 flights pass), `run-joybot-body.sh` (all pass), `run-actions.sh` (8 passed).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Phone check owed (Note 9)
- Flick him: does the tumble read as three axes? Does the shout trail look right, short words whole and long ones as dropped letters? Do wall words appear on the wall?
- Drag from his body to lift; let go: hover, then fall or ring-flight down, then return.
- A light touch on his left or right edge, and a slow drag along his bottom: he walks away. A quick nudge: glide, shake off the dust ("phew!"), rest, return.
- Type a chat message right after a reply: he takes his notes.
- Receive options: he sometimes hops.

## Not done or caveats
- The wall hit and trail can't be seen without a device. Letter size and colour (pale pink with a dark edge) and the zone proportions (edge 22 percent, bottom lowest 28 percent of his box) are first guesses.
- Dusting off reuses his existing shake trick, and the tumble frames are existing moments queued one after another; if they look busy, the frame list in `JoybotTumble.FRAMES` is the one place to trim.
- The tumble's own roll is not applied; the existing toss spin supplies the roll, so the "third axis" is that spin.
- A light touch on an edge now scoots him instead of counting as a tap, as asked; the same touch while he sleeps still wakes him.
- A drag that stays on his body but is too short to lift is still a poke. There is no long-press lift.
- `run-joybot-bench.sh` on this Linux runner fails to start (`JoybotBench` class not found: its class path is built for Windows). This is not from this change.
- Help mapping for the new behaviour is pending.
