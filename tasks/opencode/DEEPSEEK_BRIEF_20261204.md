# Brief for OpenCode (DeepSeek): finish the open items on the unbuilt list

You are building Joy Creator, a phone-first Android art and video studio. The owner is a non-technical artist (written as
"JoyRaptor" in files). A Claude session reviews and lands your work, so **you never push to `joy-creator`**.

## Read first
- `tasks/AGENT_START.md` (house rules, no personal identifiers in files)
- `tasks/cloud-jobs/README.md` (how a job is done here)
- `tasks/audits/UNBUILT_ASKS_20261202.md`: the list. Its ranked list sits at the end, and the room tables list every open item.

## The loop, one item at a time
1. `git fetch origin`. Start every item from a fresh `origin/joy-creator`, in its own worktree:
   `git worktree add C:/Temp/ds-<short-name> origin/joy-creator -b deepseek/<short-name>`.
   **Never work in `C:/+Projects/JoyCreator` itself, and never switch its branch.**
2. Pick the highest-ranked open item that:
   - is not already built (grep today's code first; many rows are stale);
   - has no `origin/deepseek/*` or `origin/cloud-job/*` branch naming it;
   - needs no owner decision (skip "owner picks", "owner tries", "owner's verdict" rows and list them at the end);
   - can be proven without a phone. A phone check written up as owed is fine.
3. Build the WHOLE item:
   - Write a test first and run it on today's code to show it fails. Save that output in the result note.
   - Fix at the root, in small modular classes.
   - Use the house look: old black, zinc greys, flat pills, solid cyan for chosen, no emoji.
   - Give every button a hover label. One user action is one undo step.
   - Land features visible, never behind an off switch. Keep the old behaviour selectable where a tool is reworked.
4. Prove it:
   - `./gradlew :app:compileDefaultDebugJavaWithJavac` (and `:joybrush-android:compileDebugKotlin` if you touched JoyBrush);
   - the matching `tools/jvm-harness/run-*.sh` or `build/run-jvm-tests.ps1` tests;
   - the neighbouring suites.
5. Write `tasks/cloud-jobs/results/deepseek-<short-name>.md` in plain English: what was wrong or missing, what changed, the
   failing test then passing, and what still needs the phone. Add one line to the item's row in the audit:
   "built on deepseek/<short-name>, phone check owed".
6. **Commit and PUSH your branch:** `git push origin deepseek/<short-name>`. Check that the push succeeded. Last time the work
   sat unpushed and nobody could build it.
7. Remove the worktree and go to the next item.

## Hard rules (last time's slips)
- **Files are UTF-8, always.** In PowerShell use `-Encoding utf8` on every write, or edit with your file tools. Before
  committing, check that no `.md` file grew by more than a few KB and none has `Ã`-style garbled text. Never rewrite
  `tasks/STATE.md` wholesale: add or edit only your own rows.
- Never commit build output, `.pyc`, APKs, logs, phone serials, real names or emails.
- Never weaken a safety check, such as `UndoLog.Step`'s ownership checks, to make a test pass.
- Don't touch the phones: no adb, and never the Note 20. A Claude session does the phone checks.
- If an item turns out large, build a complete, useful part, describe the rest precisely, push, and move on.

## When you stop
Write `tasks/cloud-jobs/results/deepseek-summary-<date>.md`: every branch pushed (one line each), the items skipped because they
need the owner, and anything you couldn't finish. Push that too, on a branch `deepseek/summary-<date>`.
