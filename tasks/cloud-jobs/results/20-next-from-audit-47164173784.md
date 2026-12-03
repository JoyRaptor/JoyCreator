Picked: Per-step model routing (cheap for simple steps, seeing for look, strong for plans) (Joybot, BOT-4, table 2 row 15)

# Job 20 result (run 47164173784, queue position 5)

## Why this pick
Ranked items 1-10 already have cloud-job results; 12, 14 and 15 have slices on other branches; 11 is large and likely taken by slot 0.
Row 15 of the Joybot table was phone-free, untaken, and testable on the PC.

## What was wrong
Joybot picked its model inline: the person's model for every step, with one special case (a text-only model borrows the free
router's eyes for a picture). There was no single place for the rule and no way to use a cheaper model for simple steps.

## What changed
- `app/.../ai/joybot/StepRouter.java` (new, pure Java): one table of which model does which step.
  Plan and acting steps use the person's own model. A `look` step uses a model that can see (blind model borrows the free
  router, as before). A wrap-up step (earlier steps all worked, nothing waiting on a card) uses the person's optional cheap pick.
  Never dearer than the person's own pick: a cheap pick must be free, and nothing changes off OpenRouter or when the model is already free.
- `JoybotAgent.java`: the inline eyes rule is replaced by `StepRouter.pick`; same restore-after-step and fall-back behaviour.
- `ModelCatalog.java`: `cheapModel` / `setCheapModel` (saved in the existing `joybot_models` prefs). Default: none, so today's
  behaviour is unchanged until a cheap pick is set.
- `tools/jvm-harness/StepRouterTest.java` + `run-steprouter.sh` (15 checks).
- Audit row and the BOT-4 card marked "built by cloud job 20 (run 47164173784), phone check owed".

## Test: failed first, then passed
Before the class existed: `tasks/cloud-jobs/results/20-steprouter-fail-first.txt` (compile fails, no StepRouter). After: 15 passed, 0 failed.
Neighbours: `run-promptbudget.sh` 50/50, `run-joybot-bench.sh --recipes` 13/13, `:app:compileDefaultDebugJavaWithJavac` OK.
The main Joybot bench shows 0/65 on this Linux runner, but it shows the same 0/65 without my change: its script joins the
classpath with `;` (Windows) so `JoybotBench` is never found. Not caused by this job; needs a PC run.

## Needs the real phone
Nothing has been seen on a device. A wrap-up round may still call tools; with a cheap pick set, the cheap model would then do that
act step. Check with a free cheap pick on a real request.

## Not done
- No screen to choose the cheap model yet (the setting exists in code only), so everyday users see no change today.
- Per-step routing for plans to a "stronger" model than the person's own was not built: it would cost more than their pick, against the never-dearer rule.
- Linux fix for the bench script's classpath separator.
