# REB-REC: Retire the classic Records list and players (Library + a rebuilt player)

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
The Library already lists every recording, but the old FadCam Records screen and its players (about 15,000 lines)
are still in the app behind "Classic Records", and videos still open in FadCam's player.

## Done when
- [x] A side-by-side parity list: everything the classic Records screen and `VideoPlayerActivity` do, each marked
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

## Parity list (code read 12-09)

Short version: the Library already covers the everyday list work for recordings. The player is the big hole: the
Library hands every video to the classic `VideoPlayerActivity`, so that must be replaced before it can go. Paths are
under `app/src/main/java/com/fadcam/`. C = classic (Records + its adapter + player), L = Library.

| Ability | Classic (C) | Library / new (L) | Mark |
|---|---|---|---|
| List, grouped by date | month headers `ui/RecordsAdapter.java:3567` | bands Today..Earlier `ui/library/LibrarySections.java:16` | HAS |
| Sort: newest / oldest / smallest / largest | `ui/RecordsOptionsBottomSheet.java:35`, `ui/RecordsFragment.java:4834` | newest and name only `LibraryFilter.java:37`, header cycle `LibraryFragment.java:564` | TO BUILD (oldest, size) |
| Filter by kind | chips All / Camera / Screen / Faditor / Stream `RecordsFragment.java:1713`, `:3438-3482` | kind chips `LibraryChipsView.java`, source chips Camera / Screen / Stream / Dual `LibraryCapture.java:43-46` | HAS (front/back and shot sub-filters: TO BUILD, low) |
| Search | declared, never wired (looks dead) | search pill `LibraryDock.java:103` | HAS (better) |
| Thumbnails | `RecordsAdapter.java:1013` | `LibraryThumbs.java` (Glide, video frame) | HAS |
| Duration, watch progress, NEW badge on cards | `RecordsAdapter.java:853` (duration cache) | none in `ui/library/*` (no duration field on `LibraryItem`) | TO BUILD |
| Play | `RecordsFragment.java:2998` | opens the classic player `LibraryOpener.java:172` | TO BUILD (own player) |
| Seek, including fMP4 seek and bar scrub | `VideoPlayerActivity.java:422` via `playback/PlayerHolder.java` (`SeekableFragmentedMp4MediaSourceFactory`, `:49`), duration fallback `:66`, `:1555` | none of its own | TO BUILD (keep PlayerHolder) |
| Speed, hold for 2x, quick-speed picker | `VideoPlayerActivity.java:563`, `:968`, `:2693` | none | TO BUILD |
| Double-tap skip, swipe volume / brightness, pinch zoom | `:460`, `:3226`, `:3265`, `:3592` | none | TO BUILD |
| Resume position | `:88` (saved every 5 s) | none | TO BUILD |
| Background play + sleep timer, mute, keep screen on | `:2842`, `:2753`, `:2793`; notification `services/PlaybackService.java:411` | none | TO BUILD |
| Waveform bar | `:3528` | none | TO BUILD |
| Info while playing | `:1699` | n/a | TO BUILD |
| Info / details (size, date, codec) | `RecordsAdapter.java:2003` | `LibraryActions.java:221`, row `LibraryItemSheet.java:86` | HAS |
| Share | `RecordsMediaActions.java` | `LibraryActions.java:234`, row `LibraryItemSheet.java:102` | HAS |
| Upload to YouTube / Drive | `RecordsAdapter.java:2055`, `:2122` | Share row reaches both apps | CUT (Share covers it) |
| Rename a recording | `RecordsAdapter.java:1603`, `:1693` | not for recordings: `LibraryActions.java:69` (projects, drawings, TextLab looks only) | TO BUILD |
| Delete to Trash (one) | `RecordsFragment.java:4646` | `LibraryActions.java:266`, `:355-362`; Undo `TrashUndo.java:23` | HAS (better) |
| Delete many | `RecordsFragment.java:4565` | `LibraryActions.java:183`, `LibraryBatchBar.java:76` | HAS |
| Delete all | `RecordsFragment.java:4614` | none (needs select all) | TO BUILD |
| Select many; select all | `RecordsFragment.java:3114`, `:4238` | `LibraryFragment.java:300` (Select button); no select all | HAS / TO BUILD (select all) |
| Save to gallery (copy) | `RecordsAdapter.java:1905` | `LibraryActions.java:119`, batch `:133` | HAS |
| Save by moving, or to a picked folder | `RecordsAdapter.java:1415`, `RecordsFragment.java:4335`, `:4494` | none | TO BUILD |
| Batch convert to standard MP4, merge | `RecordsFragment.java:4429` (`BatchMediaActionService`) | none | TO BUILD |
| Fix a broken video | `RecordsAdapter.java:3300` | none found | TO BUILD |
| Open with another player | `RecordsAdapter.java:2220` | only for non-media files `LibraryOpener.java:181`; recordings go to the classic player | TO BUILD |
| Edit in Studio / Faditor, one or many | `RecordsFragment.java:3429` | one or many: `LibraryActions.java:212`, `LibraryBatchBar.java:70` | HAS (several clips at once: check) |
| App lock | per screen | `ui/library/LibraryLock.java` (Tab S8 PASS 12-09) | HAS |
| Grid size / layout | `RecordsFragment.java:2497` | view cycle `LibraryFragment.java:558` | HAS |
| Progress dock for long deletes, hide-thumbnails switch, fast scroller, sidebar | `RecordsFragment.java:949`, `:4736` | none | TO BUILD, low (or CUT; owner call) |
| Export a frame, loop, frame step, picture-in-picture | none in C | none | not in C; new asks only |

