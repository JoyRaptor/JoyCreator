Picked: "Edits against a revision", Studio first (Joybot, BOT-3, audit Joybot table row 12 area; queue position 25, slot 5). Ranked items 1-15 and the nearby rows already had a note or open branch; the "Puppet drawer covers the picture on a tablet" row is already answered by the TAB-1 side panel (`DrawerPlace`), so I left it.

# Job 20 result: Joybot stops when you changed the project under him

## What was wrong
Joybot reads the project, thinks, then changes it a few seconds later. If you moved, added, removed or retimed something in Studio in between, he still acted on the times and positions he had read earlier, with no warning.

## What changed
- `app/.../ai/joybot/RevisionGuard.java` (new, pure): a "shape" of the project (ids, times, durations, list positions). It ignores words, colours, volumes and `lastModified`, because the editor re-saves the file by itself while it is open and that must not stop Joybot.
- `JoybotAgent.java`: remembers the shape after every tool; before each changing tool it compares with now. If different, that one step is held with "The project changed while I was working, so I stopped before changing it. Read it again…", counted as a failed step so the reply stays honest, and Joybot must read the project again (a read tool resets the picture) before he can go on. Navigation tools are exempt.
- Bench: three tasks in `joybot-bench/tasks/host.json` and a `resave` event in `src/Run.java`.
- Docs: STATE row, BOT-3 card tick (half), audit row.

## Tests
- Failing first (`results/20-revision-fail-first.txt`): on today's code `host-moved-step-held` FAILED ("changed what should have stayed: ...colorInt"); the other four neighbours passed.
- After (`results/20-revision-pass.txt`): full Joybot bench 68/68 (was 65/65), including `host-user-edit-kept` (retyped note survives), `host-resave-not-a-move` (editor re-save does not stop him), `host-moved-reread-then-change` (held once, reads again, then succeeds).
- Neighbours: `run-joybot-bench.sh --resume` 15/15, `--recipes` 13/13, `run-promptbudget.sh` 50/50, `:app:compileDefaultDebugJavaWithJavac` OK.
- Note for reviewers: `run-joybot-bench.sh` uses Windows `;` classpath separators, so on Linux it reports 0/65 as "crashed". I ran a temporary copy with `:` and `BENCH_SRC=worktree` for the compile step (HEAD-only by default); that copy is not committed. Worth fixing in the script separately.

## Needs the real phone (Note 9)
With a live model: open Studio with the editor on screen, ask Joybot for a multi-step change, retime a note mid-way, and see the held sentence and the re-read. Also watch that the editor's own re-saves never trigger the hold when nobody touched anything (the case the bench can only simulate).

## Not done
- A chat visit with several parked steps still marks only the top step (second half of that audit row).
- VisLab, JoyBrush and TextLab are not guarded (they have no project file); Studio only.
- STATE row says "Help: pending" (no Joybot help topic written).
