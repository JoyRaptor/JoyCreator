# Take tests: the list `begin` never started (two patches, not applied)

What happened: the Take tests run 52680989796 (push of `9f7397758d`) is red without a failing test. Its lists `long`, `trouble` and
`two` are green; `begin` left no job at all.

Why: `.github/workflows/avatar-emulator.yml` puts the whole list of test names into its `concurrency.group` (line 85). GitHub refuses a group name longer than 400 letters, and a called workflow that is refused leaves no job. The group is 90 letters plus the names (`avatar-emulator-`, a 40-letter commit, fault, device, orientation, gpu, msaa, api). Measured on 29 December:

| run | letters of names | group | |
|---|---|---|---|
| h-c, by hand, 9 names | 306 | 396 | started |
| `begin`, 10 names | 343 | 433 | never started |
| by hand, 10 names (52682081316) | 386 | 476 | refused: "workflow file issue" |
| by hand, 10 names (52682117061) | 406 | 496 | refused |

So the limit lies between 397 and 433, which fits 400; about 300 letters of names is the most a list can hold.

## 1. `take-tests-begin-split.patch` (the mend; applied on joy-creator `96216dd04d`)

    git apply tasks/patches/take-tests-begin-split.patch

`begin` becomes `begin-a` and `begin-b`, five names each: 168 and 174 letters of names, groups of 258 and 264. The other lists are 211, 136 and 160 letters (groups 301, 226, 250). A comment in the file says to keep a list at five names or fewer.

## 2. `avatar-emulator-short-group.patch` (the cure, not applied)

    git apply tasks/patches/avatar-emulator-short-group.patch

Two things, in this order of importance.

**The group's name can no longer grow with the list.** It takes the caller's `part` when there is one; else the request tag that
`tools/cloud-build.ps1` gives every run it starts; else, for a list (anything with a comma), the run's own number; and only one name of tests (`all` on a push, `draw`, one class) goes in as it is. This is what keeps a run from being refused: a group that is too long is refused before any job exists, so nothing inside a job can catch it.

**The job's first step checks the lengths aloud.** It is the second line, for the day somebody puts the list back into a name: it fails with exit 1 and its own words, `the list of tests is N letters, the limit is 300: split it`, or the same for the group's past 380 of GitHub's 400. 300 is what has been seen to start (306 letters did); the step's lines were run here with a list of 343 letters (exit 1, those words), a group of 390 (exit 1) and good lengths (exit 0).

What changes besides, and is meant: runs for the same ref and the same tests no longer share a group when they are started by `tools/cloud-build.ps1` or carry a list. Today the second of two such runs waits for the first; with the patch they go side by side. Runs from a push (`all`) and runs of one named test from the Actions tab are grouped as before.

What it cannot bound: a ref, a part or a tag typed by hand that is itself hundreds of letters long. Nothing in the repository passes one; the step would say so only if the run still got a job.

It applies to joy-creator `5e6c5446b4`, after the heavy-last order and the known-red reader (`git apply --check`); the changed lines are
the same as in the first cut. The patched file loads in a YAML parser (SnakeYAML), and the step's own lines, taken out of the patched
file, were run with short and long names. It has not run on GitHub: a helper's branch cannot run a changed workflow. After applying,
start one run by hand (`.\tools\cloud-build.ps1 avatar-emu <ref> <one class>`) and read the first step's line.
