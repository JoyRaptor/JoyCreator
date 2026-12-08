# Avatar Studio: ship checklist, pilot vs phone (started 2026-12-05)

**Status: 42 of 43 ticked** (1 sent back: 43, the final smoothness re-measure; last check 2026-12-06 on 42ed622b8).

**The rule:** an item is ticked only by the checker, the auditor session that did not build it. The checker ticks
only after seeing the item on the Note 9, side by side with the pilot screenshot named on the item. A passing test
or an emulator shot is not enough.

**How an item moves**
1. The build session lands the work on `joy-creator` and messages the checker with the item numbers and the commit.
2. The checker installs a cloud build of that commit on the Note 9, under the phone lock. The checker then puts the
   phone in the same state as the pilot picture and saves a pair in
   `tasks/screens/avatar-parity-20261205/check/NN-<item>.jpg`, pilot on the left.
3. The item then becomes either ✅ (with the date, commit and pair) or ↩️ (sent back, with the reason in one line).
   A ↩️ item goes back to ⬜ when the build session resubmits it.
4. If a later check finds a ticked item broken again, it goes back to ↩️.
5. The checker messages the count (X of 43) to the coordinating session every time it changes.

**"Same as the pilot"** means the same parts in the same places, in the same order, with the same icons, the same
words and the same lit state. It also means the motion is the same and the screen reacts to the same taps. Sizes
follow the drawn dp; colours come from the global palette; small font differences are fine.

The pilot is `tools/avatarlab/` at 375 x 812, character Topps. Pilot pictures are in
`tasks/screens/avatar-parity-20261205/` (`PILOT_NN-*.jpg`). The appendix holds the original findings: what the phone
did on 12-05 and the suggested fix for each.

Key: ⬜ open · ↩️ sent back · ✅ ticked

## A. Broken things

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 1 | Tapping any zone of the body map (Body included) opens that part's card. No crash on any zone. | PILOT_02-character-setup | ✅ 12-06, 43c4aee55, check/01-body-tap-ok, 01-every-map-zone |
| 2 | Lobby: Open on a scene opens that scene in the Avatar room. Android's "Open with" picker never appears. | (lobby: phone only) | ✅ 12-06, 43c4aee55, check/02-lobby-open-scene |
| 3 | Lobby: the Avatar door shows the real picture of the last character or scene, not a placeholder. | (lobby: phone only) | ✅ 12-06, 43c4aee55, check/03-door-picture |
| 4 | Lobby: New starts a new avatar, not Topps. | (lobby: phone only) | ✅ 12-06, 43c4aee55, check/04-lobby-new |
| 5 | A new scene arrives with the open character in it. Perform works straight away; no "comes next" text anywhere. | PILOT_12-scene-meadow | ✅ 12-06, 87ed33938: from a zoomed arm in Set up, Menu > Create new scene > Room opens New scene 5 with the room and Topps; Empty > Arrange > Motion > Layers > Perform > the scene's card opens the meadow (check/05-new-scene-from-setup-and-from-strip) |

