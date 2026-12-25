# FOLD-1: Fold FadCam's features in under Joy Creator names

**Milestone:** M3 (alongside M1/M2)  ·  **State:** 🔨 Remote Studio restyled and locked (11-15); Smart Detection restyle next  ·  **Owner:** open (lead assigns per piece)  ·  **Checked:** 2026-11-15

## 12-06 evening: Note 9 check (owed-checks session)

- ✅ The two agent-made test videos ("Camera 2026-12-05 19.38" and "19.50") erased from Recently deleted (owner's 12-06 ruling: agent-made test videos may be erased). Smart Detection's new look seen on the Note 9 (flat chips, empty Story Board). Capture → On motion starts and waits ("Recording paused") with the detector loaded (Play smoke copy). Still not run: a recording actually started by motion, Detect marks on the timeline, front and back as two files (each needs a moving subject or a dual-camera setup). Capture is back on **Always**.

## Why it matters
The owner, 10-28: "we were actually going to rebrand a lot of those features and fold it in, because multi-camera and
the ability to discover objects in a scene can be really useful." FadCam's best mechanics become Joy Creator features
with their own names and looks, instead of FadCam leftovers or cuts. Ruled 10-17 (HANDOFF_STUDIO_UI_20261017 "OWNER
DECISIONS"): Remote / Server Room and Smart Detection are launch features. Planned 07-02 in
[`DESIGN_JOY_CREATOR.md`](../DESIGN_JOY_CREATOR.md) §7 (CAPTURE → LIBRARY → STUDIO, Remote as a capture superpower).

## Done when
- [ ] Each piece below has its Joy Creator name, look and place in the app (no FadCam wording, no "forensics", no "evidence"),
      is phone-proven, and has a STATE row with help mapping.
- [ ] Nothing a FadCam user had is lost without the owner's yes.

## The pieces (state 10-28; sizes from [`audits/fadcam_inventory_20261028.md`](../audits/fadcam_inventory_20261028.md))
| Piece | From FadCam | Joy Creator form | State |
|---|---|---|---|
| **Remote Studio** | LAN streaming + web remote (`streaming/`, `assets/web/`) | Watch and control the phone camera from a browser on your Wi-Fi; later, a remote phone as a second camera | Cloud parts being cut (S19, `claude/s19-cut-20261028`); restyle owed |
| **Multi-camera** | dual camera (`dualcam/`) | Front + back at once; a remote phone as another angle; becomes Studio layers | Dual-cam exists (STATE §1 🟡); multicam editing not built |
| **Smart Detection / find things in a scene** | motion, noise and object detection (TFLite, OpenCV) | Motion- and sound-triggered capture; find people, pets, objects in recordings | Built in FadCam form; restyle owed (10-17 ruling) |
| **Auto-markers** | event logs from the detectors | Interesting moments become timeline marks and chapters on long recordings | Timeline marks landed 10-28 (STU-3) to receive them; not built |
| **Story Board** | the forensics evidence board (ForensicsGallery/Events, Room DB) | Pin, tag and sequence clips, pictures and notes before editing; hand a rough cut to Studio | Not built (no code under that name) |
| **Annotation** | `fadrec` annotation (~18,000 lines) | Draw on screen recordings now; later a JoyBrush layer over video | Built in FadCam form; JoyBrush layer: design written 12-24, nothing built ([spec](../SPEC_FLOATING_DRAWING_JOYBRUSH.md)) |
| **Dual-stream recording finish** | screen + webcam recording | The webcam file rolls over on long recordings like the screen file | Built 12-04 (9184f2980, `run-dualstream.sh` 22/22, re-run 12-09); not tried on a phone ([result](../cloud-jobs/results/capture-dualstream-20261204.md)) |
| Verified original badge, cross-device sync | integrity hashing, sync queue | parked (DESIGN §7) | parked |

## Progress
- 11-13 (app-shell lane): names only. The Remote screen and its Settings row say **Remote Studio**; the old Lab tab and the lobby word say **Detect** (Smart Detection); no "forensics" or "evidence" wording is left in the English strings. Seen on the Note 9. Restyles, auto-markers, Story Board and multi-camera untouched.

- 11-15 (capture-rooms lane): **Remote Studio** restyled and locked. The web page is Joy Creator's (Joybot instead of FadCam's robot, house tokens, local fonts and icons, same-Wi-Fi wording); the level rings use the owner's pick **rings B** (green, amber, red in house colours, flat); Remote is **locked by default** with a pairing code on the phone (bug hunt B3), proven on the test Fold. Before/after shots `tasks/screens/capture-20261115/`.

- 11-15 (capture-rooms lane): **Smart Detection** pass 1: house colours on every screen, activity levels and heat map in the house language, the photo viewer's leftover "EVIDENCE" strip gone (seen on the Fold). Left: the evidence-board decor (binder clip, tape, torn paper) needs a design page; chip colours wait on the owner (S9).

## What is left
- [ ] Order with the owner: suggest Remote Studio restyle first (it ships), then Auto-markers (cheap now that marks exist),
      then Smart Detection restyle, then Story Board, then Multi-camera.
- [ ] Each piece gets its own small spec or design page before building (the mix-and-match page habit).

## Files and traps
- Never delete FadCam data stores (the Room DB, event logs): hide and repurpose (DESIGN §7 rule).
- Keep FadCam's credit and licence in About (GPL-3).

## 11-24 (website lane, no phone): Auto-markers spec and the mapping maths
[SPEC_AUTO_MARKERS_20261124](../SPEC_AUTO_MARKERS_20261124.md): Detect's moments (`ai_event` rows, joined to a clip by its source uri) are *offered* as named timeline marks (chip, list sheet with a picture per moment, one Undo); never automatic. Built so far: only the pure mapping, `ui/faditor/markers/AutoMarkMapper` (trim, speed, reverse, two uses, de-duplication), with `tools/jvm-harness/run-automarks.sh`: 18 checks pass, and 5 fail when the speed and reverse maths is deliberately broken. Not wired into Studio (no reader, no chip, no sheet yet) and not on a phone. The owner's three decisions are at the end of the spec (offered or automatic; which kinds; clusters as regions).

**11-24 later:** auto-markers wired: `markers/MomentsReader` (reads `ai_event` through the Detect database by the clip's source uri, never throws), a **Moments Detect found** button in the marks popup (`TimelineMarksPopup.Host.addDetectedMoments`, implemented in `FaditorEditorActivity.addDetectMomentsAsMarks`), one undo step, no doubles, capped at 50. Cloud build run 45385200770 on `b7f1651cf`: green. Owed: a Note 9 check with a real short recording made with Detect on; the list sheet with a picture per moment and the best-20 default from the spec; Joybot's idea button. Next FOLD-1 piece: Smart Detection restyle pass 2 and Story Board need design pages first (owner's mix-and-match habit), so no code until those exist.

**11-24 (the list):** the sheet from the spec is built: a list with a frame from the recording beside each moment (`PartThumbs.videoFrameAt`), the best 20 by confidence ticked (`AutoMarkMapper.best`), choose then **Add marks**, one undo step. Cloud build run 45388172736 on `0b71fe67a`: green; 23 host checks. Owed: the Note 9 check with a real recording made with Detect on; Joybot's "add the moments" idea button. Nothing else on FOLD-1 can start without a design page (Smart Detection restyle pass 2, Story Board, multi-camera).

## 12-04 (Capture lane, no phone): multi-camera, first part
Front-and-back camera settings: **Save as: One picture / Two files**. Two files = main camera alone in the main video
(`GLWatermarkRenderer.setPipInRecording`), second camera in its own silent video beside it
(`dualcam/service/SecondCameraFile`, the dual-stream webcam encoder), named so Studio offers them as a linked pair.
Left: phone proof; remote phone as another angle (design page); more than two angles. Also 12-04: record on motion or
on sound on the camera screen ([result](../cloud-jobs/results/capture-detect-20261204.md)).

## 12-05 (detect-restyle lane): Smart Detection restyle pass 2, and a short Note 9 turn

- [x] Restyle: flat zinc gallery cards; the paper look (torn cards, clips, tape, string) is the side menu tick **Pinboard look**,
      off by default (it was on in test builds). On/off settings are tick boxes (`forensics/ui/view/DetectTickBox`), house inks
      on the monitor and screens, flat export pills, hover labels on menu rows. Check: `python -B tools/check_detect_restyle.py`
      (34 findings on the old code). Cloud tests run 47582805199 pass; emulator run 47568647558; pictures
      [`screens/detect-20261205/`](../screens/detect-20261205/). Not seen on a phone.
- [ ] Record on sound (Note 9, partly): waits paused with "Waiting for a sound.", starts on a sound, saves one video. It never
      paused at the default sensitivity 80: the room measured about -44 dB (median), above the -50 dB pause line. A second run at
      sensitivity 30 ran on after the phone was picked up and unplugged: the phone log shows it pausing on quiet and
      resuming on sound (three pairs, 20:10 to 20:12). Open question: should On sound have its own sensitivity, or learn
      the room's level when you press record?
      **Answered 12-09 (branch `claude/serene-mclaren-9c12d2`):** it learns the room. The first second after record is the
      room's quiet; the sensitivity now means "this much louder than the room" (0..100 over 40 dB); the room level drops at
      once and creeps up slowly for a steady fan (0.5 dB/s waiting, 0.1 dB/s recording). `run-capture-trigger.sh`: the -44 dB
      room at sensitivity 80 failed first (21/27 on the old code), 27/27 now. Note 9 check owed: quiet room pauses, talk starts.
- [ ] Record on motion, Detect moments and loud moments as timeline marks, front and back as two files: not run.
- [x] Note 9 put back (12-05 20:24): no recording running, Capture "When to record" **Always**, Motion Lab sensitivity
      **80** (checked in the stored settings). The two test videos ("Camera 2026-12-05 19.38" and "19.50") were moved to the
      app's Trash, not erased; the second one ran while the phone was being carried.
- Seen in passing: the pill at the top of the camera screen ("Recording 0:03") keeps counting while an On sound take waits.
- Naming still open: "Motion Lab" keeps its name.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator: **On motion** starts the recording from the emulated camera's moving picture ("MotionLab armed", then START_RECORDING) and saves one video (runs 48098383738, 48102768133). [shots](../screens/phone-sweep-20261208/motion.jpg), [frames](../screens/phone-sweep-20261208/recordings_frames.jpg)
- ❌ then fixed, **not landed**: **Two files** made no second file. The second camera's encoder was refused (a profile with no level, ACodec error -38) and the app fell back to one picture. Fix on `claude/eloquent-visvesvaraya-098a94` (8077ecf3f: level added, plain-format retry). Retest: both videos saved (main 1080x1920 with sound, second upright and silent), run 48102768133. Whether the Note 9 refused it too is not known. **Phone pass owed before it lands.** The screen-recording webcam file uses the same code.
- ✅ emulator: **Loud moments** and **Moments Detect found** list with pictures, add named marks, and one Undo takes the Detect batch back (run 48109540039, [shots](../screens/phone-sweep-20261208/marks_moments.jpg)). The Detect rows were seeded by the test: **the detector finding a real person or pet is not proven** (the emulated camera has no real subject).
- Phone still owed: motion from a real moving subject (try a video playing on the PC screen in front of the camera), the detector on that video, loud marks from a real recording, two files with the real front camera (mirroring, lip sync). The new Detect look was already seen on the Note 9 on 12-06.

**Note 9, first pass (12-08 evening):** ❌ **Two files cannot work on this phone**: it will not run the front and back cameras at once (log: "concurrent API confirmed: false", the first camera is dropped when the second opens). That is older than this job and covers every front-and-back mode; the app said "Camera initialization failed" ([shot](../screens/phone-sweep-20261208/note9_dual_before.jpg)). It now says in plain words to choose Back or Front camera (9f3a373c6). Emulator on 483cf5348: both files still save, about 30 s each (run 48168589894). **On motion** cannot be proven on the Note 9 by an agent: there is no safe moving subject.

**Note 9, second pass (12-09, build 483cf5348):** ✅ pack card says "Brushes: 1" ([shot](../screens/phone-sweep-20261208/note9_pack_card_brushes_1.png); cancelled, test file deleted). ✅ the plain front-and-back sentence is in the log, but a second toast "Camera initialization failed" still showed ([shot](../screens/phone-sweep-20261208/note9_dual_after.png)), because the late second-camera "opened" event ran after the error. Fixed in the next commit (a start-failed flag); **needs one build + Note 9 check before landing**. VisLab Joybot on the Note 9 has an AI connected, so it showed the connected greeting (idea buttons present, [shot](../screens/phone-sweep-20261208/note9_vislab_joybot_ai_connected.png)); the offline wording was seen on the emulator only. Phone left on Home, settings restored, lock released.

**Landed 12-09:** Note 9 build d4a08042a shows only the plain front-and-back sentence (no second error toast; [shot](../screens/phone-sweep-20261208/note9_dual_plain_message.png)). Encoder fix (8077ecf3f) and Joybot wording fix landed with it; POINTS rows FLD-b and BOT2-e removed. Still owed on the Note 9: motion from a real moving subject (an agent has no safe one), the detector on real footage, loud marks from a real take, and the front camera as the only camera (mirroring, lip sync).

**Overnight queue (12-09):** entry `C:/Temp/phone-queue/pending/60-phonesweep-room-shots.ps1` (build d4a08042a) takes lobby tab, VisLab strip + Joybot and pack card shots; read `C:/Temp/phone-queue/results/60-*/result.txt` (LOOK lines need eyes) and land/close ICON-1, ART-1, PREVIEW-1, STYLE-1, UI-JBRAND from it. Still owed with no script: STU-3 region export, offline help answers, detector on real footage, motion from a real subject, SAFE-1 TextLab folder-away.

**12-09 Note 9 lobby pass (build d4a08042a):** Studio, Avatar, Capture and Sprite Lab lobby tabs draw whole: hero, Carry on / Open / Record, Library row, four action buttons, bottom bar ([sheet](../screens/phone-sweep-20261208/note9_lobby_tabs_sheet.jpg)). The overnight queue entry 60 shots were all unreadable (a PowerShell byte-writing fault), so only this live pass counts. Not done: VisLab, TextLab and JoyBrush tabs, Studio pickers and the Avatar tabs as a design-record comparison; ICON-1, ART-1, PREVIEW-1, STYLE-1 and UI-JBRAND stay open. Note: my taps also opened Sprite Lab on a TEST sheet ("Sprite pang") and added cells to its frame sequence on the Note 9; harmless sandbox data.

- 12-10 (free1-ui1): **Story Board options page** for the owner, `.claude/artifacts/FLD-storyboard-options.html` (mix-and-match, phone true size + Tab S8 sideways). Lead look "A board for each story": anything in the Library pinned to named boards, numbered and dragged into story order, own tags, note cards, Send to Studio makes a project in that order with notes and Detect moments as marks; house cards with FadCam's pinboard kept as a setting; doors in Detect and the Library. What exists today (research 12-10): the screen called Story Board is `forensics/ui/ForensicsGalleryFragment` showing only Detect snapshots (`AiEventSnapshotEntity` via `ForensicsDatabase` v5); no tag, note, order or pin columns; the only Studio hand-off is `RecordsMediaActions.openInStudio(List<Uri>)` (videos only). Build waits for his picks (POINTS FLD-d).

## 12-10 (front door + files lane): Story Board parts that need no picks
- [x] Data model and store: `studiokit/.../joyfolder/StoryBoard.java` (FILE cards by Joy-folder path + fingerprint, SNAPSHOT cards by Detect id, NOTE cards; list order is the story order; tags kept once, any case; every change is one call, `copy()` for Undo; `filesInOrder()` for Send to Studio) and `StoryBoards.java` (one `<id>.board.json` per board in `.joycreator/boards/`, atomic writes, delete to Recently Deleted, `pin`, `relink`, `renamed`, `pinnedRels`). `tools/joyfolder-tests/StoryBoardTests.java`: 78 pass; with fingerprint relink broken, 5 fail.
- [x] Library: **Pin to Story Board** on an item's sheet (`ui/library/LibraryStoryPin`; files of material and work kinds, not supplies or pack items); the newest board gets the pin (one called "Story Board" is made on the first pin); the row says **Unpin from <board>** once the file is on it; a small pin at the card's lower left and "On a Story Board" in its description. Each Library load relinks the boards, so renames anywhere keep pins.
- Proof: cloud tests run 48511039024 (studio 333 pass); emulator run 48511601194 `library_storyboard`, 10/10 (pin, board file, fingerprint, card pin, Unpin row, rename outside the app kept, unpin leaves the file). Not on a phone.
- Left for free1-screens after the picks: the board screen (layout, story strip, drag order), choosing among several boards when pinning, tags and notes UI, Send to Studio, the Detect door (`pinSnapshot` is ready).
- 12-10 later: **Note 9 (queue 242-door-storyboard-r3, agent):** the Library pin works on a real phone: found the test picture through the debug Library door, Pin to Story Board wrote a board file with a fingerprint, the card shows the pin, the sheet then says Unpin and unpinning removes it; test picture and the new board removed after. (240 and 241 were script faults: screen dumps fail while Joybot animates, then the real folder took ~21 s to read.)

## Story Board: owner picks locked 12-10
His line from the options page ([FLD-storyboard-options.html](../../.claude/artifacts/FLD-storyboard-options.html)): `Story Board picks: L1 · A3 B2 C2 D2 E2 F2 G2 H3 I3 J2` (the lead's whole look L1).

| Row | Pick | Meaning |
|---|---|---|
| A3 | Anything in the Library | Recordings, clips, photos, pictures, drawings, sounds, Detect's snapshots, and note cards. |
| B2 | Pin from the Library | "Pin to Story Board" on any Library sheet (and Detect's moments); a pin on pinned cards. **Built** (30b168b05, Note 9 queue 242). |
| C2 | Board + story strip | Cards above; a strip of small pictures in story order along the bottom. |
| D2 | Numbered, drag to reorder | Each card shows its place; hold and drag; one undo per move. |
| E2 | Your own tags | Typed tags (the Library's project tags); Detect's labels become tags. |
| F2 | Note cards | A note is a card in the order; in Studio it becomes a timeline mark with its words. |
| G2 | Send the board | One button: a new Studio project in story order, notes and Detect moments as marks; the board stays. |
| H3, **inverted by the owner** | **Pinboard look is the DEFAULT** | Tape, binder clip, torn paper by default; house cards are the alternative, kept in Joybot's settings. His reason: "the pin board actually puts people in a different frame of mind where they don't feel like they're looking at files. I think it might get the creative juices going more." Keep it tidy and legible: numbers, tags and pins readable on the paper colour. |
| I3 | Detect and the Library | Both doors open the same boards; Joybot and search find it too. |
| J2 | A board per story | Named boards, switched from the title; Detect's snapshots have a board of their own. |

**Top bar (owner 12-10):** the ⋮ goes. **Joybot** sits rightmost: a tap opens his chat starting with the old ⋮ actions as plain buttons, plus an offer to help explain anything (the JoyBrush model). To his left **Send to Studio**, with the existing Send to Studio icon (Studio with an arrow): send to Studio, or export from there. Left of that, **Search**.

Build: front door + files lane, after DOC-1c (POINTS FLD-d 6, FLD-d1 3, FLD-d2 3).

### Build plan (front door + files lane, 12-10)
- [x] Screen `ui/library/StoryBoardActivity` (Library package: reuses its thumbnails and names). Top bar: back, board name with ▾ (switch boards, New board), crumb "STORY BOARD · N BOARDS"; right side Search, Send to Studio (Studio-with-arrow icon), Joybot rightmost. No ⋮.
- [x] Tag chips under the bar: All, each tag on the board, "+ tag" (types a tag onto the chosen card).
- [x] Board: cards in story order, each with its number; hold and drag to move (one undo per move). Tap opens the file as the Library does; a card's sheet: note, tags, open, take off the board. Note cards in the order. Missing files show as missing, never dropped.
- [x] Story strip along the bottom: small pictures in story order, note cards as dashed marks, "STORY ORDER · N PIECES · ABOUT m:ss".
- [x] FLD-d1 look: pinboard by default (warm ground, paper cards, tape, slight tilt, readable numbers/tags), house cards as the alternative, switched from Joybot's buttons.
- [x] FLD-d2 Joybot: `IdeaEngine.Room.STORYBOARD` buttons (New board, Rename, Add a note, Delete board, Look: pinboard/house cards, Undo, Explain) through `StoryBoardHands` + `StoryBoardActions`, on the player model.
- [x] Send to Studio: a new Studio project (`EXTRA_START_SHARED` in story order, named after the board); notes become named timeline marks at the start of the piece after them (new `EXTRA_START_MARKS`). The board stays.
- [x] Doors (Library + debug; Detect in the second pass): a Story Board button in the Library's top bar; the debug RoomDoor `-e room storyboard`. Detect door, snapshot cards and Detect moments as marks follow in a second pass.
- [x] Pure parts in studiokit with host tests (send plan: files + marks; search filter); emulator script `storyboard_screen`.
 - [x] Second pass (12-10): Detect's door to its own board (`StoryBoardActivity.detectIntent`), Pin to Story Board in Detect's batch sheet (labels become tags), snapshot cards with picture and name, Send sends each moment's recording with a mark at the moment (`StoryBoardSend.Moments`). Emulator `storyboard_detect` 13/13 (run 48697707909); `storyboard_screen` 19/19 again (48697708023). Studio no longer closes when FFmpegKit cannot load (falls back to MediaMetadataRetriever).
The player's pin-by-link (`StoryBoardPins`) stays as free1-screens uses it.

## 12-11 More phones: owner's picks, LOCKED (FLD-e + REM-fleet)
Picks line: `More phones picks: mixed · A3 B3 C2 D1 E3 F1 G2` with G changed by his own mock-up to **G4** (G2 + whole
tracks). Design page: [UI-Remote-fleet-and-second-camera-options](../design/UI-Remote-fleet-and-second-camera-options.html)
(opens on "Your picks", L4). **Built and landed 12-23 (67d6c6470)**; two emulators, run 51258046062. Real phones and lining up by sound are owed.
- **A3, join: found nearby, you say yes.** Phones on the same Wi-Fi with "Join as a camera" open show up by name; tap
  Let it join. His words: "automatically finding nearby phones is the best". (Joining still needs this phone's OK.)
- **B3 + C2, the fleet: every phone as its live picture tile** on the Remote screen.
- **D1: a camera-icon row under each phone** (the shared camera-icons row).
- **E3: tick who films.** One record button films on the ticked phones.
- **F1: each phone keeps its file at full quality and sends it after stop** (Wi-Fi only; kept until this phone has a
  whole copy).
- **G4, in Studio (his combined mock-up):** after recording, every angle arrives UNCUT on its own thin track, lined up by
  sound. The angle tiles play side by side on top; tap one while it plays to cut to it. A "Cut" lane below collects
  the cuts, with the sound running under it. One undo per cut. The originals are never trimmed: re-cut any time.
- **The switcher belongs to Studio, not the Remote screen.** It shows whenever the project holds a multi-angle take.

## 12-24 Detect as someone really uses it
Walks `detect_hard` and `storyboard_detect` on the emulator, with the app's own recorder and index fed what the detector would
give them. Old code: 15 of 25 checks failed (1,745 moments for one stirring cat, 46 for 6 people, half pictures on a full phone,
a renamed film's moments lost, deletions still on screen, nothing back in Detect from Trash) and Studio opened on a film that was
gone. The same checks pass on the fixed code.
- [x] Fixed: see the STATE row "Detect holds up in real use".
- [ ] free1-screens: `digitalForensicsEventRecorder.onNextFile(...)` where a take moves to its next file (asked 12-24).
- [ ] A real night on a phone. Nothing here was seen with a real camera.
- [ ] One early walk left 1 of 681 pictures unlisted after a kill. Cause not found; if it returns, look for "MomentRepair: Not listed" in the log.
- What to rebuild of FadCam's Detect, and in which order: [DETECT_REBUILD_ORDER](../specs/DETECT_REBUILD_ORDER.md).

## 12-24 Detect's store (FR1-d1)
- [x] Before: today's store lost all 300 test moments from versions 1 to 4, from a newer store, and from a damaged or missing one.
- [x] `StoreMove` makes the new store beside the old one, counts, then swaps; the old one is kept. The number stays 5.
- [x] Databases to test on: `tools/cloud/emulator/stores/detect`, made on `claude/detect-old-stores-throwaway` with each version's own classes.
- [ ] A phone with a real store (every phone's is version 5): opening it changes nothing but the day's copy.

## 12-24 The events list goes into the gallery (FR1-d9)
- [x] Before: the walk `detect_gallery` failed on the gallery as it was, on everything only the old list could do.
- [x] `MomentSieve` (what is shown and in what order), `MomentSheet` (the sort button's sheet), `SeenMoments`, `MomentStrip` (in the picture viewer).
- [x] "Most pictures first" did nothing in the old list; it works here. Months are left out when the order is not by time.
- [ ] The old list (`ForensicsEventsFragment`, its adapter) stays in place, unopened, until it may go.

## 12-24 Detect's writer (FR1-d2), first part: the cut
- [x] Before: what was seen between a cut and the next file having its name lay past the old file's end (walk `detect_hard`, step `cut`, failed).
- [x] `CutMoments` moves it to the file it is in; a moment across the cut is one in each; the pictures' names go along, so Trash puts them back in place.
- [x] 12-25 the rest rewritten. Old and new side by side in `detect_hard`: stamps alike, 2,051 and 2,108 pictures kept (it differs from run to run); the old one left a whole-picture landscape cut-out without a stamp and kept broken pictures.
- [x] A film's size, length and format are no longer looked up while it is being recorded; they are measured after the take.
- [ ] A real take in several files with somebody in front of the camera at the cut (Note 9).

## 12-25 Note 9 field run, silent (queue `fld-field-takes-note9`)
- [x] Record on sound: quiet room 0 starts in 40 s; talk played into the app 2 starts, 2 stops, sound in the film.
- [x] Record on motion: waits while nothing moves, 2 starts and 2 stops with the lamp, sound in the film.
- [x] Webcam as its own file with parts: 6 and 6, each pair within 0.2 s. (The run says FAIL: my check knew only the ending `_webcam`, the parts end in ` webcam`; Studio knows both.)
- [x] Loud marks: six for one bang, as silence between sentences was the "typical" level. `LoudMoments` now also asks 2.5 times the talk; `LoudMomentsTest` failed first (8 marks), then 1. Not yet seen again on the phone.
- [ ] Detect's moments as timeline marks from a real take.

## 12-25 Story Board bug hunt (emulator and Java tests; no phone)
- [x] Nothing lost: a save cut off half way, a full phone, a change made while the boards are read, a pin made elsewhere meanwhile.
- [x] Undo takes back only its own change: a card pinned from the Library since stays, one unpinned stays off, a card number is never used twice. No room for them all: Undo is refused with the full-board words and kept.
- [x] Each board its own pictures; 300 cards without 300 cards' worth of views; cards keep their size when turned; the sheet scrolls to "Take off the board"; a chip pressed as a dropped card settles no longer crashes.
- [x] `StoryBoardTests` holds the faults (19, then 21 checks failed on the code before); the walk is `storyboard_hunt.sh`.
- [ ] Not tried: a real phone or tablet, real split screen, turning with a card held.
- [ ] A change still waiting for room on a full phone is lost if the app is closed first (the file stays whole; "Couldn't save the board" was said).
- [ ] Joybot says there is nothing to undo when a full board refuses his Undo (`StoryBoardActions`, `VisLabActions.undone`); the screen says why.
- [ ] Owner's taste: the note mark in the story strip is 3 dp wide and hard to tap; wider is recommended.
- [x] A card just pinned in the Library showed no pin until the Library was opened again (`LibraryItem.sameShown` did not look at it); tested in `tools/library-tests`.
- Known limit, older than this: with exact copies of a picture in the folder, a pin whose file is renamed outside the app can go to a copy. To see it: put the same picture in twice, pin one, rename that one in a file manager, open the Library. A fix: among files with the same content, take one that no card holds and that the index did not know before the rename.

## 12-25 FLD-f, floating drawing on JoyBrush ([spec](../SPEC_FLOATING_DRAWING_JOYBRUSH.md))
- [x] 1 JoyBrush opens a copy of a screen drawing.
- [x] 2 The door: [plan and results](../PLAN_FLDF2_THE_DOOR.md).
- [ ] 3 JoyBrush in the recorder's window, test build only: built, good on the emulator; Note 9 measures and the silent 20-minute take queued.
- [ ] 4 Brushes in the Fan: waits for the owner's picks, and Undo must first outlive switching the drawing off.
- [ ] By hand: one line with the S Pen over another app (D11).
- **Next step (paused 12-25):** read Note 9 queue results `1560-jblines-paint-compare` and `1561-jblines-paint-long` against the spec's step 3 measures, and write the verdict there.
