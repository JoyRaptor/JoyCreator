# DOOR-2: The lobby: one clear front door

**Milestone:** M2  ·  **State:** ⛔ waiting on the owner's picks (S18): the mix-and-match page is ready  ·  **Owner:** lead  ·  **Checked:** 2026-10-28

## Why it matters
The owner, 10-27: the lobby is much better than before, but at a glance it may still be unclear whether you
came to draw or to edit video; features can be missed; parts are still structured like FadCam. It has to be
so easy that iPhone fans like it. This is the first thing every user and every demo video shows.

**Owner, 11-14 evening (overrides a full redesign):** the lobby needs little work and no full makeover. It needs
**everything connected**, and it comes after the wings are built and working well. His idea: **room reels**. When
you have no project in a room, that room plays a short motion-graphic loop of what it makes, to get you
interested. It works like an ad for the room, never asking for money. Build on what exists: the moving hero sheets
and drift landed 11-13 (0c5a597dc, c32a62808).

## Done when
- [ ] A first-time user can say within five seconds what they can make here, and start any of them in one tap:
      draw and paint, edit a video, make a music visual, animate a character, record.
- [ ] Every room, chip and floor word goes where its name says (see [DOOR-1](DOOR-1_feature_map_audit.md)). 11-13 (SHELL-01/03): floor words fixed (Detect, Bits -> Settings tools, Packs -> Library supplies, Setup), stat line opens Space, heroes move (owner request); Note 9 shots `tasks/screens/shell-20261113/`. Left for the redesign (S18): the New row (no Drawing or music visual), Character chip.
- [ ] Recent work of every kind (projects, drawings, looks, sheets, recordings) shows and opens in the right place.
- [ ] Joybot greets with something true and useful, and can take you anywhere.
- [ ] The owner picked the direction on a mix-and-match design page, and approved it on the phone.
- [ ] STATE §7.5 updated.

## Where it stands
- **10-28: the picks page is ready:** [`UI-Front-door-picks_20261028.html`](../design/UI-Front-door-picks_20261028.html): today's lobby, three directions (1 Marquee made clear, 2 What are you making?, 3 Five doors) at true size, swap parts (New row shape and makes, room names, floor words, recents, Joybot's line, Import), a "Your mix" phone and a copy line. Found while making it: Recent work shows no sheets, characters or looks (`LobbyFragment.java:1628-1638`); Joybot says nothing to a brand-new user (`:2032-2067`); Viz Lab's New goes to the project list though VisLab needs no project (`:1206-1210`); the Character chip wears Avatar's purple but opens Sprite Lab (`:1772`).
- Already fixed 10-28 (lead, `lead/door-fixes-20261028`): Import opens the phone's picker and files the picks; every trash route opens Recently deleted.
- The lobby works and is restyled (`ui/lobby/LobbyFragment`, about 2,600 lines; last design change 10-20).
- Design records (now in git): `tasks/design/UI-The-Marquee_lobby_and-first-run-intro.html` (the current lobby and
  first run), **`UI-Five-front-doors-options.html`** (front-door options from 10-19: read it first, it may already
  hold the answer), `UI-JoyCreator-grand-design.html`.
- Known problems: see DOOR-1 (the New row has no Drawing or music visual; floor words mislead; Sprite Lab needs a project).
- Owner decisions from 10-17: the New pill is Studio green; "New" opens the Library on Projects with the new-project sheet.

## What is left
- [x] 11-04 (built, NOT compiled, not tried on a phone): Recent work now also lists sprite sheets, characters and
      VisLab looks (`.vis.json`), taken from the Library's own read (`LibraryGlance.recentParts`, no second scan).
      Cards tap through `LibraryOpener` (Sprite Lab on that sheet, Avatar Studio, VisLab on that look). Other loose
      looks (`.grade`/`.caption`) are left out, as the Library does not open them in VisLab either. Recordings,
      drawings and projects unchanged. Still to do: compile, phone check, STATE §7.5.
- [ ] Wait for DOOR-1's map.
- [ ] Design: a mix-and-match page (true size, a few whole directions, then per-part swaps, and a line he can copy
      back with his picks), built from the existing records, not from scratch. He picks; lock the picks as the spec's §K.