## B. Every screen

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 6 | Top bar: menu, unsaved dot with the character's name, undo, redo, Export, and the round Joybot button. | PILOT_06-perform | ✅ 12-06, 43c4aee55, check/06-09-10-topbar-grid-fit |
| 7 | The Joybot button opens Joybot's sheet as in the pilot. | PILOT_15-joybot-sheet | ✅ 12-06, b2d4545ed, check/07-joybot-tips |
| 8 | The unsaved dot turns on only after a real edit; opening Export does not turn it on. | PILOT_13-export | ✅ 12-06, 77f8beaf5, check/08-dot-stays-grey |
| 9 | Stage has the faint grid and the dashed ground line. | PILOT_04-arrange | ✅ 12-06, 43c4aee55, check/06-09-10-topbar-grid-fit |
| 10 | The figure fits with the pilot's margins; the scene/character strip never covers the feet. | PILOT_06-perform | ✅ 12-06, 43c4aee55, check/06-09-10-topbar-grid-fit |
| 11 | In a scene, the 16:9 frame sits on Joy Creator's doodle backdrop. | PILOT_12-scene-meadow | ✅ 12-06, b2d4545ed, check/11-30-31-32-scene-perform |
| 12 | Round drag rings on the hands and feet in Motion and Perform. | PILOT_05-motion | ✅ 12-06, 14eab7508: round rings on both hands and feet of Topps in New scene 3, in Motion and in Perform (check/12-rings-in-a-scene-motion-perform) |
| 13 | Picking a part zooms onto it and dims the rest; eyes get their rim. | PILOT_18-eye-setup | ✅ 12-06, 42ed622b8: an Eyes pick lights both eyes with their rim and dims the rest; no pin over the eyes; framing as PILOT_18 (eye gap about 15% of stage width on both; my earlier 29% was a misread of PILOT_18) (check/13-eye-pick-no-pin-both-lit) |
| 14 | The hint is the glass pill at the top left, with that part's own line (bold part name and sentence). | PILOT_03-head-setup, PILOT_18-eye-setup | ✅ 12-06, 43c4aee55, check/14-hint-pill |
| 15 | Motion as in the pilot: the path pill slides in and out, the stage zoom is eased, chips scale when pressed and tab changes crossfade. Judged live on both, not only from stills. | PILOT_03-head-setup (live) | ✅ 12-06, 87ed33938: chips now shrink while held (223 to 215 px) and ease back; path slide passed before (check/15-chip-press-frames, check/15-path-slide-frames-30fps). The pilot's plain chips have no press scale at all; only Joybot, Export and scene cards do |
| 16 | Every chip and button that has an icon in the pilot has it on the phone. Lid previews are drawn lids, not white boxes. | PILOT_03-head-setup, PILOT_17-arm-setup | ✅ 12-06, 43f96c921: What is this? is the green wand chip, From a picture… has the wand, Add by hand the plus, the tilt chips the flip, Remove the trash; It turns like a round thing is a tick box (check/16-chip-icons-and-tick-box) |
| 17 | The path is the slanted gradient pill for where you are, with the parent shown as a dim tab. The angle shown in the path is right (no "Left Profile" on a frontal head). | PILOT_03-head-setup | ✅ 12-06, b2d4545ed, check/17-18-26-arm-path-map-flip |
| 18 | The body map's words can be tapped (at least 32 dp), not only its lines; the zone in hand is lit cyan. | PILOT_02-character-setup | ✅ 12-06, b2d4545ed, check/17-18-26-arm-path-map-flip |

## C. Menu

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 19 | The menu can be read: its text never prints over the panel behind it (see-through rule kept, with its own fill or blur). Title "Avatar Studio" with Open / Save / Export icons. | PILOT_01-menu | ✅ 12-06, 87ed33938: Menu, its Create sheet and the Joybot sheet show the room blurred behind them, no words through, never solid (check/19-frost-menu-create-joybot) |
| 20 | Picture cards: Create new avatar (gradient), then each character once with its picture, then Create new scene. The four "Create new avatar: ..." rows are folded under the one Create card. | PILOT_01-menu | ✅ 12-06, 43c4aee55, check/19-20-menu |

## D. Set up cards

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 21 | Character level: Body pins on the picture (Chest, Size, Hips, Ground). The card has Your face, Which way it faces, Limbs and Its own turn drawings. | PILOT_02-character-setup | ✅ 12-06, 43f96c921: Body pins and the four sections as the pilot's, with the Face pins line (check/21-face-pins-note) |
| 22 | Head card starts with Its angles pad, with the diamonds between its dots. | PILOT_03-head-setup | ✅ 12-06, 43f96c921: the pad with its diamonds leads, with the FRONTAL badge and Drag a dot to change when its drawing shows beside it (check/22-head-frontal-badge) |
| 23 | Arm card starts with Its drawings strip, Resting pose, Flip elbow and Try this drawing. Its sub-part row lists the arm's parts, not the head's. | PILOT_17-arm-setup | ✅ 12-06, 43f96c921: strip, then Resting pose / Flip elbow / Guess pins again, then the green Try this drawing; no notes between (check/23-arm-try-chip-green) |
| 24 | Eye card starts with Eyelids. The eye's Turns-about pin sits on the eye, not between the eyes. | PILOT_18-eye-setup | ✅ 12-06, 14eab7508: everything from the last round plus Show the lids (eye icon, beside Remove eyelids; draws the hidden lids as shapes) and the path Topps > Head > Eyes > Right eye (check/24-show-the-lids-and-eyes-step) |
| 25 | Section order as in the pilot on every card: What is this / Rename / Remove at the bottom, not the top. One label column width per card. | PILOT_03, 17, 18 | ✅ 12-06, 87ed33938: What it is (What is this? / Rename / Remove) is last on the arm card; Back one / Forward one / Very back / Very front sit under In front or behind in Arrange (check/25-section-order-arm-and-arrange) |
| 26 | Flip elbow is the small round arrow on the stage, not a pin label. | PILOT_17-arm-setup | ✅ 12-06, b2d4545ed, check/17-18-26-arm-path-map-flip |

