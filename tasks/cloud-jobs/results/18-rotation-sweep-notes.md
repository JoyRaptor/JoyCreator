# Job 18 result: rotation sweep (partly done: script written, not yet run on the emulator)

## Plain summary
- The sweep script is written: `tools/cloud/emulator/scripts/rotate_sweep.sh`. It turns each screen upright, then sideways,
  then upright again, takes a picture at each step, and puts the phone's rotation setting back at the end.
- **It has not been run yet, so there is no rotation report.** `tasks/audits/ROTATION_SWEEP_20261202.md` is **not** written.
  Nothing here says what breaks on any screen. That needs the emulator run below.
- Why it has not run: the emulator workflow (`emulator.yml`) only builds a branch that is on GitHub. This job was told not to
  push, and the workflow pushes this branch when the job ends. So the run has to be started after that push.

## What was wrong
Nothing was fixed in this job (job 19 does the fixes). The owner's report (12-02) stands as the known case: in the Capture room,
after turning sideways the settings spread across the full width but were cropped on both sides with black bars, and after turning
back to portrait they were very thin. Not yet confirmed on the emulator.

## What changed (files)
- `tools/cloud/emulator/scripts/rotate_sweep.sh` (new). Commits `5aa45ccc6` and `190c7757d` on this branch.
  - Starts the app through the intro, then goes to the lobby and sweeps the lobby itself.
  - Sweeps each room it can reach: Library, Settings (Setup), Capture (CAPTURE), Trash, Studio (a project opened by
    "Start one"/"New"/"demo project"), Joybot, JoyBrush, SpriteLab, VisLab, TextLab, Avatar Studio.
  - In the Studio editor it also sweeps the drawers "Audio", "Effects", "Layers", "Export" when they can be found.
  - File names are `<room>_1_up.png`, `<room>_2_side.png`, `<room>_3_up_again.png`, plus `reached.txt` that says which rooms were
    reached and which were NOT REACHED.
  - Rotation is set with `settings put system user_rotation` (0 upright, 1 sideways) with `accelerometer_rotation` off. The original
    values are read first and restored on exit.
- Checked: `bash -n` passes and `shellcheck -s bash -S warning` is clean.

## The test that failed first, then passed
Not applicable. This job records what the app does; the script has no size or inset logic that a host test could check. The
proof is the emulator run's screenshots. No failing-first test was written for this job.

## Not verified, and what is still needed
- **The emulator run has not happened.** Next step, once this branch is pushed: dispatch `emulator.yml` with
  `ref` = `cloud-job/18-rotation-sweep-notes-47036143221`, `script` = `rotate_sweep`, `profiles` = `both`. Then download the artifact
  and look at each trio of pictures. Budget: at most two runs to get it working.
- **Room labels are guesses for four rooms.** The labels for JoyBrush, SpriteLab, VisLab, TextLab and Avatar Studio are not used by any
  existing script. The script tries several guesses and writes NOT REACHED to `reached.txt` when none match. Check that file first
  after the run, and fix the labels if a room is missed. Studio drawer labels are also unchecked.
- **Studio's "New" and Trash labels** are generic and could tap the wrong control. The script logs each label it taps, so this
  shows in `run.log`.
- **Phone-only checks** still need the Note 9 (the emulator cannot show real window sizes on the owner's phone or a fold, and cannot
  prove the Capture camera preview behaves).
- **Not done:** the audit report `tasks/audits/ROTATION_SWEEP_20261202.md` (needs the run), and the roadmap/job card update for job 18.
