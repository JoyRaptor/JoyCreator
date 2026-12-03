# Job 22: Joybot's eight new idle animations: result

## What was missing
When nothing was happening Joybot only did three things: a paintbrush wave one time in three, then reading at 45 s and sleep at
3 min. Nothing made him interesting to watch in between.

## What changed
- `app/.../lobby/JoybotIdles.java` (new, no Android code): the eight idles and the scheduler. Each idle has its cells from an
  existing sheet, how long each is held, body motion on top (hop, drift, squash/scale, sparks, body language), a trigger, a weight
  and a cooldown.
  - Eight: **peek**, **wobble** (balancing on a ring), **nod-off** (yawn, nod, startle), **polish** (face), **over-bow**,
    **dust** (chasing a speck), **music-dance** (music room only), **wave** (at the person).
  - Triggers use idle time, the room, the hour of day (nod-off is 3x likelier 21:00 to 05:00), and what the person last did
    (over-bow after a finished job, wave when they just opened the screen or have been quiet).
  - A try every 14 to 30 s at random; never the same idle twice running; each idle has a 1.5 to 5 minute cooldown; at least 9 s between any two.
- `JoybotActs.idleFilm()`: builds the film for an idle (cells, holds, motion).
- `JoybotDirector`: `idleLife()` plays the pick through the existing flourish path (`playOnce`), only while he rests awake (not
  asleep, not reading, nothing else waiting). New hooks `noteRoom(bot, room)` and `noteUser(bot, what)`; a tap on him is noted now.
  The old paintbrush wave is untouched.
- `tools/jvm-harness/JoybotIdlesTest.java` + `run-joybot-idles.sh`.
- Docs: `tasks/joybot/IDLES_20261203.md` (each idle: frames, timing, trigger, frequency, cooldown) and a new ruling 14 in
  `JOYBOT_ANIMATION_PRINCIPLES.md`.

## Tests
- Failing first: the test was written before the scheduler; on the old code it did not even compile (`JoybotIdles` missing, output in
  `22-fail-first.txt`). Honest note: that is a missing-class failure, not a behavioural one, since there was no idle scheduler to
  assert against. My first run with the class in place also failed on a bug in the test's JSON reading; fixed.
- Now `bash tools/jvm-harness/run-joybot-idles.sh`: all pass. It checks eight unique idles, every cell index exists in its real sheet
  (read from `acts.json`), nothing in the first seconds, dance only in the music room, bow likelier after a job, wave only when
  the person is there, nod-off likelier at night, and a simulated 3 hours (448 plays): never back to back, every cooldown and the
  9 s gap held, all eight got a turn, waits vary.
- Neighbours still pass: `run-joybot-body.sh`, `run-joybot-flight.sh`, `run-actions.sh` (8/8).
- `./gradlew :app:compileDefaultDebugJavaWithJavac`: compiles (warnings only).

## Needs the real phone (Note 9)
Leave the app idle in a few rooms and watch the variety. **I could not see the frames**, so which cells read as which gesture
(for instance that `taking-notes` cells look like polishing, `salute` like a wave, `confused` like chasing a speck) is a best
guess from the sheet names; retune the one-line lists in `JoybotIdles.ALL`. Also check the motion size (hops, drift) is cute, not
busy, and the 14 to 30 s rhythm is not too much or too little.

## Not done
- The room and the "job-done"/"open" signals are **not wired from the screens yet**: only "tap" is. Until the chat calls
  `JoybotDirector.noteUser(bot, "job-done")` / `"open"` and the music room calls `noteRoom(bot, "music")`, the dance never plays and
  over-bow/wave use their quiet-time weights. One-line calls; left because the screens belong to other jobs.
- `tasks/STATE.md` row not added (the integrating job does that); no help link.