## E. Arrange and Motion

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 27 | Arrange: a drawn box with square corner handles, all inside the stage and none under the top bar. A round turn handle below, and the Turns-about pin. | PILOT_04-arrange | ✅ 12-06, 77f8beaf5, check/27-28-arrange-box-stances-order |
| 28 | Arrange: the stance row sits on the stage with little character pictures. Back one / Forward one / Very back / Very front have icons. | PILOT_04-arrange | ✅ 12-06, 77f8beaf5, check/27-28-arrange-box-stances-order |
| 29 | Motion: the stage zooms out to the whole figure on the ground line, with Back to Arrange and Hold this pose on the stage. No Set up selection box. | PILOT_05-motion | ✅ 12-06, 77f8beaf5, check/29-motion-stage |

## F. Perform

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 30 | Perform turns the accent pink (from the global palette) and hides the part header. | PILOT_06-perform | ✅ 12-06, b2d4545ed, check/11-30-31-32-scene-perform |
| 31 | A big ring record button. The take bar stays pinned while the controls scroll. | PILOT_06-perform | ✅ 12-06, b2d4545ed, check/11-30-31-32-scene-perform |
| 32 | Chips with icons (Mic, Voice file, Face, Joystick, moods). Joystick is off by default, and there is no extra Blink button. | PILOT_06-perform, PILOT_07-perform-lower | ✅ 12-06, b2d4545ed, check/11-30-31-32-scene-perform |
| 33 | "Alive by itself" items are lit chips, not tick boxes. The panel ends with a "Use it" row (Export, Sprite sheet). | PILOT_07-perform-lower | ✅ 12-06, 87ed33938: Use it has Export and Sprite sheet; Alive by itself chips lit (check/33-use-it-sprite-sheet) |
| 34 | Mood chips carry their eyelid icons; the weather row is "Breeze", a slider, and its value ("still", or a number with an arrow). (Corrected 12-06: the pilot has no words at the slider's ends; the first wording was the auditor's error.) | PILOT_08-perform-mood | ✅ 12-06, b2d4545ed, check/33-34-BACK-... (the slider half was a wrong criterion, not a phone gap) |
| 35 | Recording a take works: red ring, timeline, lanes, play, undo. | PILOT_06-perform | ✅ 12-05, c5048bb75, PHONE_08-recording-in-scene |

## G. Scenes

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 36 | Director's chair chips carry icons (Scene, Character, Shots). Only the one shown is lit, and none sits over the frame or another button. | PILOT_09-chair-open | ✅ 12-06, 92b06110a: Scene / Character / Shots carry their icons; the 16:9 button sits clear of the picture. In a scene the pilot also places the chips on the frame and lights each strip that shows, and the phone matches (check/36-chair-chips-in-a-scene: PILOT_09, then the pilot in a scene, then the phone) |
| 37 | "A new scene on which set?" is a row of picture cards, one per set. | PILOT_11-new-scene-sheet | ✅ 12-06, b2d4545ed, check/37-set-cards |
| 38 | Picking who comes in uses picture cards, each character once. Scene and character cards in the strip show thumbnails. | PILOT_10-scene-strip | ✅ 12-06, b2d4545ed, check/38-character-cards |
| 39 | Scene Set up: Character / Object / Backdrop / Foreground add buttons, the set picture strip and the "In this scene" list. The header is the scene's name with the director icon, not "Topps". | PILOT_14-scene-setup | ✅ 12-06, 42ed622b8: Scenes tile left of the scene-name header and tabs, hint under the tabs, Character the green go chip, set strip and In this scene below (check/39-scenes-tile-left-green-character). Small: This scene's chips read Rename / Leave / Delete where the pilot reads Name it / Delete the scene (same note and trash icons); the build session is changing the words |

## H. Export, Layers, feel

