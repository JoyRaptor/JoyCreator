# BOT-4: Joybot's new reach: everything a person can do, across the wings

**Milestone:** M1 (the parts the owner wants before launch) and after launch  Â·  **State:** ðŸ”¨  Â·  **Owner:** Joybot lane (Claude Opus 5.5, 11-13)  Â·  **Checked:** 2026-11-15 on `joy-creator` (BOT-A39: ideas 1,239, bench 65/65, flights 88, bridge 33, actions 43, prompt budget 50, item names 28; all pass)

**Next step (12-25, paused by the owner):** the rest of the reach list and P109 wait on `claude/hunt-land` (JoyBrush on `claude/joybot-hunt`, which also needs the yes of the `JoybotHands.kt` owner). Read runs 51809553251 (Studio), 51813641622 (TitleScreen, MusicScape), 51817091701 (P109), 51818267071 (Studio reach) and 51817843270 (JoyBrush); rebase, rerun `JoybotCaptureTest`, land what is green; then a phone run of the player's edited copies, MusicScape and P109; then the 12-25 asks: `TroubleE2E` line 333, and Joybot help for "JoyBrush for every day".

## Why it matters (for the user)
The goal is "anything you can do in Joy Creator, Joybot can do with you", in any wing, and whole jobs that
cross wings (a sprite sheet â†’ an animation â†’ placed in the video). Each line below is one thing a person can
do today that Joybot cannot.

## Done when
- [ ] Each line is built and phone-proven, or the owner parks it.

## Where it stands (verified 10-28)
Studio: broad typed actions (text look, transforms, looks, audio incl. ducking, organise, transitions,
captions, sources, project care, export card, motion, sprites on video). App: rooms, Library, Trash, new
project from a recording. VisLab: looks, knobs, layers, brand, files, floating visualiser, blend on
visualizers. JoyBrush (a94933ad7): drawings, describe, layers, frames, brush and colour, simple shapes.
SpriteLab: grid, names, animations, sequences.

## What is left (rough order: owner value first)
- **The whole list, 12-24:** every room's own buttons against his tools, what was built that day and what is left with points:
      [REACH_PER_ROOM_20261224](../joybot/REACH_PER_ROOM_20261224.md).
- [~] **Naming clips and layers** ("Cat 1", "Cat 2"): designed ([NAMING_DESIGN](../joybot/NAMING_DESIGN_20261014.md)).
      **Work items 1 and 3 built 11-04** (project lead authorised): optional additive `name` on `Clip`, `TextOverlayItem`
      (text and image layers), `SpriteOverlayItem`, `WaveformOverlayInstance`; saved/loaded by `ProjectStorage` (omitted
      when none, so old files load and re-save unchanged); copied by duplicate (`Clip(other)`, `copyWithNewId`) and kept
      by both split halves. Joybot: `rename_item` and `rename_clip` write `name` for every kind (audio/adjustment keep
      their label/name), resolve an id or a name, and answer "Which one?" listing id + start time when two share a name;
      `get_project_state` lists named layers and clip lines use the name. `displayName` (original file name) untouched.
      Proof: `tools/jvm-harness/run-itemname.sh` (ItemNameTest, 28/28), run-ideas 769/769. **Built, harness-tested, not
      compiled by Gradle, not tried on a phone.**
      **Left over (a Studio job, UI only):** drawer header rename + `Cat 1 Â· Image` title, long-press "Rename...", timeline
      labels (`LayerRowRenderer.labelFor`, name chip on the main strip, sprite default = sheet name, audio default = file
      name), hover labels, missing-file messages ("Cat 2 (IMG_0042.jpg) is missing"), clear-name path for Joybot
      (empty name = automatic label; the model setters already do it), no undo test on a phone.