- [ ] Build after the wings in M1 are settled (the owner's order), then phone-verify, then the owner tries it.

## Files and traps
- `ui/lobby/**`, `MainActivity` routing. The lobby is a router: keep every existing destination reachable while it changes.
- Design rules in [AGENT_START.md](../AGENT_START.md); before and after shots in `tasks/screens/`.

## 2026-11-04: lobby recents with sheets, characters and looks, agent check (Note 9)

Build with `1517f6189` compiles (Gradle) and installs in place; the lobby loads, the Library count and recents row are intact, and the hero now shows the newest project's picture. The new SHEET, CHARACTER and LOOK cards were NOT seen: the row shows the 10 newest items of all kinds and every sheet and character on the Note 9 is older than the newest 10 recordings, exports and projects. So the feature is built and does not regress the lobby, but it is not yet proven. To prove it: open a sprite sheet (making it recent), return to the lobby, and look for a SPRITE SHEET card and tap it. **11-10 PASS on the Note 9:** opened the sheet "Sprite pang" from the Library and returned to the lobby: Recent work now shows a PROJECT, a CHARACTER card (Avatar) and SPRITE SHEET cards (Sprite pang, Starguy), all "just now"; tapping the Sprite pang card opened Sprite Lab. Not seen: a VisLab LOOK card. Owner question for later: should the row cap at 10 mixed items, or reserve a slot per kind?

## The lobby in landscape on a big screen (first look, 11-13; list only, the redesign waits on S18)

Seen on the test tablet (Tab S8 Ultra, 2960x1848 landscape, Android 15), app-shell lane, on a fresh install with
nothing made yet (so the empty states). Shots: `tasks/screens/shell-20261113/tablet_landscape_lobby_empty.png`,
`tablet_landscape_settings.png`, `tablet_landscape_library.png`. Not yet seen with real work in it.

What breaks or reads wrong:
1. **The room strip repeats itself.** The wrap-around marquee fits more than one lap on a wide screen, so it reads
   STUDIO CAPTURE SPRITE LAB AVATAR VIZ LAB TEXTLAB JOY BRUSH STUDIO CAPTURE SPRITE LAB... across the top.
2. **The hero is a wide, short letterbox** (about a third of the height across the full 2960 px). A 16:9 picture
   would be cropped hard top and bottom; the empty-state line floats alone in a big green band.
3. **A large dead band** between the New row and the floor words (about a fifth of the screen), and the floor words
   are spread thin across the full width, far from each other and from the thumb.
4. **The New row chips stretch** to about 290 dp each: four giant slanted pills, out of scale with everything else.
5. **"New" / "Start one" sit alone at the right edge** with nothing on the left in the empty state; the hero's name
   line is missing, so the buttons look orphaned.
6. **The header is phone-sized** (banner at the left, stat and Joybot at the far right) with empty space between.
7. **The FadRec annotation pencil** floats over the bottom-left corner of every screen (an overlay service, not the
   lobby's own), and covers the left end of the New row's level.
8. Found on the way (first run, UI leftovers lane): after the intro the app went straight to the lobby with **no
   Joy Creator folder step**; Settings says "Not chosen yet". The permissions page's "Allow what's missing" showed
   no system prompt (granted from adb to get through).

Settings and the Library hold up in landscape: rows and chips stretch to the width but nothing overlaps or is cut.

## 2026-12-09: DR2-c and DR2-d built (branch `claude/door2-lobby-20261209`; emulator-checked, NOT on a phone)

Baseline first (cloud emulator run 48378091870, today's main + the new `lobby_wide` script): TAB-1 (11-15) had
already fixed faults 1 (one lap of the strip), 4 (chips at phone size in the left column) and 5 ("Or try the demo
project" sits left of New / Start one). Still wrong: the hero on a tablet held upright was nearly square (the
phone's 30%-of-height floor overrode LobbyWide's 16:9), a dead band between the New row and the floor words, and
the New row had no Drawing or music visual.

Built:
- **New row** (DR2-c 1): `Drawing` (Joy Brush, a fresh drawing: `openDrawing(null)`, the room's own New) and
  `Music viz` (Viz Lab on a new empty look, `EXTRA_NEW_LOOK`, no project: the room's own New), each in its room's
  gradient with a hover label and spoken line. LaunchGate keys `new_drawing`, `new_visual`.
- **Recent work** (DR2-c 2): `RecentSlots` (plain Java) gives the newest of each kind a card inside the cap of 10
  (projects, drawings, sheets, characters, VisLab looks, TextLab looks, and recordings/exports/pictures as one
  kind), the rest newest of anything, newest first. Setting: Settings, Appearance, **Lobby recent work**:
  "One of each kind" (default) or "Newest ten" (the old row, unchanged). `LibraryGlance.recentParts` now also
  carries the newest of each part kind, so ten new sheets cannot hide the one look before the lobby sees it.
  Host test `tools/jvm-harness/run-recentslots.sh`: failed 2 of 9 with PER_KIND broken to NEWEST, then 9/9.
- **VisLab LOOK card** (DR2-c 3), by reading the code only: a `.vis.json` in the Joy Creator folder is read by
  FolderReader as SUPPLIES with `folderPath` = its folder path, `LibraryGlance.isVisLabLook` keeps it,
  `PartCard` makes it a LOOK card, the tap goes `LibraryOpener` -> `VisLabActivity.EXTRA_LOOK_FILE`, which
  `wantedLook` matches against `VisLabSession.lookFile` (the same folder-relative path, case-insensitive) and
  re-picks once the looks are read. No break found. Found: a VisLab look has no picture of its own in the folder
  (only TextLab looks get a sheet beside them), so its card was an empty grey box; a card with no picture now
  shows the room's designed stand-in (`LobbyHeroPlaceholder`). Not proven on a device: the emulator has no Joy
  Creator folder, so no look ever reaches the Library there.
- **Wide window** (DR2-d): hero keeps 16:9 of its column (only the 35% ceiling applies, so a phone on its side still
  fits); floor words sit just under the New row (the slack goes below them); the left column is never narrower
  than six chips need (560dp, leaving the right column at least 300dp; 520 clipped "Recording" into the slant on
  a tablet held upright). New chips are capped at 128dp at any
  width (a phone's are about 82dp, so the Note 9 is unaffected). Header (fault 6) left as is: logo left, stat and
  Joybot right reads as a normal wide header now the columns fill the screen.
- **Coordinator's extras**: on a narrow screen (Fold cover, ~411dp) the header's stat line drew over the word
  CREATOR; the transparent wordmark now reserves the drawn lettering's width (57% of the art), so the stat
  shortens instead. A picture-only project whose still has no picture ending (a content link, .heic) got no frame
  from the video reader; it is now read as a picture. The "plain grey box" on the Fold was NOT reproduced, so this
  is the likely cause, not a proven one.

**12-11 (front door + files, emulator `dr2d_cover_width`):** the wordmark reserve above never took effect. `fitBanner` runs from the banner's layout listener mid-pass; the chrome row is laid out right after the banner and clears the wordmark's layout request, so `setMinWidth` was dropped (on a 904x2316/352 emulator the stat box began at x=246, inside CREATOR, which ends at x=492). Now posted one frame later: stat box at x=492, a long stat ("~9m of vid…") ellipsizes right of the lettering. Fail-first on `claude/happy-pike-dr2d-fault` (no reserve): 4 FAIL. The same run seeds a picture-only project: its hero is the picture (colour spread 76), not a flat box. Left: the hero seen on the Fold itself.

**12-11 (front door + files, emulator `dr2c_vislab_look_card`):** with a real Joy Creator folder (choose_folder) a look file in `Supplies/Looks/` shows in the lobby as a VISLAB LOOK card with a picture (colour spread 68). The tap opened VisLab on Sound City: on a fresh folder VisLab first copies about 40 built-in looks out, then reads the person's looks, and only then picks the tapped one (2 min 21 s on the emulator). `VisLabSession.readAheadFile` now reads that one file on its own thread and shows it at once; the full read later keeps it (nothing is written before the full read). 6/0; the old build shows Sound City 20 s after the tap. The debug probe `find` (from the VisLab lane, eedef9c6e) lands with it for the phone proof.

Phone upright: the only visible change is six chips instead of four in the New row (and the recents choice). The
hero rule, the floor and every other phone path are untouched (all wide changes go through `wideLobby` /
`LobbyWide`, and the chip cap and wordmark reserve do not bite at 548dp).

**Later on 12-09 (picture-only project, cause found):** the emulator's seeded project (a blank audio project with one
picture laid on it) showed a pure black hero and a black Recent card on phone and tablet (run 48416452869). Its
saved file (dumped by `lobby_wide`, run 48425323231) has the editor's generated black spacer
`faditor_gap_black.png` ("Blank (auto)") as clip 0, and the lobby and Library pictured a project by clip 0. New
`ProjectCover` (plain Java): the first clip that is not the spacer, else the first picture layer, else nothing (the
stand-in shows). `ProjectSummary.coverUri` carries it; the lobby hero, its Recent card and the Library card use it.
`videoUri` is unchanged (the old mini list still opens the editor from it). Host test
`tools/jvm-harness/run-projectcover.sh`: failed 5 of 9 with the spacer check removed, then 9/9. This is the likely
cause of the Fold's "plain grey box" too (grey there, black here); not seen on the Fold.

## Nav spec (DR2-e), 2026-12-09

Branch `claude/nav-palette-20261209` (built on `joy-creator` a47a49e55). NAV_SPEC P2, P4, P9 and §5 destination 35.

**Inventory first (what already existed):**
- Live strip (P9): built (SHELL-20, `ui/livestrip/LiveStrip` + `LiveJobs`, attached in `MainActivity`). It heard
  recording (camera and screen) and export only. Its TRANSCRIBE and AI kinds existed but **nothing ever reported to
  them**. It shows on the main shell's screens, so it does survive leaving the editor; the room activities do not carry it.
- Search: the lobby's magnifier opened the Library with its search focused. The Settings hub has its own search
  (`SettingsSearch`). No palette anywhere.
- Hold-to-fan: none. Floor words were tap-only (`addFloorWord`), each with a hover label.

**Built:**
1. **Search palette** (`ui/nav/SearchPalette`): swipe down anywhere on the lobby (`PullDown`, a frame around the
   lobby's view; sideways drags stay with the marquee and recents) or tap the magnifier. Finds the 7 rooms (by name
   and by what they make: "paint" finds Joy Brush), every Settings hub row (the hub's own rows through the new
   `settingshub/SettingsLinks`, opened exactly as the hub opens them), the Library's things by name (`LibraryGlance.loadAll`,
   the Library's own read, no second scan) and actions (new drawing, new video project, record, new music visual,
   new character, new title words, Library, supplies, ask Joybot, Story Board, Remote, Settings). Offline, matches as
   you type, one typing slip forgiven, initials ("jb"), recency-ranked (picks remembered in prefs `nav_palette`, Library
   items by change time). Nothing typed shows recent picks, the 5 newest things, then the rooms. Enter opens the top
   row (it wears the ON mark: solid cyan disc, glyph punched out). Last row is always "Search the Library for ...",
   so the magnifier's old job is one tap away. Drawer fill (the shared see-through slider), Frost = blur on API 31+.
   Ranking is pure Java: `PaletteRank`.
2. **Hold-to-fan floor** (`ui/nav/FloorFan`): hold a floor word and its children arc out above the thumb; slide onto
   one and let go to open it; let go on the word or anywhere else and nothing happens; a plain tap is unchanged.
   Children: Detect = Detection settings, Story Board, Motion Lab; Remote = Camera settings, Remote, Record; Bits = QR
   scan, Torch, Shortcuts; Packs = Sheets, Supplies, Characters (Library chips); Setup = Recording, Studio, Look, Folder
   (hub sections). The most-wanted child sits in the middle. Fixed 140 dp reach, arc leans toward the screen's middle
   (left-hand mirror), slides inside the screen. 140 ms press sink, 170 ms fan-out and lit-child change; lit = solid
   cyan, glyph punched out; hover labels on every child. Geometry is pure Java: `FanGeometry`.
3. **Live strip gap filled**: AI jobs (`AIJobService.start/update/stop`) and transcriptions (`TranscriptionEngine.transcribe`,
   via `LiveTranscribe`) now report to the strip.

**LobbyFragment touched (kept tiny for the parallel lobby branch):** `onCreateView` wraps the view in `PullDown` (1 line
+ comment); the magnifier's tooltip and click now open the palette (2 lines + comment); `addFloorWord` attaches the fan
(1 line); two new small methods after it (`openPalette`, `openRoomByKey`, 15 lines).

**Proof:** host tests `tools/jvm-harness/run-palette.sh` (29 checks) and `run-floorfan.sh` (28 checks) all pass;
each was broken on purpose first (recency off, slips off, idle order, lean flipped, packed too tight, pick distance
tiny, pick-anywhere, no slide-inside) and failed. Cloud debug build green (run 48389489355). Cloud emulator (phone
profile, run 48389485659, script `nav_palette`): swipe-down opened the palette, "torch" found Torch first, the
magnifier's palette found Joy Brush from "joy brsh", holding Bits fanned QR scan / Torch / Shortcuts, letting go on
the word opened nothing, hold-and-slide up lit Torch and opened the Torch screen, Setup's fan leaned in from the right
edge, a plain tap on Bits still opened Settings on its tools; no crash in the log. The emulator showed the lobby's big
marquee words reading through the palette rows, so the rows now sit on a second layer of the same see-through fill.

**Landed 12-09 (project lead):** the second see-through layer still let STUDIO read through row 1 (emulator run 48394779136), so the palette window now dims the lobby behind it (0.8; the palette keeps the drawer fill). Rows read cleanly in run 48408788193 and on the landing build, run 48412910091. POINTS -6, 2 left (below).

**Not proven:** on the Note 9 (real touch, stylus hover labels, haptics, Frost blur), with real projects in the
palette (the emulator had none), the transcribe and AI strip pills (no model runs on the emulator), the wide (tablet)
lobby. Owner's taste on the children chosen per floor word and on the palette's look.

## 12-09 late (project lead)
Chip labels: half-the-lean padding and an 8sp step-down; Recording clears its slant (emulator 48452486064). Tablet lobby with a project seen (emulator 48457327930): picture hero, Recent card, six chips, floor under the row. Look nit owed: the tablet Recent card cuts 'just now' to 'just no'. The earlier tablet run that stayed in the editor was a one-off (Close & Save worked on the re-run).

## 2026-12-23: the first five minutes of the Lobby and the Library (front door + files)

Fresh install, cloud emulator, touches counted (`tools/cloud/emulator/lobfirst.py`; before 51249964775 and 51261060165, after 51269073974).

| Who | Wants | Touches |
|---|---|---|
| everyone | from the icon to the lobby | 8, of which 6 are the folder step |
| artist | start a drawing, a character, a music visual, a video, a recording | 1 each |
| artist | back to the drawing | 1 |
| pro | open the Library; look at a film, photo, song, note | 1, then 1 each |
| pro | rename / throw away / take it back | 2 / 3 / 1 |
| pro | search, sort, choose two | 1, 1, 3 |
| toddler | 40 taps in each | nothing in the folder lost, no crash |

Moments of doubt, closed: the Library said 50 items to someone who had made two (the app's own looks); "My look" and "My look 2" with nothing in them; New beside Start one, the same door twice;
the magnifier did nothing; Enter on a real keyboard did not rename; the photo viewer said "Photo viewer", not the photo's name; Character opened an empty project list (closed by jb-tools as AVF-1).

Still there:
- The empty lobby: a grey sentence in an empty box, a faint demo line, nothing in the lower third. Owner's pick: `tasks/screens/lobby-first-five-20261223/empty_lobby_options.png` (LF-a).
- Closed later on 12-23: MusicScape looks draw themselves on their cards (LF-b, `lfb_looks`); a blank "Drawing 1" is no longer kept (jb-tools, 3be5c6062); the Library's number in the lobby, and the lobby's row, went stale after a change inside the Library (`lobfirst_count`: 2 against 6 before, 5 and 5 after).
- By design, not a fault: the empty "My look" card is a plain dark picture, because the look is empty.

## 2026-12-23: the first ten seconds (front door + files)

From the tap on the icon to a lobby that answers. Timer: `perf/StartClock` (debug builds, only while `files/startclock` is there), read by `tools/cloud/emulator/start_clock.py`
(`start_first`, `start_many`, `start_short` for Android 13; `tools/phone-queue/entries/start-clock-note9.ps1` for the Note 9).

What held it back, and what was done:
- The logo stood still for a flat 800 ms. Now Android draws it from the tap, and it gives way as soon as the lobby is ready.
- The lobby said "Nothing edited yet" to a person with ten projects until the phone had been read. Now `LobbyMemory` keeps the last lobby (words and small pictures, in the cache); it is checked against what is still on the phone, and the real read follows.
- Everything under the picture jumped up by 109 to 444 px after the first picture, and the room names shrank from full size. Now both are settled before anything is drawn.
- The intro was built twice on a phone set to light, with a black flash between, and its page slid down 95 px. Now once, at its full height.
- Android 12 and later showed two different logos in a row. Now one.
- The icon's shortcuts were set twice at each start on the main thread. Now once, later, off it.

| Cloud emulator, closed app, 2nd and 3rd opening | Old: lobby seen | New: lobby seen | Old: answers | New: answers |
|---|---|---|---|---|
| empty library | 1.9, 1.8 s | 0.8, 0.8 s | 2.8, 2.8 s | 1.0, 1.1 s |
| 2,000 files, ten projects | 1.8, 2.0 s | 0.8, 0.9 s | 4.4, 4.4 s | 1.2, 2.1 s |
| just installed (intro, one opening) | 2.6 s | 1.1 s | 4.4 s | 1.3 s |

Old 51493916887, new 51507271042; Android 13 old 51506300862, new 51506248999. These are separate cloud computers of uneven speed (an earlier new run was slower: 1.0 to 1.2 s seen, up to 4.6 s to answer), so the
fair comparison is the Note 9's, old and new in one entry (FIRST10-a). On the 2 GB emulator the lobby did NOT come sooner (old 1.8, 1.9 s; new 2.1, 2.3 s, runs 51503120116 and 51503060705): it comes whole instead of half empty.
Rooms: timed, not changed. On the emulator, coming back from MusicScape or TitleScreen can take many seconds; its graphics are done in software, so the Note 9 decides whether that is real.

## 2026-12-24: finding a thing again (front door + files)

The lobby's search (the magnifier) and the Library's, tried the way people look. Walk: `tools/cloud/emulator/find_way.py`; old app 20 checks failed (51531871549), new app 46/46 (51547934201).

| Typed | Before | Now |
|---|---|---|
| half a word (`hou`), a name in Hebrew | found | found; Hebrew also with its points |
| a slip (`huose`) | lobby only | both; one slip in a word, and only when nothing matches exactly |
| a day (`today`, `last week`, a month, a year) | nothing | both; the phone's own language, and English |
| a kind (`drawings`, `photos`, also sketch, film, music) | lobby in part | both |
| words said in a project's recording, or in its titles | nothing | both, with the sentence shown under the name |
| Arabic as it is typed (`اغنيه` for `أغنية`) | nothing | both |
| a thing now in Trash | nothing | lobby: a last row, "In Trash", opens Trash at it; Library: "1 in Trash" on the count line and a button when nothing else matches |

Touches from the lobby to the open file: two and the words (magnifier, row). By the Library: it carries the words over now; before, "Search the Library for ..." opened an empty search.
It says why it matched when the name does not: said "...", title "...", a tag, the file's name, or the day. No new look.
Found on the way and fixed: with the app lock on, the lobby's search listed recordings and photos and opened them without the unlock. It leaves them, and Trash, out until the Library is unlocked.

Limits, on purpose or left:
- A recording has words only once it was transcribed in a project; one never transcribed is found by name, day and kind.
- Projects have no colour anywhere in the app, so there is none to find by. Giving them one is the owner's choice (FIND-a).
- Words written inside a JoyBrush drawing, and the text of documents, are not searched.
- When other things match too, the Library only tells how many are in Trash on its count line; the lobby's search has the row to touch.

**12-24 DR2-d closed (front door + files):** walk `dr2d_fold_open` runs the cover check at the opened Fold's own size (1812x2176, density 420): the stat line starts right of CREATOR, and a project holding only a picture fills the hero with that picture (51567423934, looked at). It is an emulator at that size; the Fold itself was not used.

## 12-24 FIRST10-a closed: the Note 9 comparison (front door + files)
Queue `1453-startclock-both`: old and new in one entry, debug builds, 956 projects. Time until the lobby answers a touch:

| | old | new |
|---|---|---|
| closed | 5.3 s | 3.55 s |
| just installed | 4.17 s | 4.03 s |
| after a restart | 5.27 s | 3.68 s |
| short of memory | 5.42 s | 3.55 s |
| still there | 0.41 s | 0.35 s |

About 1.75 s of the new 3.6 s passes before any of our code runs.

- [x] The recorder started with the app: every open and close was told to `RecordingService`, which Android then started (about 0.13 s, and GPS
  if places are saved). It is told only while it runs. Walk `capture_quiet_open`: 8 of 8 (51590100454); the old app fails (51578935977).
- [x] A room's first opening is mostly one stretch of the main thread. In Studio 0.49 s of 1.9 s was Android reading the room's code.
  `RoomsReady` reads it in the background once the lobby has been quiet for 2.5 s. Walk `rooms_first`, five cold starts each: Studio 1.55 -> 1.08 s,
  JoyBrush 1.47 -> 1.18 s, Avatar 1.48 -> 1.44 s (51597362640 old, 51597353430 new). Not run on phones Android calls low-memory.
- [x] Capture, Screen: Record tapped twice quickly opened Android's question twice, 4 times in 8. Once now, 8 of 8. Walk `capture_screen_twice`
  (51590100454; the old app fails, 51587473409).
- [x] Note 9, two rounds each (`1462-front-rooms-ab`): Studio's first opening 2.00 -> 1.67 s; JoyBrush and Avatar within the noise (old 1.40 and 1.32, 1.56 s; new 1.36, 1.33 and 1.33, 1.38 s). The rest of a room's opening is its own screen being built; that belongs to the rooms.