| # | Same as the pilot means | Pilot picture | State |
|---|---|---|---|
| 40 | Export: a three-way switch (Joy Creator file / One frame / Video), with tick boxes only for what goes in. | PILOT_13-export | ✅ 12-06, 92b06110a: Joy Creator file / One frame / Video switch with What goes ticks (Topps, The set), Send to Studio beside the go button, X to close (check/40-scene-export-switch-and-ticks) |
| 41 | Export and the other dialogs use the house dialog kit with Joybot. | PILOT_13-export | ✅ 12-05, c5048bb75, PAIR_13-export |
| 42 | Layers: fold arrows, a thumbnail for every group, part tags (LEFT ARM, HEAD, BODY), hidden layers dimmed, the pilot's row height. | PILOT_16-layers | ✅ 12-06, 77f8beaf5, check/42-layers |
| 43 | Dragging stays smooth: 99% of frames under 17 ms and fewer than 5% janky, measured with gfxinfo on the Note 9. Re-measured at the final check. | (feel) | ↩️ final check 12-06, 42ed622b8: in a scene it passes (p50 11 ms, p99 18 ms, 3% janky), but with the character alone in Perform the room drops to about 22 ms a frame (98% janky) about 12-15 s after the last touch, idle or dragging, and stays there; it comes back to 11-13 ms for a while after a fresh launch. Not caused by Never still (same with it off). Battery 30 °C, no heat. Earlier passes were measured right after touches or in a scene (check/43-BACK-character-alone-slow-when-idle) |

## Tick log

| Date | Item | Result | Commit | Pair / reason |
|---|---|---|---|---|
| 2026-12-05 | 35, 41, 43 | ✅ | c5048bb75 | Found already right during the audit |
| 2026-12-06 | 1, 2, 3, 4, 5, 6, 9, 10, 14, 19, 20 | ✅ | 43c4aee55 | Note 9 pairs in `check/` |
| 2026-12-06 | 43 | ✅ re-measured | 43c4aee55 | HERO-1 second draw included; pad p99 13 ms, figure drag p99 14 ms |
| 2026-12-06 | 12 | ↩️ | 43c4aee55 | No hand/foot rings when the character is in a scene |
| 2026-12-06 | 13 | ↩️ | 43c4aee55 | Eye pick dims the eyes with the rest; no rim |
| 2026-12-06 | 15 | ↩️ | 43c4aee55 | Path slide can't be judged until 17; chip press-scale not seen |
| 2026-12-06 | 7, 11, 17, 18, 26, 30, 31, 32, 37, 38 | ✅ | b2d4545ed | Note 9 pairs in `check/` |
| 2026-12-06 | 5, 19 | ↩️ regressed | b2d4545ed | 5: new scene stuck on the Set up zoom; 19: panel prints through the menu and Joybot sheet |
| 2026-12-06 | 15, 33, 34 | ↩️ | b2d4545ed | 15: chip press-scale; 33: no Sprite sheet; 34: no slider end words |
| 2026-12-06 | 34 | ✅ corrected | b2d4545ed | My criterion was wrong: the pilot's Breeze row has no end words (al-perform.js breeze()); phone matches |
| 2026-12-06 | 8, 27, 28, 29, 42 | ✅ | 77f8beaf5 | 8 re-run with my exact steps: dot stays grey; Export leaves it grey |
| 2026-12-06 | 40 | ↩️ | 77f8beaf5 | Scene export is still a list |
| 2026-12-06 | 5 | ↩️ (more) | 77f8beaf5 | Scene picked from the strip shows the character, not the scene |
| 2026-12-06 | 5, 15, 19, 25, 33 | ✅ | 87ed33938 | Lane H and D3 fixes seen side by side on the Note 9 |
| 2026-12-06 | 43 | ✅ re-measured | 87ed33938 | p99 17 ms, 1.73% janky with the new frost |
| 2026-12-06 | 16, 21, 22, 23, 24 | ↩️ | 87ed33938 | Card details still short of the pilot; reasons on each row |
| 2026-12-06 | 16, 21, 22, 23 | ✅ | 43f96c921 | Lane J fixes seen side by side on the Note 9 |
| 2026-12-06 | 24 | ↩️ | 43f96c921 | Show the lids and the Eyes step still missing (the lead expected this) |
| 2026-12-06 | 36, 40 | ✅ | 92b06110a | Lane I fixes seen side by side on the Note 9; 36 also checked against the pilot in a scene |
| 2026-12-06 | 39 | ↩️ | 92b06110a | Scenes tile under the tabs; Character chip lit instead of green |
| 2026-12-06 | 12, 24 | ✅ | 14eab7508 | Lane K fixes seen side by side on the Note 9 |
| 2026-12-06 | 13 | ↩️ | 14eab7508 | Pin and label cover the other eye; zoom looser than the pilot (the lead expected this) |
| 2026-12-06 | 13, 39 | ✅ | 42ed622b8 | Lanes L and M seen side by side on the Note 9 |
| 2026-12-06 | 43 | ↩️ | 42ed622b8 | Final re-measure: character alone in Perform slows to 22 ms after ~15 s idle |
| 2026-12-06 | 43 | owed | 3271567a | Lane O/P fixes and the scene undo fix landed; Note 9 re-measure still owed |

