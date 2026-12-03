# Cloud jobs (Claude Code on GitHub, paid from API credits)

Each file here is one job for `.github/workflows/claude-job.yml`. The result is a branch `cloud-job/<job>-<run>` that a
Claude session reviews and lands later. Nothing lands on `joy-creator` from a cloud job.

**Rules for every job:**
- Read `tasks/AGENT_START.md` for the house rules. The owner is "JoyRaptor" in tracked files: no real names, emails or
  phone serials.
- There's no phone and no emulator in this job. Prove things with host tests:
  - `tools/jvm-harness/run-*.sh` for Studio and Joybot;
  - `./gradlew -p joybrush :core:jvmTest` and `:core:jvmJar` for the JoyBrush core;
  - `./gradlew :app:compileDefaultDebugJavaWithJavac` to prove the app still compiles;
  - `tools/cloud/run-tests.sh <suite>` for the cloud suites.
- **Failing first:** add the test, run it on today's code, and show it fails (keep the output in your result note). Then fix
  at the root and show it passes. Run the neighbouring suites so nothing else breaks.
- Small, modular changes; keep old behaviour selectable where a tool is reworked; one undo step per user action.
- Be lean. This runs on a $100 credit, so don't explore what the brief already tells you, and don't polish.
- **Result note** `tasks/cloud-jobs/results/<job>.md`, plain English, for a non-technical owner and the reviewing session:
  - what was wrong;
  - what changed (files);
  - the test that failed first, then passed;
  - what still needs the real phone (Note 9);
  - anything not done.
