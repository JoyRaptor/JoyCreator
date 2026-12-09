# REB-REC: Retire the classic Records list and players (Library + a rebuilt player)

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
The Library already lists every recording, but the old FadCam Records screen and its players (about 15,000 lines)
are still in the app behind "Classic Records", and videos still open in FadCam's player.

## Done when
- [ ] A side-by-side parity list: everything the classic Records screen and `VideoPlayerActivity` do, each marked
      "Library does it" (with proof) or "to build".
- [ ] Every "to build" item exists in the Library or a new small player (play, seek, speed, share, rename, delete
      to Recently deleted, info, export frame), phone-proven on the Note 9 and the tablet.
- [ ] The owner answers FR1-h (restyle or retire the classic copies); if retire, the Classic rows and
      `ui/RecordsFragment.java` (6,290 lines) go in one pass.
- [ ] STATE.md Library / player rows updated.

## Where it stands
- FREE-1 verdict "replace with existing Joy Creator code" for Records, "rebuild" for the player
  ([FREE-1](FREE-1_fadcam_inventory.md)). Library v2 is mostly done; every ordinary door already opens the Library
  (classic doors audit 12-08, `run-classictabs.sh` 14/14).
- 12-09: the classic list also recognises readable recording names (FR2-b), so it keeps working until retired.

## What is left
- [ ] Parity list (code read of `ui/RecordsFragment.java`, `ui/VideoPlayerActivity.java`, `ui/WatchVideoPlayerActivity.java`).
- [ ] Build the gaps, one per session.
- [ ] Owner call FR1-h, then remove.

## Specs, handoffs and evidence
- [FREE-1](FREE-1_fadcam_inventory.md) 12-06 / 12-08 sections; POINTS FR1-h.

## Files and traps
- `ui/RecordsFragment.java`, `ui/VideoPlayerActivity.java`, `ui/library/*`, `data/FastFileScanner.java`.
- The player also serves the fMP4 seek path (see memory: upstream FadCam already built the fMP4 seek subsystem):
  keep seeking in fragmented files working.
