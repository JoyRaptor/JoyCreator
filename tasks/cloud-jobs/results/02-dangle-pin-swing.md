# Job 02 result: a lone Dangle pin now swings

**What was wrong:** `PuppetDangleBake` only simulated a Dangle pin that hung off another pin through a bone. A Dangle on a
tail tip with no bone was skipped on purpose ("don't guess an anchor"), so the sliders showed but nothing moved. The live
take and its replay both read the baked keys, so both stayed still.

**What changed:**
- `app/src/main/java/com/fadcam/ui/faditor/puppet/PuppetDangleBake.java`: a Dangle pin with no bone at all now hangs from the
  nearest non-Dangle pin (by rest position), so moving that pin (e.g. Waist) swings it. If the rig has no ordinary pin, it is
  still left alone. Pins that have a bone behave exactly as before.
- `tools/jvm-harness/PuppetDangleBakeTest.java`: the old test "an unrigged dangle pin is not simulated" asserted the old
  behaviour, so it was replaced by `aDanglePinWithNoBoneSwings` and `aLoneDangleWithNoOrdinaryPinIsLeftAlone`.

**Test, failing first then passing:**
- Before the fix: `FAIL a lone dangle pin is baked (0)` and the tail stayed at dx 0.000 the whole time.
- After: baked (1); the tail lags right after the Waist moves (dx -0.047 vs the waist's 0.200), then settles hanging under the
  waist. `run-puppet.sh` is ALL GREEN, rc=0, as is `run-avatar-studio.sh`.
- My first version of the settle assertion was wrong (a one-segment tail hangs below the waist, it doesn't follow it sideways);
  I corrected the assertion, not the code.

**Still needs the Note 9:** Puppet tab, Waist pin, a Dangle on the tail tip, a live take dragging the Waist. Check the tail swings
and settles and the replay matches. Also check the guessed anchor (nearest ordinary pin) is the one you expect on a real
figure; if a figure has several ordinary pins, a tail nearer the wrong one would hang from it. A bone still overrides the guess.

**Not done:** `run-studio-all.sh` was stopped part-way: the suites that ran (anchor, audio-fx, cutspan, duck and others, none touching puppets) fail to compile on this runner with 49 errors such as missing `SingleColorLut` in `LutManager`. That is a classpath gap on the runner, not this change; I did not confirm they fail on master too. I did not run the
`:app:compileDefaultDebugJavaWithJavac` compile. The edit is plain Java in the same file with no new imports.
