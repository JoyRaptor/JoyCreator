Picked: Transition pieces carry no volume curve or fade, STU-E3 (Studio, audit Studio table, medium). Queue position 57, slot 7; the ranked list was almost all built or taken by other runs, so I took the open Studio table row nobody had.

## What was wrong
When a transition (a crossfade or wipe) joins two clips, the export cuts the outgoing clip's last moments into a separate "transition piece". That piece got only the clip's flat volume level. Any volume curve or fade-out drawn on the clip was ignored, so a clip that faded to silence at its end jumped back to full volume for the length of the blend.

## What changed
- `app/.../export/VolumeAudioProcessor.java`: new `forPiece(clip, clipLocalStartMs)`, which builds the volume stage (level plus the curve, read from where the piece starts on the clip's own clock). It returns nothing when the clip is flat at full level.
- `app/.../export/ExportManager.java` (`buildTransitionItem`): uses `forPiece` instead of the flat-level code.
- `tools/jvm-harness/TransitionVolumeTest.java`, `run-transvol.sh` (added to `run-studio-all.sh`): the new test.
- `tasks/audits/UNBUILT_ASKS_20261202.md` row marked built; `tasks/STATE.md` row added.

## Test: failed first, then passed
- Before the fix the test could not even build, because the helper did not exist: the old code was inline in the exporter and could not be called from a test. Output: `results/20-transvol-fail-first.txt`. (So this red is a compile failure, not a wrong-number failure.)
- After: 8 checks pass (fade starts at 10000, half way 5000, ends near silent; flat level kept; the curve scales with the slider). Output: `results/20-transvol-pass.txt`.
- Neighbours still pass: `run-envelope.sh`, `run-stereo.sh`, `run-pipvolume.sh`, `run-xfade.sh`. `:app:compileDefaultDebugJavaWithJavac` compiles clean.

## Still needs the real phone (Note 9)
Export a project where a clip with a fade-out meets a transition; play the file and listen for the sound staying faded through the blend.

## Not done
- The transition piece still skips the voice-effects chain and the sample-rate match that normal clip pieces get. That is a separate gap.
- The preview was not touched; only the export file.
