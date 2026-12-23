# W1-P115: bring the early Studio menus up to the newer drawers

**Milestone:** wave 1  ·  **State:** 🔨  ·  **Owner:** open  ·  **Checked:** 2026-12-23

## Why it matters (for the user)
The bookmarks menu was the first of a kind; other early Studio menus still look and work like it.

## Done when
- [x] Every Studio menu, sheet and drawer listed, pictured where it could be opened, worst first.
- [ ] Those that can take newer parts with nothing moved: done and landed one at a time.
- [x] Those needing a new design: one picture of options, then stop for the owner.

## Where it stands: worst first (touches from the editor)
Sound tools and picking/grouping menus are left out (other sessions).

| # | Menu | Touches | What is old about it | Next |
|---|---|---|---|---|
| 1 | Loop drawer | 2 | hard grey boxes, grey text | **done** (drawer chips) |
| 2 | Move drawer | 2 | loose glyphs that don't look like buttons | **done** (tiles under them) |
| 3 | Picture-list dialogs: transition type, direction and effects, sprite sheets, characters, moments | 2-3 | stock Android list | **done**: the glass pop-up has a picture list; the pictures move where the app has a moving one |
| 4 | Transcript version menu (hold a version) | 2 | stock dialog (custom title) | **done** (renaming checked: the keyboard comes up) |
| 5 | Follow the music / Follow pop-ups, sprite track menu | 2-3 | stock Android pop-up menu | kit list; needs a look first (not pictured) |
| 6 | Add media | 2 (3 for the last rows) | 14+ full-width rows, scrolls | options picture |
| 7 | Snapping | 2+ | cards with paragraphs, scrolls | options picture |
| 8 | Canvas | 2 | 9 full-width rows | options picture |
| 9 | Editor settings | 2 + scroll | long cards with paragraphs | same treatment as Snapping if picked |
| 10 | Word timing drawer | 2 | pictured: compact chips and pills, close to the newer family | leave it |
| 11 | Caption keyframe drawer, transition bar | 2 | judged from the code and one picture: borderless glyphs like Move had | a later pass, with tiles |

Fine as they are: opacity, speed, flip, crop, filters, colour picker, history, jump to time, all tools, transitions
strip, Add image (the kit's sheet or glass parts already), and everything already on ObjectDrawer.

## What is left
- [ ] Row 5 (stock pop-ups: theme them where they are, so nothing moves) and row 11.
- [ ] Rows 6-8: the owner picked all three options 12-23; being built. Row 9 follows Snapping.
- [ ] Found on the way: with any sound under the playhead the transcript panel shows **no version chips** for a video clip
      (`versionBarAudioOwner`), so its versions cannot be renamed, copied or deleted. Sound-editing code; reported, not changed.

## Specs, handoffs and evidence
- Walks `studio_menu_tour` (runs 51323258927, 51327017062) and `studio_drawer_look`.
- Options picture and before/after pictures: the orchestrator has them (not in the repo).
