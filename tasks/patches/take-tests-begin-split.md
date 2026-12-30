# Take tests: the list `begin` never started (two patches, not applied)

What happened: the Take tests run 52680989796 (push of `9f7397758d`) is red without a failing test. Its lists `long`, `trouble` and
`two` are green; `begin` left no job at all.

Why: `.github/workflows/avatar-emulator.yml` puts the whole list of test names into its `concurrency.group` (line 85). GitHub a group name longer than 400 letters, and a called workflow that is refused leaves no job. The group is 90 letters the names (`avatar-emulator-`, a 40-letter commit, fault, device, orientation, gpu, msaa, api). Measured on 29 December:

| run | letters of names | group | |
|---|---|---|---|
| h-c, by hand, 9 names | 306 | 396 | started |
| `begin`, 10 names | 343 | 433 | never started |
| by hand, 10 names (52682081316) | 386 | 476 | refused: "workflow file issue" |
| by hand, 10 names (52682117061) | 406 | 496 | refused |

So the limit lies between 397 and 433, which fits 400; about 300 letters of names is the most a list can hold.

## 1. `take-tests-begin-split.patch` (the mend for tonight)

    git apply tasks/patches/take-tests-begin-split.patch

`begin` becomes `begin-a` and `begin-b`, five names each: 168 and 174 letters of names, groups of 258 and 264. The other lists 211, 136 and 160 letters (groups 301, 226, 250). A comment in the file says to keep a list at five names or fewer.

## 2. `avatar-emulator-short-group.patch` (the cure)

    git apply tasks/patches/avatar-emulator-short-group.patch

The group no longer carries the list. It takes the caller's `part` when there is one, else the request tag that
`tools/cloud-build.ps1` gives every run it starts, else the tests' name as today (`all` on a push, a short name or a list from the tab). With it no list can be refused for its length when it comes from a caller or from cloud-build.ps1.
What changes besides: two runs started by cloud-build.ps1 with the same ref and the same tests are no longer in one group. Today second of them waits for the first; with the patch they run side by side. Runs from a push are as before.
Both apply to joy-creator `4ec608b475` (`git apply --check`, each alone and one after the other). Neither has run: a helper's cannot run a changed workflow.
