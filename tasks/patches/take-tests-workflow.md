# The take tests' workflow: what the rest of the engine adds (a patch, not applied)

The take tests have their own workflow on joy-creator since the first part of the recorder landed (`.github/workflows/take-tests.yml`).
Helpers may not change `.github/workflows`, so what this branch adds to it is a patch for whoever may:

    git apply tasks/patches/take-tests-workflow.patch

What it does:

- the list `two` also runs `OldRecorderTakesTest` (with the old recorder chosen, the camera, the screen and both cameras film with
  the old parts and the film is whole; chosen away again, the next take is ours);
- a new list `ours` runs `OurCameraWorkTest` (our own camera work, which only a test turns on).

Not in it, on purpose: the app killed in the middle of a take (`tools/cloud/emulator/scripts/take_killed.sh`). It is a shell walk,
run with `.\tools\cloud-build.ps1 emulator <ref> take_killed phone`, and it kills the app, which the test runner cannot outlive.
