# Job 99: integrate: review finished cloud-job branches and land the good ones

You are the reviewer and integrator. The owner can't review code, and the orchestrator may be out of usage. Be careful: only land
what is proven.

1. `git fetch origin`. List branches `origin/cloud-job/*` not yet merged into `origin/joy-creator` (`git branch -r --no-merged
   origin/joy-creator`). Skip `99-integrate` branches and any whose job has a newer branch.
2. For each, oldest first:
   - Read its `tasks/cloud-jobs/results/<job>.md` and the diff.
   - Check the claims. A test was added and its failing-first output is recorded. The change is scoped to the job. There are no
     real names, emails or phone serials. `UndoLog.Step`'s ownership checks are not weakened. Nothing is hidden behind an off
     switch (owner rule: land features visible).
   - Merge it into your branch (`git merge --no-edit origin/<branch>`). On a conflict, resolve only if it's obvious; otherwise abort
     and skip it, saying why.
   - Run its tests and the neighbouring suites (`./gradlew :app:compileDefaultDebugJavaWithJavac`, the jvm-harness `run-*.sh` it touched,
     `tools/cloud/run-tests.sh studio` or `joybrush` as relevant). If anything fails, `git reset --hard` to before that merge and skip it.
3. When done, everything merged on your branch has passed. The workflow pushes your branch. Then, ONLY if at least one branch merged
   and the final compile plus the touched suites pass, run `git push origin HEAD:joy-creator`. That is the one place a cloud job may
   push joy-creator. If the push is rejected because joy-creator moved, fetch, merge `origin/joy-creator`, re-run the compile, and push again.
4. Result note `tasks/cloud-jobs/results/99-integrate-<date>.md`: landed (branch, one line each), skipped (and why), and the phone
   checks now owed. Then update `tasks/STATE.md` rows for what landed (one line each, "phone check owed"), in plain English for the owner.