---

# Appendix: original audit findings (2026-12-05)

**Why:** the owner tried Avatar Studio on his phone and said it "looks in no way, shape, or form done". The lanes had
self-graded about 168 of 197 points done. This audit does not use their grades: every verdict below comes from a
screenshot taken today, pilot and phone side by side.

**What was compared**
- **Pilot:** `tools/avatarlab/` served by `serve.mjs`, browser at 375 x 812 (phone size), character Topps.
- **Phone:** the Note 9, app build `c5048bb75` (cloud build of `joy-creator` from 12:17 today, installed 12:18). It is
  20 commits behind `joy-creator` head `4589d38e7`; the only Avatar code between them is two scene files
  (`SceneSheets.java`, `SceneUi.java`, 15 lines), so every finding below still applies to head unless it is about those
  two files (none is). Phone held under `tools/phone.ps1` lock 13:23 to 13:34, 30.3 to 31.0 °C, no throttling.
- **Pictures:** `tasks/screens/avatar-parity-20261205/`. `PAIR_*.jpg` = pilot left, phone right. `PILOT_*` and
  `PHONE_*` are the single shots. `REF_studio-house-look-note9.jpg` is Video Studio on the same phone, the look the
  room is meant to share. `PHONE_crash-body-map-body-tap.txt` is the crash.
- **Not checked:** tablet and landscape, face capture with the camera, the microphone, the Joybot chat, Update the art,
  Add pictures, a full export run, every Motion slider one by one. Phone feel was judged from screenshots, one
  frame-time reading, and the code (no screen recording).

### The honest recount

25 checks (screens, flows, and whole-room qualities like motion and icons):

| Verdict | Count | Checks |
|---|---|---|
| ✅ Same | 2 | Recording a take works; dragging is smooth (10 ms median frame, 1.5% janky) |
| 🟠 Worse look | 15 | Menu, top bar, hint line, stage, head card, arm card, eye card, Arrange, Motion, Perform, chair, Export, Layers, chips (no icons), set and character pickers |
| ⬜ Missing | 5 | Whole-character card and pins, scene "Add to the scene", Perform inside a scene without a character, Joybot in the room, any animation |
| 🔴 Broken | 3 | Lobby "Open" on a scene, tapping Body on the body map (crash), new scene arrives without the character |

**Truly at parity: 2 of 25 (8%).** Almost every pilot *feature* has a control somewhere on the phone: the head angle
pad works, moods, buttons, weather, walk settings, voice file, stances, colour sets, follows all exist. That is what
168/197 counted. But the 197 points ask "is the control there", not "does it sit, look and move like the pilot", and
on that test the room fails nearly everywhere. Counting a point as done only when it looks and works like the pilot on
the phone, I estimate **under a third of the 197** pass. To prove that row by row, the build session should re-grade
each PARITY.md row against a phone screenshot beside the pilot's, as this audit does.

### Ranked gaps, biggest visible first

Each: what the pilot does, what the phone does, the fix. Picture names are in `tasks/screens/avatar-parity-20261205/`.

#### 1. 🔴 Tapping Body on the body map crashes the app
- **Pilot:** Body opens the body card (Chest ring, Size, Hips, Ground pins).
- **Phone:** the screen goes black and the app restarts at the lobby (`PHONE_02b-setup-tap-body-CRASH.jpg`,
  `PHONE_crash-body-map-body-tap.txt`): `NullPointerException` at `PinsLayer.dots(PinsLayer.java:141)`.
  `pn` (pin names) is only filled when the part is a limb (line 100), but the elbow-flip arrow is added for any part
  with a `limb.b` record, and Topps' body has one.
- **Fix:** only add the flip arrow when `isLimb`, or fall back to "Flip elbow" when `pn` is null. Add a cards-test step
  that taps every body-map zone on Topps and fails on a crash.

