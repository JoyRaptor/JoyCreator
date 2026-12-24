# W1-P115: bring the early Studio menus up to the newer drawers

**Milestone:** wave 1  ·  **State:** ✅  ·  **Owner:** open  ·  **Checked:** 2026-12-23

## Why it matters (for the user)
The bookmarks menu was the first of a kind; other early Studio menus still look and work like it.

## Done when
- [x] Every Studio menu, sheet and drawer listed, pictured where it could be opened, worst first.
- [x] Those that can take newer parts with nothing moved: done and landed one at a time.
- [x] Those needing a new design: one picture of options, then stop for the owner.

## Where it stands: worst first (touches from the editor)
Sound tools and picking/grouping menus are left out (other sessions).

| # | Menu | Touches | What is old about it | Next |
|---|---|---|---|---|
| 1 | Loop drawer | 2 | hard grey boxes, grey text | **done** (drawer chips) |
| 2 | Move drawer | 2 | loose glyphs that don't look like buttons | **done** (tiles under them) |
| 3 | Picture-list dialogs: transition type, direction and effects, sprite sheets, characters, moments | 2-3 | stock Android list | **done**: the glass pop-up has a picture list; the pictures move where the app has a moving one |
| 4 | Transcript version menu (hold a version) | 2 | stock dialog (custom title) | **done** (renaming checked: the keyboard comes up) |
| 5 | Follow the music / Follow pop-ups, sprite track menu | 2-3 | stock Android pop-up menu | **done**: the Studio's own list, the choice in use lit, no second menu behind the first |
| 6 | Add media | 2 | 14+ full-width rows, scrolled | **done**: tiles, all in view, icons kept, full words on hover |
| 7 | Snapping | 2+ | cards with paragraphs, scrolled | **done**: one line each; hold a name for what it does; Joybot answers too |
| 8 | Canvas | 2 | 9 full-width rows | **done**: shape tiles, the current one filled; Custom and True layer order kept |
| 9 | Editor settings | 2 | long cards with paragraphs | **done** (owner's pick A): one line each in three groups, round ends, Joybot in the corner, all 13 changeable in words |
| 10 | Word timing drawer | 2 | close to the newer family | **done**: its glyphs sit on drawer tiles |
| 11 | Caption keyframe drawer, transition bar | 2 | borderless glyphs, faint values | **done**: tiles and pills; the empty caption drawer has a Transcribe button |

Fine as they are: opacity, speed, flip, crop, filters, colour picker, history, jump to time, all tools, transitions
strip, Add image (the kit's sheet or glass parts already), and everything already on ObjectDrawer.

## What is left
- [x] Rows 5 and 9-11 landed 12-23 (ad1621a4c6, 744bde7f43). Emulator upright, suites green. Phone look not done: the Note 9 run (queue 1420) opened the
  TEST project but could not read the screen for 60 s in the editor, so it took no pictures.
  - 12-23: the run on the emulator (`note9_menus_rehearsal`) reads the screen with the app's own debug dump and caught the hold bubble (row stays unticked). The caption keyframes drawer (two taps on the caption) was not caught there. Note 9 runs 1425-1427 took no usable picture: an earlier crash's "Send this crash report?" card stayed over the editor because the tap on "Not now" did not take (`files/crash/pending.txt` still there; the Joybot tap probes 1361/1362 left it too). Phone look still open.
- [x] Rows 6-8 built and landed 12-23 (emulator upright: run 51366074239, walk `studio_three`; suites green; not on a phone, not pictured sideways).
- [x] 12-23, outside Studio: the shared picker sheet, typed-confirm and rename boxes, settings backup and the custom
  notification editor have round-ended rows and fields; the PIN box sits on the studio card (walk `outside_dialogs`).
  The two-camera info is not pictured (the emulator has no two-camera page). The full suite has not run on this:
  GitHub failed to fetch build parts four times; source-reading tests passed on the PC.
- [x] 12-23: the transcript's version chips stay with the words on screen whatever sound is under the playhead
  (sound desk test 7/7). The chip's menu, delete and import act on the same clip.
- [ ] Found on the way: with any sound under the playhead the transcript panel shows **no version chips** for a video clip
      (`versionBarAudioOwner`), so its versions cannot be renamed, copied or deleted. Sound-editing code; reported, not changed.

- [ ] 12-24: the phone look is queued with the other owed looks (Note 9 entry `1495-studiomenus-owedlooks-note9`, build 859523911),
      as three instrumented classes in `app/src/androidTest/java/com/fadcam/looks/`. Rehearsed on the emulator: every menu pictured;
      the caption keyframes drawer is opened by its own method there, not by two taps on the caption.

## Specs, handoffs and evidence
- Walks `studio_menus2` (pop-ups and drawers), `studio_settings` (settings, flight, chat), `outside_menus`.
- The settings walk cannot picture the hold bubble: the emulator draws seconds late.
- Walks `studio_menu_tour` (runs 51323258927, 51327017062) and `studio_drawer_look`.
- Options picture and before/after pictures: the orchestrator has them (not in the repo).

## After the restart (12-24, 10:50; menus / owed-looks lane)
- **Nothing half done in code.** Tests, the Sprite Lab zoom fix and the HYG5-a records are on joy-creator (`ca8832b88f`). Branch `claude/studio-note9-look`.
- **To read:** Note 9 entry `1402-studiomenus-owedlooks-note9` (was 1495, then 1472), still pending; build 859523911, its APKs in `C:\Temp\phone-queue\apk\1402-studiomenus-owedlooks-note9\` (the script points there). Emulator runs are all read (51593389447, and c834c5e14 all pass).
- **Next:** when it has run, open `results\1402-*` pictures, close only rows seen (W1-P115, STU-4b/5a/8w, VOX-3a/3d/3f, PRV-a, W1-P004, CAP-OVL, DR2-e, REC-phone, HYG5-a), one line each on POINTS. VOX estimate-vs-real numbers and pictures go to Studio Voice; ICON-b pictures to rooms-closeout; REC-phone outcome to jb-checks.
- **Watch on the phone:** the sound effect picker shows controls through it (Studio Voice told).
- Queue order: recorder takes 1400 and 1401, then this entry (1402).

**Closed 12-24:** all menus pictured on the cloud emulator at the Note 9's size on today's code (`StudioMenusLooksTest`, pictures looked at). Found on the way and passed to Studio bugs, not part of this card: the "3 marks" pill draws over an open drawer.
