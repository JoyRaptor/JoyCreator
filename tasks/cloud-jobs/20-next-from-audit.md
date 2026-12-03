# Job 20: build the next unbuilt item from the audit (repeatable)

`tasks/audits/UNBUILT_ASKS_20261202.md` ends with a ranked list of the next jobs, and its tables list everything the owner asked
for that isn't built. This job takes **the highest-ranked item that is not done yet** and builds it completely.

**Pick:**
1. Read the ranked list, then the room tables.
2. An item is done or taken if it is landed on joy-creator (check the code and `tasks/STATE.md`), if a `tasks/cloud-jobs/results/*.md`
   already covers it, or if an open `origin/cloud-job/20-next-from-audit-*` branch's result note names it (`git fetch`, then
   `git branch -r --no-merged origin/joy-creator`).
3. Prefer items marked phone-free or small/medium. Skip anything needing the owner's design pick (record it as "waiting on owner").
4. Name your pick in the first line of your result note: `Picked: <item> (<room>)`.

**Build** to the rules in `README.md`: failing-first tests, root fixes, the house look, hover labels, one undo step, landed visible
with no off switches. Compile the app and run the suites. If the item is too big for one run, finish a complete, useful slice and
describe the rest. In the audit file, mark the item "built by cloud job <run>, phone check owed".
