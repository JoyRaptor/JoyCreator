Picked: nothing buildable was left for slot 6 (queue position 16). I checked the candidates and each was already built, taken, or waiting on the owner; I corrected two stale audit rows instead. (Audit tidy-up, all rooms)

# Result: Job 20, no open item found for this slot

## What I checked (each against today's code and the open `cloud-job/20-*` branches)
- Ranked items 1-15: every one has a result note, a landed fix, or an open branch (38 unmerged job-20 branches exist).
- **Tricks tool (Joybot row 7):** already built. `JoybotActions` registers `do_trick`; the chat plays `JoybotDirector.trick`. Audit row corrected.
- **Key-colour picker after a reorder (SpriteLab row 13):** already right. `SpriteGridEditorView.handleTap` maps the tap through `SpritePick.artPoint`, so it reads the pixel you see (`SpritePickTest` exists). Audit row corrected.
- **Retire the avatar eye-colour setting (Joybot row 26):** not dead. The Home preview avatar still reads it and Settings › Appearance still shows the row, so removing it is the owner's call, not a clean-up.
- **Help gaps (row 8):** Capture, Remote, Settings hub, JoyBrush layer ops and Joy packs all have `HelpBook` topics (`capture_modes`, `joybrush_layers`, `settings_find`, `textlab_pack`...). The "pending" marks left in `tasks/STATE.md` come from edits lost in earlier merges; other slot-3 branches are already fixing those.
- Sprite sources rail, Joybot "add the moments" idea, Joy pack opening from Library, and the disk-full check: all present in code.
- Everything else still open is large, needs the phone, or waits on the owner (front door, app ID, intro text, icon picks, sprite sheet).

## What changed
- `tasks/audits/UNBUILT_ASKS_20261202.md`: two rows marked built (checked 12-04).

## Test
No code changed, so no failing-first test. I ran no suites; nothing to prove.

## Needs the Note 9
Tricks by voice or typed ask; sprite key-colour pick after swapping two cells.

## Not done
A real feature. Suggest the next audit refresh re-greps the Joybot, Studio and Library tables, since many "not-built" rows are stale, before more runs are queued on them.
