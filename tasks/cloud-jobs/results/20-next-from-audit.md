Picked: Transition pieces carry the outgoing clip's volume curve (STU-E3) (Studio, export)

Queue position 32 (slot 2). The ranked list's open items were already built, covered by a result note, or named by an open
`cloud-job/20-*` branch, and the rest need the owner or the phone, so I took a small, untaken, host-testable Studio row.

## What was wrong
When two clips meet with a transition, the export builds the overlap as its own short piece from the outgoing clip's tail.
That piece applied only the clip's flat volume. A volume curve drawn on the clip (for example a fade-out over its last
second) was ignored there, so the sound jumped back to the full level for the length of the blend, then dropped. Clips
without a transition were fine.

## What changed
- `app/src/main/java/com/fadcam/ui/faditor/export/ClipVolumePlan.java` (new, pure): decides whether a piece needs volume
  work and which curve and start point it reads.
- `app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java` (`buildTransitionItem`): now applies the clip's volume
  curve to the transition piece, read from where the piece starts on the clip's own clock (speed-aware).
  Clips with no curve behave exactly as before.
- `tools/jvm-harness/TransitionVolumeTest.java`, `tools/jvm-harness/run-transition-volume.sh` (new).
- `tasks/audits/UNBUILT_ASKS_20261202.md`: row marked "built by cloud job 47170807217, phone check owed".

## Tests
- Failed first: the test did not compile on today's code because no volume plan existed for a transition piece
  (`20-transition-volume-fail-first.txt`).
- After the fix: 9 checks, all pass (`20-transition-volume-pass.txt`), including "start of the piece is mid-fade (0.6)"
  and "end of the piece reaches silence".
- `:app:compileDefaultDebugJavaWithJavac`: see the line at the bottom.

## Needs the real phone (Note 9)
Make two clips with a transition, draw a volume fade-out on the first clip's last second, export, and listen: the
sound should keep fading through the blend instead of jumping back up. The glue in `ExportManager` is not covered by a host
test (the Media3 pipeline cannot run here); only the decision logic is.

## Not done
- Only the outgoing clip's audio is in the transition piece (as before); the incoming clip's head plays after the blend.
  A true audio crossfade between the two is a separate change.
- I did not run the other suites (Studio and Joybot harnesses); the change touches only the transition audio path.
- `:app:compileDefaultDebugJavaWithJavac` passed (warnings only, exit 0) after the change.
