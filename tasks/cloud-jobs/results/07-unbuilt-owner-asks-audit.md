# Result: job 07, the list of everything asked that isn't built

**What was wrong.** There was no single, code-checked list of what the owner has asked for that is still missing. Old lists
disagreed with each other and with the code.

**What changed.** Added `tasks/audits/UNBUILT_ASKS_20261202.md`: one table per room (Studio, Capture, JoyBrush, SpriteLab,
VisLab, TextLab, Avatar, Library/lobby/settings, Joybot). Each row has what he asked, its state, evidence (file or commit), size and
whether it needs a phone. It ends with the ranked next 15 jobs, led by his 12-02 reports: capture rotation and squash, the consent
prompt every time, export range, bookmarks. No source code was changed.

**Test.** None; this job builds nothing. Rows were checked by searching today's code, not by running it.

**Findings worth knowing.**
- None of the 12-02 reports (jobs 04, 05, 06) has any code yet. The ruler already draws every bookmark flag but only one region band.
- The Library "won't open" cause looks like `LibraryFragment.show` ignoring the tap when a stale fragment is registered. This is a reading of the code, not proven.
- Only sprite sheets animate in the Library; job 14 has not started.
- The pencil-tiles fix (job 01) sits on an unmerged branch, not on this one.
- Old docs that are wrong: STATE still says the Studio effect picture grid is "nothing built", but it is built.

**Needs the real phone (Note 9).** Almost every row marked "yes" in the file; nothing was seen on a device.

**Not done.** Rows marked "card only" or "not re-grepped" are unverified. One first-pass error (TextLab effects) was caught and fixed;
others of that kind may remain. STATE.md, the roadmap and `tasks/lessons.md` were not updated, because no capability changed.