#### 2. 🔴 The lobby's Avatar "Open" button opens Android's "Open with" app picker
- **Pilot:** n/a (no lobby), but the room must open what the card shows.
- **Phone:** with "New scene 1" as the last item, Open pops the system chooser listing other apps
  (`PHONE_00b-lobby-open-scene-BROKEN-open-with.jpg`). The "Last character" picture is a grey placeholder glyph, not
  the character (`PHONE_00-lobby-avatar-door.jpg`). "New" opened Topps, not a new character.
- **Fix:** route a scene item to `AvatarRoomActivity` with the scene id (explicit intent, not a view intent); show the
  scene's or character's real thumbnail on the door; make "New" start a new avatar (or rename it).

#### 3. ⬜ No motion anywhere: the room never animates
- **Pilot:** the path pill slides in and out (`crumbIn` 0.22 s / `crumbOut` 0.15 s), chips and ticks press-scale, the
  stage zooms onto the part in hand and dims the rest, the Joybot button glows when it has an idea, the menu button
  nudges. Motion stage zooms out to the whole figure on its ground line; Perform shrinks the panel.
- **Phone:** `grep` finds **zero** animators in `cc/joycreator/avatar/ui/` (no `ValueAnimator`, `animate()`,
  `ObjectAnimator`, transitions). `LOOK_PARITY.md` row 18 decided "none needed on a touch phone". Every change is a jump
  cut. This is a large part of "looks in no way done".
- **Fix:** reverse row 18. Port the crumb slide, a 150 to 220 ms eased stage zoom-to-part with the dim, press-scale
  from SheetKit on every chip, and tab-change crossfade. Keep it cheap (view properties only).

#### 4. 🟠 The menu is unreadable and has no pictures
- **Pilot:** a sheet titled Avatar Studio with Open / Save / Export icons, 96 x 124 picture cards (Create new avatar in
  the purple gradient, Topps with his picture, Joybot, Pip), a Create new scene card, then rows (`PAIR_01-menu.jpg`).
- **Phone:** a see-through drawer with nothing behind its words, so its text prints over the panel's text and sliders
  and cannot be read. Character cards are small text boxes with no pictures; "Topps" appears twice; no Create new
  scene; a long list of four "Create new avatar: ..." rows and "Classic Avatar Studio".