- [x] **Take me there to Remote, Smart Detection and standalone Avatar** (audit SHELL-04, 11-13): `open_room` gains
      `remote` and `finder`; the chat's `route()` opens main-screen tabs 2 and 5 the way the lobby's floor words do
      (no `MainActivity` change); Avatar with no project opens standalone on the character library; help `remote_lan`
      and new `smart_detection` carry the route, the Remote tip too. IdeaEngineTest now checks that every route a
      tip, help topic or `open_room` names has a `case` in `route()` (911/911; removing the remote case fails it).
      **Device âœ… 11-13 19:20 (agent, the test tablet, the installed 13:58 build):** "where is smart detection" answers
      and its Take me there opens the Smart Detection screen ([answer](../joybot/evidence/help_smart_detection_tablet_20261113.png),
      [screen](../joybot/evidence/route_smart_detection_tablet_20261113.png)). That build still said "the lobby's Finder" and
      used the tab route. **Device âœ… 11-13 20:25 (agent, the test tablet, my build of `joy-creator` a6cdd3ea4):** the answer
      says "Detect in the lobby" and Take me there opens Smart Detection through the shell's door (the tab now reads
      Detect); the pack answer's Take me there opens the Library on Fonts and supplies
      ([1](../joybot/evidence/route_detect_door_tablet_20261113.png), [2](../joybot/evidence/route_supplies_tablet_20261113.png)).
- [~] **Capture** (11-13, audit BOT-A29; 12-04 Capture lane added the screen start through Android's prompt and the `camera_bubble` action; phone check owed): `recording` (app-wide family "capture"): status, start (back / front / dual),
      pause, resume, stop, each through a door the app already has (the shortcut's `RecordingStartActivity`, the
      service intents the Remote Studio page sends, `RecordingStopActivity`). The camera starts only on the person's
      own words asking to record (a model's guess or a computer on the bridge can't; `joybot/CaptureRules`); missing
      camera / microphone permission is reported, never worked round; dual can't pause. Ideas 1020/1020 (12 rule
      checks); bench `capture-not-asked` (the refusal is the rule's own, checked in its log), bench 63/63. **Not on a
      device** (a start really films). Left: screen recording, the webcam bubble; the floating visualiser already has
      `vislab_float`.
- [x] **JoyBrush, deeper** (12-09, Joybot lane, landed): `joybrush_undo`, `joybrush_guides` (symmetry, radial,
      kaleidoscope, grid, isometric, perspective, ruler, snap), `joybrush_paper`, `joybrush_select` (all / last n / inside a
      box / same colour or brush; move, scale, rotate, flip, recolour, rebrush, weight, duplicate, group, lock, delete with a
      yes), `joybrush_trace` (paint to editable lines), `joybrush_send_to_studio`; also `cut_out_picture` and vector shapes
      for `joybrush_draw` (P111: star, ngon, arc, SVG paths, `lines=true`). Each through the screen's own buttons; one Undo
      per request. Proof: cloud emulator `joybot_jb_hands` over the bridge in the real app (38/38, runs 48384129954,
      48396032277), JoyBrush unit tests 775/0, Joybot suites green. Owed: a real-phone look at recolour and trace (POINTS
      BOT4-i; the emulator's software GPU did not redraw the colour). Export a drawing or board by voice: not yet.
- [~] **Cross-wing jobs** (F6): sprite sheet → animation → placed in the video; a JoyBrush region → picture
      job → back as a layer; a VisLab look → a Studio visualizer.
      - [x] 12-09 **JoyBrush region → picture → back as a layer**: `joybrush_picture` saves the drawing or a region as a
            Library PNG the way Export draws it (lines as they look, paper optional); `cut_out_picture` works on it;
            `joybrush_place_picture` puts any Library picture back on a new layer through Select's own Paste (fitted,
            never enlarged, selected, one Undo). Unit tests `JoybotPasteTest`; cloud tests 782/0 + all Joybot suites
            (run 48418209149); the emulator chain region → picture → cut-out → back in JoyBrush is in
            `joybot_jb_hands.sh`. **Owed after the rush:** a real-phone look that the placed picture shows (BOT4-i).
      - [x] **Animation board → Studio / SpriteLab** (12-09): `joybrush_send_board` sends a JoyBrush animation board through the
            board export sheet's own hand-off (Studio gets a playing sprite, SpriteLab a sprite sheet). Emulator 68/0 (run
            48451353755) makes a 2-frame Walk and sends it.
      - [ ] VisLab look → Studio visualizer.
