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

## Parity list (code read 12-09, checked against the code)
- **The Library has no player of its own:** every video it opens goes to the classic `VideoPlayerActivity`
  (`ui/library/LibraryOpener.java:172`), as do Recently deleted, Forensics, Faditor Mini and the background-play
  notification. Retiring Records is easy; retiring the player needs a replacement first, keeping fragmented-MP4
  seeking (`playback/PlayerHolder.java` with `SeekableFragmentedMp4MediaSourceFactory`), the bigger fMP4 buffers and
  the duration fallback. Everything playback does today (seek, speed, hold for 2x, swipe volume/brightness, pinch zoom,
  background play + sleep timer, resume, waveform) must carry over.
- **App lock was missing from the Library** (the classic Records screen asked for it): fixed 12-09 (`ui/library/LibraryLock.java`),
  **PASS on the Tab S8** 12-09: the Library stays hidden behind "Enter your PIN", Cancel closes it, the PIN shows it
  (`screens/free1-20261208/lock_9..11`). Recently deleted still has no lock of its own (POINTS FR1-j). The PIN dialog
  itself still carries FadCam's "FADSEC Lab" logo and red-eyed mascot (POINTS FR1-k).
- **Library gaps, most missed first:** duration / watch progress / NEW badge on recording cards; rename (left out on
  purpose, `LibraryActions:45`); oldest-first and size sorts; select all; save by moving or to a picked folder; batch
  convert to standard MP4 and merge (only Records starts `BatchMediaActionService`); several clips into Studio at once;
  open with another player; front/back camera and photo-kind filters; progress dock for long deletes; delete all;
  hide-thumbnails switch, fast scroller, Faditor Mini, Joybot.
- Classic search looks dead (`searchView` declared, never assigned). Neither side has loop, frame step, PiP or export frame.

## What is left
- [x] Parity list (12-09, above).
- [ ] A new small player replacing `VideoPlayerActivity` for every caller (fMP4 seek kept).
- [ ] Build the gaps, one per session.
- [ ] Owner call FR1-h, then remove.

## Specs, handoffs and evidence
- [FREE-1](FREE-1_fadcam_inventory.md) 12-06 / 12-08 sections; POINTS FR1-h.

## Files and traps
- `ui/RecordsFragment.java`, `ui/VideoPlayerActivity.java`, `ui/library/*`, `data/FastFileScanner.java`.
- The player also serves the fMP4 seek path (see memory: upstream FadCam already built the fMP4 seek subsystem):
  keep seeking in fragmented files working.