- **Fix:** keep the see-through drawer rule but give the text a readable ground: the drawer's own 55% panel fill
  (as Studio's drawers) or blur. Port the pilot's picture cards (`Thumbs` already makes part previews), dedupe
  characters, add Create new scene, fold the four create rows under the one Create card.

#### 5. 🟠 The top bar is missing the title and Joybot
- **Pilot:** menu, unsaved dot + character name, undo, redo, Export, Joybot (round purple button) (`PAIR_06-perform.jpg`).
- **Phone:** menu, undo, redo, a dot, Export. No name, no Joybot. Studio on the same phone has both
  (`REF_studio-house-look-note9.jpg`).
- **Fix:** use Studio's top bar: title centred (tap to rename), Joybot button on the right, as the "studio top bar only
  phone upright" ruling places it.

#### 6. 🟠 The stage looks unfinished: oversized character, no ground, no frame backdrop
- **Pilot:** faint grid, dashed ground line, character at a sensible size with round drag handles on hands and feet;
  in a scene the 16:9 frame sits on Joy Creator's doodle backdrop (`PAIR_12-scene-meadow.jpg`).
- **Phone:** flat black, no grid or ground line, Topps fills the whole stage and in Perform the scene/character strip
  covers his feet (`PAIR_06-perform.jpg`); the scene frame floats on plain black; no hand/foot handles.
- **Fix:** draw the grid and ground line; fit the figure with the pilot's margins in Motion and Perform; show the strip
  only when the director's chair is open (as the pilot) or reserve its height; put Studio's doodle backdrop behind the
  frame; draw the hand/foot rings in Motion and Perform.

#### 7. 🟠 The stage does not follow what you pick (no zoom, no dim, generic hint)
- **Pilot:** picking the head or an eye zooms onto it and dims everything else; the eyes get a rim
  (`PAIR_18-eye-setup.jpg`). The hint is a glass pill at the top: "**Eyes.** Set how far the pupils travel...".
- **Phone:** the whole character stays as it is whatever you pick; the hint is plain small text under the stage and
  says the same "Set up: pick a part, then its pins" for every part.
- **Fix:** zoom-and-dim on pick (with the motion in 3); move the hint into the top-left glass pill (LOOK_PARITY row 7,
  still open) and feed it the pilot's per-part lines from `al-cards.js`.

#### 8. 🔴 A new scene arrives empty; Perform in a scene is "comes next"
- **Pilot:** pick Meadow and the character you are on walks in with you; Perform works at once
  (`PAIR_12-scene-meadow.jpg`).
- **Phone:** Meadow opens with nobody in it; the panel says "Everyone stands as set up. Playing and recording inside a
  scene comes next." Only after Character "+" and picking Topps from a text list does Perform appear and record
  (`PHONE_12b-scene-with-topps-added.jpg`, `PHONE_08-recording-in-scene.jpg`).
- **Fix:** bring the open character into a new scene; remove the "comes next" text (Perform does work once someone is
  in); show "Add someone" as the one action when the scene is empty.

#### 9. ⬜ Scene Set up has no "Add to the scene"
- **Pilot:** Character / Object / Backdrop / Foreground buttons, a picture strip of sets, "In this scene" list, the
  scene's own card on the left with a picture (`PAIR_14-scene-setup.jpg`).
- **Phone:** only set name chips (no pictures), a "Meadow · Backdrop" row and Rename / Undo / Leave / Delete. The
  header still says "Topps".
- **Fix:** port the four Add buttons and the set picture strip; title the panel with the scene's name and director
  icon as the pilot does.

#### 10. ⬜ The whole-character Set up card is empty
- **Pilot:** at Topps level you get Body pins on the picture (Chest, Size, Hips, Ground) and the card's Your face,
  Which way it faces, Limbs, Its own turn drawings (`PAIR_02-character-setup.jpg`).
- **Phone:** no pins, and the card says only "Pick a part above, or tap it in the Layers list."
- **Fix:** show the body card at character level (the pilot treats the top level as the body). Depends on fix 1.

#### 11. 🟠 Perform's panel does not look like the pilot's
- **Pilot:** Perform turns the rail pink and hides the part header; record button is a big ring; take bar stays pinned
  while the controls scroll; chips carry icons (Mic, Voice file, Face, Joystick, moods); "Alive by itself" are lit
  chips; a "Use it" row with Export and Sprite sheet ends the panel (`PAIR_06-perform.jpg`, `PAIR_07-perform-lower.jpg`).
- **Phone:** cyan Perform pill, the "Topps / Parts / Layers" header stays, a bare pink dot to record, the take bar
  scrolls away, an extra "Blink" button, Joystick on by default taking a third of the width, no icons, "Alive by
  itself" as tick boxes, no Use it row.
- **Fix:** pink accent in Perform (from the global palette), hide the header, pin the take bar, ring record button,
  icons on every chip, Joystick off by default, Use it row.

#### 12. 🟠 No icons on chips anywhere
- **Pilot:** most chips and buttons carry a small line icon (Face pins, Reshape with pins, Back one, Copy this angle,
  Resting pose, Flip elbow, Guess pins again, Try this drawing, every mood).
- **Phone:** text only, except the lid chips which show a white rectangle as their "picture" (`PHONE_03-head-setup.jpg`).
- **Fix:** take the pilot's `al-icons.js` set (or Studio's matching icons) onto `RoomChip`; replace the white-box lid
  previews with a drawn lid icon.

#### 13. 🟠 Cards lead with the wrong things; the right tool is below the fold
- **Pilot:** each card starts with what that part is for: head = Its angles pad; arm = Its drawings strip with
  Resting pose / Flip elbow / Try this drawing; eye = Eyelids.
- **Phone:** every card starts with What is this? / Rename / Remove, then Colour sets, then the part's own tools;
  on the arm the second chip row still lists the head's parts (Left eye, Upper lid, Lower lid, Pupil)
  (`PAIR_17-arm-setup.jpg`). The head's pad has no diamonds between dots; slider label columns differ row to row.
- **Fix:** reorder sections to the pilot's order (part's own tools first; What is this / Rename / Remove at the
  bottom); the sub-part row must follow the part in hand; draw the pad's diamonds; one label column width per card.

#### 14. 🟠 The path / breadcrumb is plain chips
- **Pilot:** a slanted gradient pill for where you are ("Head", purple), the parent as a dim tab, a cyan body-map
  highlight of the zone (`PAIR_03-head-setup.jpg`).