- [~] **Pictures**: placed reference images to picture models (canvas half: JoyBrush,
      [brief](../joybrush/briefs/PLACED_IMAGES_JOYBOT_20261014.md)); a free "design a picture" (HTML/SVG) with no
      paid model; picture jobs keep the revision they started from (M5).
      - [x] **Design a picture** (12-09): `design_picture` takes SVG the AI writes and draws it in the app (`joybot/SvgPicture`:
            shapes, paths, text, transforms; a gradient as its first colour; skipped parts named) into a see-through Library PNG,
            optional .svg beside it. Emulator 68/0 (run 48451353755).
      - [~] Placed reference images to picture models; picture jobs keep their starting revision. 12-10 built: the open drawing (or selection) goes as the reference, Put it in the drawing adds its own layer and never replaces strokes made meanwhile (JoybotHands.revision). PictureRefsTest 34, jb-hands emulator pass; live-model check owed.
      - [~] **Sprite clip as GIF** (BOT4-e, 12-09): `sprite_to_gif` (SpriteLab's encoder, now `SpriteClipGif`). Built; **owed after the rush:** a phone check.
      - [~] **Bake** (BOT4-e, 12-10): `bake_sprite_sheet` flattens a sheet into a NEW sheet through `SpriteBaker` (SpriteLab's
            own Bake: key see-through, alignment drawn in, hidden cells left out, animations carried; original untouched).
            Cloud emulator `sprite_bake_joybot.sh` 12/12 with sprite_to_gif on the baked sheet (run 48505581059); jb-android
            813/0. **Owed after the rush:** a phone check.
- [~] **SpriteLab, deeper**: pivots / auto-centre, background key and bake, dope sheet, viseme labels, export.
      - [x] **Cell tags** (audit AN-05, 11-13): `tag_sprite_cells` (add / set / remove, `joybot/CellTags` rules, the
            SpriteLab spelling); `describe_sprite_sheet` reads names and tags first. Bench fixture `studio-sprite` +
            `tasks/sprite.json` 3/3 (tag, untag keeping the name, out-of-range refused and not claimed). Not on a phone.
      - [x] **Pivot, background key, mouth shapes** (11-13, audit BOT-A31): `set_sprite_options` through the sheet's own
            setters; mouth shapes in the lip-sync's names (REST AA EE OO CLOSURE FRIC) plus everyday spellings
            (`joybot/SpriteOptions`); all checked before anything changes. Bench `sprite-options` and
            `sprite-options-bad-shape` (refused whole), bench 62/62; ideas 1008/1008. Not on a phone.
      - [x] **Auto-centre / feet** (11-14): `align_sprite_cells` measures each cell's drawing on the sheet's picture and
            sets its offset with SpriteLab's own arithmetic, now a pure class (`joybot/InkAlign`, 8 checks) the editor can
            reuse. It SETS the offset; SpriteLab's own button ADDS to it while measuring the untouched picture, so pressing
            it twice may move cells again (told to the animation lane on the BOARD, not changed: their file). Compiles;
            not run end to end (the bench can't decode pictures) and not on a device.
            Left of this row: dope sheet (background bake and GIF export built 12-10, above).
- [~] **Avatar**: pose matrix, mic lip-sync, the .avatar library (Avatar is hidden for launch).
      - Plan (BOT4-f, 12-10, tween-finish lane). The old .avatar studio (`faditor/avatar`, PoseMatrixView) is replaced by the
        Avatar room; its pose matrix is now the room's head turns, stances, buttons and face poses. New tools beside the six
        `AvatarActions` (all through `AvatarRoom` on the room's thread, the room's own write, one undo step per change):
        `avatar_characters` (read: built-ins and the person's own in the folder), `avatar_open` (open one by name, the
        current one saved first as the Menu does), `avatar_pose` (press a stance / button / face pose by name, or hold
        the head turned left/right/up/down), `avatar_mic` (mic lip-sync on/off in Motion or Perform; says whether Lip
        match is set up; never grants the microphone permission itself: the person taps Mic once). Proof: JVM test of the
        name matching + an emulator test driving each tool against Topps.
      - Built (12-10, uncommitted for the lead's review; not yet compiled by Gradle or run on an emulator): the four tools in
        `AvatarActions` through `AvatarRoom` and `AvatarRoomActivity.joybot*`; the words in a pure class
        (`perform/JoybotReach`, JVM `run-avatar-joybot-reach.sh` 33/33, in `run-studio-all.sh`); avatar_describe now names
        the poses. "Face poses" became the Moods row: the face mask's poses only follow the camera, there is no button to press.
        Opening, poses and the Mic make no undo step (tapping those buttons makes none either). Emulator
        `AvatarJoybotReachTest` (fault `reach`) feeds the mic a recorded speech-like sound through a test seam
        (`MicVisemeSource.useTestSource`); **owed:** the cloud run, and a real voice on his phone.
- [~] **Recipes with triggers** (11-14, audit BOT-A33): a recipe can be switched to **For new recordings** in My recipes
      (solid cyan when on; saved as `"offerForNewRecordings": true` in its own readable file). When a Studio project
      holds a recording that recipe hasn't been offered for, Joybot asks once: "This project has a new recording. Run
      your recipe â€¦ on it?" with Run it / Not this time. It never runs a recipe by itself (the owner's rule: an automatic
      guess keeps a way back). Proof: `run-joybot-bench.sh --recipes` 13/13 (the file, older files, the trigger);
      bench 63/63. Not seen on a device. Left: model routing per step (the other half of the audit row).
- [~] **Model routing per step** (cloud job 20, 12-03): `joybot/StepRouter` (15 checks) picks own model for plans/acting, a seeing one for `look`, the person's optional free cheap pick for wrap-up. Never dearer than the own pick. Left: a picker screen for the cheap pick; phone check.
- [x] **Model routing per step** (built by cloud job 20, phone check owed: `StepRouter`, `StepModelsDialog`, picker button "Models for each step"; `run-steprouter.sh`) (a cheap model for simple steps, a seeing one for `look`, a strong one for plans).
- [~] **Before/after thumbnails** on a result card (M6): idea-button results since cloud job 20; 12-09 (W1-P072) also a
      request the connected AI carried out (`ChatPane.addBeforeAfterPictures(Step)`). Built and compiled; needs a live
      model on a phone to see.
- [x] **A Library-wide B-roll index** (built by cloud job 20 run 47170127978, phone check owed) (tag every asset once, cached) (M8).
- [ ] After launch: video generation; semantic cells; lecture mode (see ROADMAP "After launch").

## Specs, handoffs and evidence
- [Feature gaps](../joybot/FEATURE_GAPS_20261015.md) (F6, F7, F9, M2, M5, M6, M8 and the wing tables),
  [wings inventory](../joybot/WINGS_INVENTORY_20261014.md), [action family brief](../joybot/ACTION_FAMILY_BRIEF_20261015.md)
  (how to add a family: one file + one line).

## Files and traps
- New families: one file in `ai/actions/` + one `add(...)` line; app-wide ones in `AppActions.build()`.
  One request = one undo (use `AIChatState.liveWriteRequest` as the group). Deletes ask first and take only the
  person's own yes (`PersonSaid`). Wing code belongs to its lead: agree the hook first.

## 2026-11-24 (Sonnet lane, queue row 24): naming layers, the part a PC can finish
- **Done and tested:** a timeline bar now shows an item's own name: text and image layers, sprite layers and visualiser layers (`LayerRowRenderer.labelFor` through the new pure `model/ItemLabel`; `run-itemname.sh` 33 checks, which need `media3.patched.path` in `local.properties` to compile on a PC). Without a name the bar says what it always said (the text, IMG, the sprite count, VIZ). Not seen on a phone.
- **Still left, all of it screen work that wants a phone:** the drawer header rename and its `Cat 1 Â· Image` title, a long-press "Rename...", a name chip on the main strip, a sprite's default name from its sheet, an audio clip's default from its file name, hover labels on the rename control, and "Cat 2 (IMG_0042.jpg) is missing" in the missing-file messages.

## 12-04: naming layers and Add image (side session, Studio unbuilt asks)
- Rename now opens from the picture, video layer, sound, effect layer and main clip drawers; a named video layer shows
  its name; a lost sound is listed by its name. Left: unnamed sprite bar (use the sheet's name), audio file-name
  fallback, a name chip on the main strip, long-press "Rename", image layers in the relink lists
  (`ProjectIntegrity`), "Clip n" in the Joybot care report.
- One "Add image" row: Generate (opens Joybot with the sentence started), Paste, Files (`AddImageSheet`). Several
  shared files undo in one press (`undo/OneStepInsert`). Left: "Start a project" from shared pictures or sound (it
  treats everything as video).
- **Phone check owed:** rename in each drawer, Paste, Generate with a connected AI, sharing two files in.
- **12-10 (Joybot lane) checked against the code:** the 12-04 "Left" items are built: sprite bar = sheet name (`ItemLabel.spriteAuto`), sound = its file name (`audioFileName`), name chip on the main strip (`NameChip`, b5ab52949), picture layers named in the relink list (`ProjectIntegrity` via `ItemLabel.where`), care report uses names (`ProjectCareActions`). **Long-press "Rename…" is not built, on purpose:** holding a timeline bar picks it up to move it and bars have no long-press menu, so a hold-to-rename would take over a gesture he already uses; rename opens from every drawer header. POINTS BOT4-g 2 -> 1 (phone look).
- [x] 2026-12-11 BOT4-c: a VisLab look on a Studio visualizer seen on the Note 9 (queue bot2e-proof-note9, vislab_5_landed.png); Joybot's vislabLook and Send to Studio both go through `setVisLook`.
- [x] 2026-12-17 Note 9 through the bridge (queue 1101/1109): **BOT4-i** radial 8 guide, Flat Paint traced into 2 editable
  lines, recolour #E0115F, all seen (tracing a region that is already lines answers "Those lines could not be added", a
  wording for jb-tools); **BOT4-e** bake_sprite_sheet + sprite_to_gif (4-frame GIF in the Joy Creator folder, the test GIF
  removed after); **BOT4-g** rename_item + the drawer's Rename and the strip chip; **BOT4-a** Capture status "Not recording."
  from the recorder (queue 1110). Left on BOT4-a: the recipes row and its "For new recordings" chip.
- **12-22 BOT4-a closed on the cloud emulator** (run 51044718360, `bot4a_recipes_row`): with one recipe file in place, the Studio's Joybot shows the My recipes chip; the card lists "Emu tidy, 1 step, works offline" with Run / For new recordings / Delete; For new recordings turns solid cyan and the file gets `"offerForNewRecordings": true`.
- W1-P072: the before/after strip shows only for a change to the clips' run (`BeforeAfter.plan`); the 12-17 live fade got no
  strip by design. A live trim is queued (1112).

## 12-24: Studio's effect cards and sound tools (R-ST1, R-ST2), and "undo that" asks first
- [x] R-ST1 `EffectActions` (`list_effects`, `add_effect`, `change_effect`, `remove_effect`), found by `FxThing`.
- [x] R-ST2 `SoundToolActions` (`fix_audio`, `set_sound_group`, `crossfade_sounds`, `mark_beats`, `align_sounds`, `remove_silence`
  on a sound) and channels in `set_audio_mix`. `SoundEars` listens outside the save: the action then runs again on the
  project as it is by then, so what the person did meanwhile stays.
- [x] His Undo: a request of two or more steps no longer counts as "the person worked on it", and work the person did
  while one of his steps ran is no longer taken along.
- [x] "Undo that" over the person's own change names it and asks (`UndoAsk`, `WhoseStep`), in Studio, MusicScape, TitleScreen,
  Avatar Studio, Story Board and the player. The player's jump lands on the moment he names.
- Tests: `run-joybot-bench.sh --effects`, `run-joybot-undoask.sh`; on the emulator `JoybotUndoRoomsTest`, `JoybotPlayerTest`,
  `JoybotSoundToolsTest`. Not heard by a person, and not tried with a live AI. The clean-up itself runs only on a phone's processor: it passed on the Note 9 (`1507-jb-ears-note9`, 12-24).
- **Points, a proposal for the project lead** (nothing is in the ship countdown): 95 were found, these two were 10, **85 are
  left**; room by room in [REACH_PER_ROOM](../joybot/REACH_PER_ROOM_20261224.md).
- [x] Seen on the way, mended the same day:
  - **Align** moved the sound the wrong way: one sum for the button and for Joybot (`waveform/LineUp`), a lane of its own when
    the two overlap, one Undo; a start before the film is refused in words.
  - **The cross-fade pill** is heard, in the preview and in the film, from one curve that also draws the shading (`SoundHandOver`).
    It moves with the edit (12-25, `FadesAlong`): a cut, a seam's +, a trimmed film clip, and Undo and Redo of them, take the
    pill along like any layer. Over film it goes with a cut only when both its sounds were cut; else it stays, and the line offers the other answer.
  - **Beat marks** are saved with the project; older projects open as before. Find beats and Clear beats are one Undo each.
  - **Keys of a sound effect on a film clip** are set on the clip's own clock (`SoundClock`). Keys saved at the wrong time by
    an earlier version are not moved: they can't be told from a trimmed clip's.
  - **The Story Board has a Redo** (`StoryBoardSteps`), offered after an Undo, and `storyboard_undo redo`. It is let go when
    something else was put on the board meanwhile.
  - Tests: `run-align.sh`, `run-xfade.sh`, `run-audioid.sh`, the bench's `--effects`, `tools/joyfolder-tests`; on the emulator
    `StudioSoundHeardTest` (two tones under a pill, measured in the preview and in the exported sound; the Align and Find beats
    buttons) and `JoybotUndoRoomsTest`. Not heard by a person yet.
- [x] **JoyBrush's steps have names in "undo that"** (`StepWords`, `JbCanvasView.nextStepWords`, `JoybotHands.nextStep`): "painting on Sky",
  "new layer Hair", "a change to the guides". His own go at once, the person's are named and asked about. Once he has set guides or
  traced paint, which the drawing's history does not mark as his, an older step is named with "I can't be sure it's mine".
  Several presses at once are asked about without a name. Tests: `StepWordsTest`, `run-joybot-undoask.sh`, `JoybotUndoRoomsTest`
  (`joyBrush`, emulator). Not tried on a phone or by a person.

## 12-25: the rest of the reach list, and whole productions
- [x] Studio R-ST3 to R-ST10, Avatar Studio, MusicScape, TitleScreen, Sprite Lab, Capture, Library and player:
  what he can do now and which test shows it is in [REACH_PER_ROOM](../joybot/REACH_PER_ROOM_20261224.md).
- [x] Changes outside a project have an Undo that names them (`his/AppUndo`): a card under his reply, pressed once; when the person
  changed the thing since, it stays as it is and he says so. Any new tool can use it: `AppUndo.did(noun, now, back)`.
- [x] P109 `Production`: one yes for the whole plan, one part in each room, Stop, Carry on.
- [x] The 12-24 sound fixes on the Note 9 with its volume at 0 (`1530-joybot-sound-note9`, `1531-joybot-sound-step-note9`): Align,
  cross-fade in the preview and the film, beat marks after reopening, effect keys on a clip that starts late. Align was one
  step off on the phone and was mended. Measured from the app's own mix, not heard by a person.
- [ ] JoyBrush R-JB1 to R-JB8 (21 points): written, waiting for its test and for the owner of `JoybotHands.kt`.
- Not tried with a live AI. Nothing here is ticked in the ship countdown; that is the project lead's.
- Found on the way, not mended: Studio's pan does nothing on a mono sound; Joybot's export card skips drawing slides ahead as the editor's
  own Export does; "waveform not cached yet, try again" never ends when the timeline is zoomed far out; the Filter sheet's "copy to
  all" has no Undo; placing shapes in a JoyBrush drawing cropped at the left or top ignores the crop.

## 12-25: a mouth sheet to a talking mouth (P113), and rigging by talking (P112)
- [x] P113 `avatar_mouth_sheet` (a picture given in the chat, on the character in hand) and `avatar_mouth_sound` ("mouth 7 is M"); the same door as
  a button, Mouth sheet, on the mouth or the head in Set up.
- [x] P112 `avatar_pins`, `avatar_pin_follow`, `avatar_pin_add`, `avatar_pin_name`, `avatar_rig_part`. One undo step each, undone by name. Words nobody
  knows are refused in words and leave no step.
- [x] New in the solver: a shape can follow "time, to and fro" (`rock`). The camera reads the shoulders when only a pin follows them.
- Tests: `run-avatar-mouthsheet.sh`, `run-avatar-pintalk.sh`; on the emulator `JoybotMouthSheetTest`, `JoybotRigTest`, both with a scripted AI
  over real HTTP (`ScriptedAi`). Not tried with a live AI, on a phone, or with a real camera. New help topics are in English only.
