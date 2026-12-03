# Job 02: a lone Dangle pin doesn't swing (Studio puppets)

**The bug:** in Studio's Puppet tab, a Dangle pin placed on a figure's tail tip, with no bone joining it to another pin, doesn't
swing during a live take or its replay. Its springiness, settle, mass and max-stretch controls appear, but nothing moves.

**Background:** the puppet collapse was fixed 11-28 (28b76ba86, `PuppetTriangulator` + `RingUntangle`). See the ANI-1 card,
`tasks/PUPPET_FINISH_LEDGER.md`, and the "Handoff 11-28" section of `puppet-collapse-findings.md` (`git grep -l "Handoff 11-28"`).

**Do:**
1. Find where dangle pins get their spring motion in the puppet solver or performance code.
2. Find why a dangle with no bone is skipped or given no driving motion.
3. Write a host test (jvm-harness puppet suite, `tools/jvm-harness/run-puppet.sh`): a figure, one pinned body point that moves,
   a lone dangle pin; the dangle must lag and settle (spring) instead of staying fixed. Show it fails first.
4. Fix it. Keep existing dangle behaviour where a bone exists. Run the puppet and Studio suites.

**Phone check owed:** on the Note 9, Puppet tab, Waist pin, a Dangle on the tail tip, a live take dragging the Waist. The tail swings
and settles, and the replay shows the same.
