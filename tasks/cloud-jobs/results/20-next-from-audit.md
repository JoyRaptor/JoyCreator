Picked: Per-step model routing (cheap for simple, seeing for look, strong for plans), Joybot table row 15 (Joybot, BOT-4)

# Job 20 result (run 47164196223, queue position 7)

**How I picked.** The top ranked items were already built or taken (cloud jobs 01-14, and earlier job-20 runs took #12, #14, #15 and "Done checked per item"). The audit's "tricks tool" row is stale: `do_trick`, `TrickWords` and STATE already cover it. Per-step model routing was open, phone-free in logic, and named by no branch.

## What was missing
Joybot used one model for every step of a job, except that a picture step borrowed the free router if the model couldn't see. You couldn't say "use a strong model to plan, a cheap one for the follow-up steps".

## What changed
- `ai/joybot/StepRouter.java` (new, pure Java): a step is PLAN (first step), QUICK (later steps) or LOOK (a picture; wins over the others). `pick` returns the model you chose for that kind of step, or your own pick if none. After a fallback to the free router it keeps your own pick, so routing can never move a step to something dearer than you chose.
- `ModelCatalog.java`: remembers your choice per kind of step.
- `JoybotAgent.java`: each step asks `StepRouter` for its model; the model is restored to your own pick afterwards. The existing "borrow eyes" and busy-model fallback still work.
- `StepModelsDialog.java` (new) and a "Models for each step" button in the model picker: three rows (Planning, Quick steps, Looking) with hover labels, each opens the normal picker; "Same as mine" clears a row. Default is no choices, so nothing changes until you pick.
- `tools/jvm-harness/StepRouterTest.java`, `run-steprouter.sh`; STATE row, BOT-4 card tick, audit row marked "built by cloud job 20 run 47164196223, phone check owed".

## Tests
- Failing first: with `StepRouter.java` absent the test does not compile (`20-fail-first.txt`). With it: `run-steprouter.sh` 13 passed, 0 failed.
- Neighbours: `run-promptbudget.sh` 50/0, `run-ideas.sh` 1419/0.
- App compile: see the last line below.

## Needs the Note 9
Open the chat, tap the model name, tap "Models for each step", set a model, run a multi-step job and watch the log line `step N (ROLE) uses ...`; check a picture step uses the Looking model; check a dead routed model still falls back once.

## Not done
No per-step cost shown; no automatic suggestion of which model suits which step; help topic pending; a LOOK model that can't see still borrows the free router (as before).

App compile: `./gradlew :app:compileDefaultDebugJavaWithJavac` BUILD SUCCESSFUL.