- **Phone:** plain round chips "Topps", icon, "Head"; on the eye it showed "Left Profile" in the path though the head
  was frontal; the map's words ("Left arm") do not respond to a tap, only the thin lines do.
- **Fix:** port the slanted pill (Studio's slant rule) and its slide; make the map's labels tap targets of at least
  32 dp; check the path's angle folder entry.

#### 15. 🟠 Arrange's box and stance row
- **Pilot:** a drawn box with square corner handles, a round turn handle under it and a "Turns about" pin; the stance
  row with little character pictures sits on the stage (`PAIR_04-arrange.jpg`).
- **Phone:** four floating dots with no box (the top two are cut by the top bar), no turn handle; stances are stick
  figures in the card; Back one / Forward one / Very back / Very front have no icons.
- **Fix:** draw the box outline and turn handle, keep handles inside the stage, move the stance row onto the stage with
  character thumbnails.

#### 16. 🟠 Motion's stage aids are missing
- **Pilot:** the figure zooms out, standing on the ground line, with Back to Arrange and Hold this pose buttons and the
  stance row on the stage (`PAIR_05-motion.jpg`).
- **Phone:** the head's box from Set up stays drawn; none of those buttons on the stage.
- **Fix:** the Motion stage layout from the pilot; drop the selection box in Motion.

#### 17. 🟠 Director's chair, set and character pickers are text lists
- **Pilot:** chair chips with icons (Scene, Character, Shots), only the shown one lit; set picker with a picture per
  set (`PAIR_11-new-scene-sheet.jpg`).
- **Phone:** chips without icons, two lit at once, overlapping the frame's edge (`PAIR_09-chair-open.jpg`); "A new scene
  on which set?" and "Who comes in?" are plain text lists ("Topps" twice); scene and character cards in the strip are
  blank (no thumbnails).
- **Fix:** icons and single selection on the chair chips; picture cards for sets and characters (the pilot's set
  renders and `Thumbs`); dedupe characters.

#### 18. 🟠 Export uses tick boxes for a one-of-three choice
- **Pilot:** a three-way switch (Joy Creator file / One frame / Video), then What goes ticks (`PAIR_13-export.jpg`).
- **Phone:** the house dialog look is right (good), but Joy Creator file / One frame / Video are tick boxes that act
  as one choice, and "Send to Studio" is a fourth tick.
- **Fix:** a segmented switch for the three (the tick-box-for-on/off rule), ticks only for what goes.

#### 19. 🟠 Layers list is bare
- **Pilot:** fold arrows, a thumbnail for every group, a part tag (LEFT ARM, HEAD, BODY), dim rows for hidden layers
  (`PAIR_16-layers.jpg`).
- **Phone:** names and eyes; thumbnails only on single drawings; no tags, no fold arrows, tall rows.
- **Fix:** port the tags, fold arrows and group thumbnails; the pilot's row height.

#### 20. Smaller (each S)
- The unsaved dot turned on (cyan) when the Export sheet opened, with no edit made and undo still grey
  (`PHONE_13-export.jpg` vs `PHONE_16-layers.jpg`): check what marks the file changed.
- The eye's "Turns about" pin sits between the eyes over the face (`PHONE_18-eye-setup.jpg`); check the eye's pivot.
- "Flip elbow" shows as a pin label rather than the pilot's small round arrow.
- Mood chips have no eyelid icons. (A line here first said the weather slider lacked words at its ends; the pilot has none either. Corrected 12-06.)

### What is already right (keep it)
- The angle pad, moods, buttons, weather, stance switch, colour sets, follows and walk settings all work.
- Recording a take: red ring, timeline and lanes, play and undo; smooth.
- Export and other dialogs use the house dialog kit, with Joybot on them.
- Dragging the head pad: 10 ms median frame, 99th percentile 17 ms, 1.5% janky frames (399 frames).

### Order to build (suggested)
1. Fix 1 and 2 (crash, lobby open) and 8 (character walks into a new scene): broken things first.
2. Top bar, stage framing and the hint pill (5, 6, 7): the first thing he sees on every screen.
3. Menu (4) and motion (3).
4. Perform panel (11), icons (12), card order (13), path pill (14).
5. Scene Set up, Arrange, Motion, pickers, Export, Layers (9, 10, 15 to 19).

Each fix should land with a phone screenshot beside the pilot's, like the pairs here, not only an emulator check.