### First read's notes (kept; rename for recordings was left out on purpose, see LibraryActions)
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

## Callers that still open VideoPlayerActivity
- `ui/library/LibraryOpener.java:172` (every Library video and the lobby's recent cards)
- `ui/trash/RecentlyDeletedFragment.java:252`
- `ui/TrashFragment.java:756` (classic Trash)
- `ui/RecordsFragment.java:2998` (classic Records)
- `ui/FaditorMiniFragment.java:1230`
- `forensics/ui/ForensicsEventsFragment.java:462`, `:479`
- `forensics/ui/ForensicsEvidenceInfoBottomSheet.java:173`
- `services/PlaybackService.java:411` (background-play notification)
- `AndroidManifest.xml:359` (the activity itself). The watch app has its own player (`ui/WatchVideoPlayerActivity.java`), not in scope.

## Callers that still use RecordsFragment
- Builds it: `MainActivity.java:2249` (tab 1, opened only by the Library's Classic Records row), `ui/ViewPagerAdapter.java:34`.
- Talks to it: `MainActivity.java:1076-1077`, `:2319-2320`; `ui/RecordsAdapter.java:1826-1831`;
  `ui/StorageSettingsFragment.java:278-291`; `ui/TrashFragment.java:1513-1528`;
  `PhotoCaptureActivity.java:154` and `ui/faditor/FaditorEditorActivity.java:2730`, `:12483` (static `requestRefresh()`).
  These refresh calls go in the same pass as the screen.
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

## 12-09 built from the parity list
- Sort: oldest first added to the Library's sort button, after P083's biggest first (cycle newest, name, biggest, oldest); all four labels in 13 languages (P083's biggest-first label was English only); library tests 14/14. Tab S8 check queued (`43-free1ui1-library-sort-selectall`).
- Select all: choose mode's bar has a Select all icon that chooses every card the list shows now (kind chip, search and Shared filter applied); reuses the Trash's translated "Select all".
- Still to build, in order: own player (keeps fMP4 seek), duration / watch progress / NEW on recording cards, open with another player, batch convert and merge, fix a broken video. Rename for recordings stays out on purpose.

## 12-10
- Own player: options page for the owner (`.claude/artifacts/REB-player-options.html`, published 12-10).
- **Owner's picks, 12-10 (exact):** "Player picks: mixed · K2 B3 C2 D1 E2 F1 G1 H1 I1 J2", with a change to G and J
  (his words): "Put all the options that were in the ellipsis up in the corner straight into his chat much the way we
  merged it in joybrush so share is something he would do for you, all the same buttons but the addition of chatting
  with him about the video. Ask questions or tell him to do things with it, tag it, file it etc."
- **Spec (from the picks):**
  - K2 soft shade: a dark fade at top and bottom only, no edge. B3: no top bar; swipe down or Back closes.
  - C2 seek bar is the sound wave (the old player's waveform), in house greys; fMP4 seek kept.
  - D1 one big round play in the middle with skip either side.
  - E2 hold the picture for 2x; the other speeds are buttons in Joybot's chat.
  - F1 every old gesture: double-tap a side to skip, slide the left half for brightness and the right half for volume, pinch to zoom.
  - I1 resume where it was left and show "Start over" for a few seconds.
  - G1 / H1 / J2 changed: **no ⋮ button.** Joybot sits lower left whenever the controls show (paused, or after a tap);
    with no top bar he is the way in. Tapping him opens his chat over the video (`ChatPane`, the same way as JoyBrush's merge).
  - The chat carries every former sheet action as buttons: Share, Edit in Studio, Save a frame, Info, Delete (always
    confirmed), Keep playing with the screen off, Sleep timer, and the speeds.
  - He can be told to act on this video: tag, rename, move to a folder, pin to Story Board, send to a project, and
    answer questions about it. These go through Joybot tools, one undo each. Tools agreed with joybot-build.
  - With no AI connected, the buttons and simple commands still work.
  - Ships beside the old player (the old one stays selectable, house rule) until it is proven.
- Running time on recording and video cards ("4:12 · 2h ago"), `ui/library/VideoLengths.java` + `VideoLengthRule.java`:
  the recordings index's saved FFprobe lengths first (the same ones the classic list reads, so both agree); a video with
  none is measured once by FFprobe in the Library's slow pass after the first paint, saved back, and only the cards
  that learned a length repaint (`LibraryItem.withDuration`). Never MMR (wrong for our fMP4). A file changed in the
  last 30 s (still recording) is not measured. The pass gives way at once to any other Library or lobby read and holds
  the shared reading thread at most 10 s; the rest are measured on a later visit. A file in the Joy Creator folder that
  the recordings index does not list keeps its length for the app's run only (the index has no row to save it to).
  Library tests 15/15 (the copy test sets every field by reflection and fails if `withDuration` misses one: proven by
  dropping a line). Tab S8 check `45-free1ui1-library-recordings-r2` (also re-runs 43's sort / Select all / Open with,
  whose r1 dump came back empty on the All view because sprite cards loop).
- Seen on the Tab S8 12-10 (check 45, shot `01b_recordings.png`): the recording card reads "RECORDING · 0:18 · 24d ago". The script's screen dump failed again, so its sort / Select all half did not run (uiautomator never idles in the Library). That card's thumbnail was black, most likely its own frame: it was recorded at 3:02 a.m. (thumbnails come from the video itself).
- Still to build: watch progress and NEW on cards; batch convert and merge; fix a broken video.
- **New player built, 12-10** (branch `claude/serene-mclaren-9c12d2`, bdac17ac1 + e27323437; cloud build 48512812888 green):
  - `ui/player/`: `PlayerActivity` (screen), `PlayerTouch` (gestures), `PlayerRule` (pure maths: gesture choice, seek, skip,
    volume, brightness, resume, clock, frame name; `tools/player-tests` 37/37, fail-first proven), `PlayerVideo` (actions),
    `PlayerHands` (the open video lent to Joybot, undo list), `PlayerSubject` (the Library card handed over), `PlayerChoice`.
  - Same shared player as the classic one (`PlayerHolder`, fMP4 seek), same saved place and broadcast, so the Library's
    resume marks agree. Down from the top 15% closes; elsewhere up/down is brightness (left) / volume (right).
  - The Library opens videos in it; **Settings > Video player > Classic player** (tick box) brings back the old one.
    Records, Detect and notifications still open the classic player until this one is proven.
  - Joybot: room `PLAYER` (`IdeaEngine`, `joybot/PlayerIdeas`), buttons Share, Edit in Studio, Save this frame, Details,
    Play with screen off, Sleep in 30 min, 0.5/1/1.5/2x, Delete, Undo. Each is one app action (`actions/PlayerActions`:
    `player_now/share/edit_in_studio/save_frame/info/trash/screen_off/sleep_timer/speed/undo`) and runs with no AI
    (`ChatPane` runs a one-step button with no project through `runAppAction`). Delete always asks on the player (the chat
    goes back to it: route `room`); yes moves it to Recently deleted, closes the player, Undo on the banner.
  - **Not built yet** (need things the Library does not have): rename and tag a recording, move to a folder, pin to Story
    Board (not built), send to an existing project. Told joybot-build 12-10.
  - Words in the 12 other languages (not read by a native speaker).
