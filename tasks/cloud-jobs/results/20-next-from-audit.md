Picked: One persistent live strip for recording / export / AI / transcribe (SHELL-20; ranked list's open Studio-table row; queue position 10) (Studio / every room)

Ranked items 1-15 each already had landed work, a result note or an open branch (several, like the sprite shortcuts and the help topics, many times over), so I took an open row nobody had: the live strip. The "key-colour picker after a reorder" row was already fixed (`SpritePick`); the audit is stale there.

## What was wrong
Recording, export and the rest only reported inside the screen that started them. Start an export in the editor, go back to the lobby or another room, and nothing in the app said it was still running (the lobby has a thin hairline for export only, and only while that screen is open).

## What changed
- `app/.../ui/livestrip/LiveJobs.java` (new, pure Java): the strip's rules. One entry per kind (recording, export, transcribe, AI); the highest priority running job leads; a finished job shows "done" for 6 seconds; a failure stays until tapped.
- `app/.../ui/livestrip/LiveStrip.java` (new): a small pill at the top centre of every room, house look (panel colour, thin accent outline: pink recording, cyan export, green done, red failed). It listens to the export broadcasts and the camera and screen recording broadcasts, shows percent or elapsed time, adds "+N more" when several things run, and has a hover label. A running pill lets touches fall through; only a done or failed pill takes a tap (to hide it).
- `MainActivity.java`: attaches it after `setContentView`, detaches in `onDestroy`.
- `res/values/strings_livestrip.xml`: the words.
- `tools/jvm-harness/LiveJobsTest.java` + `run-livejobs.sh`: 22 checks.
- `tasks/STATE.md` row `shell.live-strip`, audit row marked "built by cloud job 47239981611, phone check owed".

## Test: failed first, then passed
Before the class existed the harness could not even compile it (`results/20-livestrip-fail-first.txt`: file not found). After: `results/20-livestrip-pass.txt`, ALL PASS. `run-sprite-pick.sh` (neighbour) still passes. `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

## Needs the real phone (Note 9)
Everything visual: where the pill sits under the status bar, whether it overlaps the lobby hairline or a room's own top controls, that the recording broadcasts really arrive (camera and screen), an export started in the editor still showing after leaving it, and the pill vanishing after "done". Written blind.

## Not done
- Transcribe and Joybot/AI jobs: the strip supports them (`LiveStrip.JOBS.start(Kind.TRANSCRIBE, ...)`), but nothing calls it yet.
- Tapping a running pill does not jump to the job.
- The pill only exists in `MainActivity` rooms; the Studio editor (separate activity) keeps its own export stripe.
- If the app is reopened mid-recording, the strip learns of it only if the service replies with its state; elapsed time then starts at reopening.
- Help topic for it: pending.
