# Job 07: the fine-tooth-comb list of everything the owner asked for that isn't built (owner, 12-02)

**His words:** "We really need to catch up on a lot of the nooks and crannies of UI features that have not been built out yet, and
features that I had talked about that haven't gotten done yet. Really go through with a fine-tooth comb and not be lazy and get it
all done. Only then can we start polishing."

**This job builds nothing.** It makes the list the next jobs work from.

**Read:**
- `tasks/ROADMAP.md`, every card in `tasks/jobs/`, `tasks/STATE.md`, `tasks/BUILD_QUEUE.md` and `tasks/OWNER_DECISIONS_*.md`;
- the design pages in `tasks/design/`;
- the audits in `tasks/audits/` (especially launch triage and the remaining-items lists);
- `tasks/joybrush/ROADMAP.md`, `tasks/VISLAB_ROADMAP.md` and the TextLab roadmap.

**For each owner ask or spec item, check today's code** (grep for the class, string or view) and mark it: built and visible / built but
hidden or unreachable / half-built / not built. Never call something open from an old list without checking the code; cite the
file or commit.

**Write `tasks/audits/UNBUILT_ASKS_20261202.md`:**
- one table per room (Studio, JoyBrush, SpriteLab, VisLab, TextLab, Avatar, Library/lobby/settings, Capture/recorder, Joybot);
- each row: what he asked (his words or a short paraphrase plus the source file), the state, the evidence, the size (small /
  medium / large), and whether it needs a phone check;
- at the end, a ranked list of the next 15 jobs, with UI gaps the owner hits in everyday use first. Include his 12-02 reports:
  capture rotation and squash, the consent prompt every time, export range, bookmarks.

Keep it factual and plain English.
