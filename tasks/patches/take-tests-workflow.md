# The take tests as a workflow of their own (a patch, not applied)

Helpers may not change `.github/workflows`, so this is a patch for whoever may:

    git apply tasks/patches/take-tests-workflow.patch

What it does:

- New `.github/workflows/take-tests.yml`: on every push to `joy-creator` that touches a recorder or the take tests (and when asked
  for from the Actions tab), it runs the take tests on cloud emulators, in five lists side by side (`begin`, `long`, `trouble`,
  `two`, `ours`). It calls `avatar-emulator.yml`, so the emulator job stays in one place.
- Two lines in `.github/workflows/avatar-emulator.yml`: a new input `part`, added to the artifact's name, so that five lists in one
  run do not write over each other's results. Without the input nothing changes for today's callers.

Not proven: the workflow has never run (it cannot from a helper's branch). The five lists are sized by the classes' own length and
may want moving about after the first run: a list must stay inside the emulator job's time.

Not in it, on purpose: the app killed in the middle of a take (`tools/cloud/emulator/scripts/take_killed.sh`). It is a shell walk,
run with `.\tools\cloud-build.ps1 emulator <ref> take_killed.sh phone`, and it kills the app, which the test runner cannot outlive.
