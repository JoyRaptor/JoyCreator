# Job 19: fix what the rotation sweep found (owner, 12-02)

Read `tasks/audits/ROTATION_SWEEP_20261202.md` (job 18; if it has not landed, read it from the newest `origin/cloud-job/18-*`
branch). Start with the Capture room. The owner saw its settings stretch across the full width while cropped with black bars on both
sides after turning sideways, and go very thin after turning back. That is a stale size, padding or mask after a configuration
change. Look at `onConfigurationChanged`, views measured once and cached, and fixed widths set in code.

For each broken screen, worst first:
- Find the root cause, and fix it so the layout re-measures from the new window on every rotation. No per-screen hacks: prefer one
  shared helper if several screens share the fault.
- Add a pure-logic test where a size or inset calculation is involved, failing first.
- Re-run `tools/cloud/emulator/scripts/rotate_sweep.sh` on the emulator (dispatch `emulator.yml` as job 18 did) for the screens you
  fixed, and attach the before and after in the result note.

Follow the panel rules in memory and docs: the picture is never shrunk, and the Studio top bar stays only on an upright phone. Compile
the app and run the suites.
