# BOT-7: Joybot in the lobby is your guide; colours say where things will happen

**Milestone:** M1/M2 (launch polish)  ·  **State:** 🟡 built 11-15, agent-checked on the Note 9 (first pass)  ·  **Owner:** Joybot brain lane  ·  **Checked:** 2026-11-15

## Why it matters
The owner, 11-15, after trying Joybot in the lobby. He tapped "make a transition", and Joybot said "I made a
transition" in a Studio project the owner had never opened, so he didn't know where. Asked for "a new blank Studio
project, 3:1", Joybot said "doing it", then "I can't make a new blank project folder with a 3.1 aspect ratio here", and
nothing changed. In the lobby, Joybot should be **your wizard, butler, custodian, co-pilot and tour guide**. Only once
you are working in a project does he start asking about that project. Most of this works **offline**: it is wizards, and
a connected AI only makes it more flexible.

## Done when
- [ ] **Never "doing it" then "I can't".** Joybot checks he can do a thing before he says he will. When he can't, he
      says so once, plainly, with the nervous animation (BOT-5), and offers the nearest thing he can do.
- [ ] **Lobby actions don't act in a project you can't see.** Asked for a project action in the lobby ("make a
      transition"), he asks first: "Make transitions in the last project you had open? Want to look at them with me?" The
      answer opens it, or he does nothing.
- [ ] **First buttons when Joybot opens in the lobby:** Create something · Help · Show me around · What can I do. No
      typing needed to start.
- [ ] **The create tree.** "Create something" (or "I want to make something") shows icon bubbles, one per kind of thing,
      **ordered by what this person makes most** (usage counts kept on the phone). Each kind asks only what it needs, as
      buttons with common choices plus "type your own", then lands in the right room already set up:

  | Bubble (icon from ICON-1) | Asks | Lands in |
  |---|---|---|
  | Drawing / painting (easel or brush and palette) | aspect ratio (common ones offered) | JoyBrush, an image board placed and locked to that ratio |
  | Drawing in 1, 2 or 3-point perspective | which, aspect ratio | JoyBrush with that perspective guide on |
  | Hand animation (a film frame with sprockets and a running man) | aspect ratio, frames per second | JoyBrush with an animation board at that rate |
  | Tile | tile size or ratio | JoyBrush with a tile board, tiling on |
  | Sprite (make one) | grid (cells, size) | JoyBrush with a sprite board and that grid |
  | Sprite (load and edit one) | which file | SpriteLab with it open |
  | Video (film camera) | aspect ratio | Studio, a new project at that ratio (3:1 included) |
  | Audio project (music notes, clearly not VisLab) | none | Studio, a new audio project |
  | Music visuals (VisLab's own icon, e.g. a note whose head is an eye) | none | VisLab |
  | Titles (the "A with a sparkle" TextLab icon) | none | TextLab |
  | Character / avatar (Vitruvian-style figure) | none | Avatar Studio or the character animator |
  | Find and tidy (a folder with a magnifying glass punched out) | what to find or do | Library: finds projects, exports and recent work; tidies, consolidates, exports |

- [ ] **Show me around** is a real tour of the rooms; **What can I do** lists what he can do here, as buttons.
- [ ] **Room colours carry intention.** The colour of a message or button shows *where* it will happen:
  - In the lobby, Joybot's default is his own colours. Opened inside a room, the default is that room's colours (Studio's
    greens in Studio).
  - When he talks about something in another room, or plans to do it there, that message takes that room's colours,
    even before you go there. "Take me there" wears the destination room's colour. Create-tree bubbles each wear their
    room's colours as a gradient.
  - When a message offers two rooms ("send it to Studio or TextLab?"), it keeps the current room's colour; an offer
    naming one room ("send this to Studio?") wears that room's colour.
  - The send arrow: Joybot's colours in the lobby, the room's colours inside a room (owner open to this; show both on
    the design page).
- [ ] Every part checked on the Note 9 offline, then with a connected AI if the PC has a key.

## Rules that apply
- Joybot's motion and acting: [principles and toolkit](../joybot/JOYBOT_ANIMATION_PRINCIPLES.md) (11-20).
- Phone-first; one-handed; buttons before typing. Hover labels on every button. Joybot always animates (BOT-5).
- Icons come from ICON-1 (the same icon in JoyBrush's Tools and in Joybot's create tree).
- JoyBrush board presets go through a launch intent the JoyBrush screens lane provides; don't edit JoyBrush internals.
- The chat's layout, bubble drawable and actor belong to the joybot-sprites lane: agree any change to them with it.

## Added by the orchestrator, 11-15 (owner)
- [x] **Talk to him and he does it** ("go to sleep", "hop", "backflip", "beg", "roll over", "shake"): typed, offline, is the
      sprites lane's (`JoybotDirector.trickFor` in sendMessage). 11-18: with an AI, "anything close" ("show me a trick",
      "do a little dance") reaches the `do_trick` tool (`actions/JoybotActions`): the model names a trick, he does it once
      the reply is on screen (stopped runs drop it, a room change wins). Only trick words send the tool (router family
      `joybot`; "flip the clip", "shake the camera less" don't). Proof: `run-actions.sh` (do_trick 8, incl. the list
      matching `JoybotDirector.TRICKS`), `run-ideas.sh` 1,263. Not yet seen on a device with a model connected.
      11-18, offline: the typed phrasings ("go to sleep", "hop on one foot", "do a backflip", "beg", "roll over",
      "shake", "time for bed") are answered before any AI, now from plain `ui/lobby/TrickWords` so `run-ideas.sh` checks 25
      of them, real requests included ("flip the clip", "roll the credits" stay requests); jokes were already offline
      (`JokeBook`). Fold check with no AI owed: only the owner's Note 20 was attached 11-18.
- [x] **Jokes, offline:** 66 (`joybot/JokeBook`), none back until most have had a turn. The owner judges the wit.
- **First run v1 and the spotlight tour engine: the owner's own job** (owner 11-15, via the orchestrator: he makes the
  intro, welcome and getting-started himself with his own footage). Built briefly 11-15 and removed before landing. The
  create tree is offered whenever Joybot opens in the lobby, not as a first-run step.

## Where it stands (11-15, BOT-7 lane, branch `claude/joybot-brain-20261115-43c4fd`)
Built, all offline; tests: IdeaEngineTest 1,189 pass (new: honesty in every room, shapes, the tree, lobby guide, jokes,
colours); joybot bench 65/65 incl. `host-lobby-transition` (asks, changes nothing) and `host-lobby-new-project`.
- Honesty: `joybot/Preflight` runs before every tool, in the agent (`JoybotAgent.runTool`); no "On it…" for a call that
  won't run; "Doing it…" gone. Held calls end the request with one sentence + buttons (`ChatAssistantActivity.showHeld`).
- 3:1: `new_studio_project(shape)` (`actions/CreateActions`), any shape, with a built-in title card so it can reopen;
  fixed `SlideFiles.dimensionsFor` drawing custom canvases 9:16.
- Lobby scope: the chat opened from the lobby treats its project as "last project" only; `CarriedAsk` offers the request
  once in the project.
- Buttons + tree: `LobbyGuide`, `CreateTree` (+ `CreateBubbles`, `CreateUsage`, `CreateLanding` → `JoyBrushLaunch`).
- Colours: `RoomColours` (pure) + `RoomTint` (views). Split agreed with the sprites lane: they own the drawables and layout;
  the send arrow is tinted from initViews (`RoomTint.send`), at their request. Joybot's own = his orb pair: owner to OK.
- **Note 9, 11-15 17:06 (agent, build ec88011f0, AI connected):** lobby buttons and colours, create bubbles, the owner's
  "new blank studio project 3.1" → "Untitled 3:1" opened in the Studio, "make a transition" in the lobby (honest, nothing
  changed), Hand animation → 16:9 → 12 → JoyBrush with a 16:9 Animation board, a joke, Show me around. Shots and notes:
  [tasks/screens/bot7-20261115](../screens/bot7-20261115/README.md). Found and fixed after it (bacc368ed, not yet re-seen
  on a device): the new project's first open had no picture (now the card is drawn first), the model's own "open your
  last one?" got no button, restored messages lost their room colour, the lobby's best button was Studio green.
- **Note 9 re-check, 11-15 18:18 (build bacc368ed):** ✅ "new blank studio project 3 by 1" → "Untitled 3:1 2" opens
  with its 3:1 picture at once and the title card plays; ✅ the lobby's best button in Joybot's purple; ✅ colours kept
  after closing and reopening the chat; ✅ bubbles in this person's order (Video, made twice, first). The free model
  then answered "make a transition" with "Which cut?" (honest, nothing changed, but about a project nobody could see):
  since 09d3b60b8 the lobby asks "in the last project you had open?" BEFORE any AI reads such a request.
- **Test Fold, 11-15 19:54 (build 09d3b60b8, no AI):** ✅ "make a transition" in the lobby asks at once about
  "Untitled 2" with Open it / Not now; ✅ Open it opens it and Joybot there offers "Shall I do it here now?".
- Not checked: the image / tile / sprite / perspective landings and sprite-edit / find on a device;
  Joybot's own colours (his orb's purple) await the owner's OK.
- **ICON-1 pictures, 12-04:** the create tree's bubbles show ICON-1's drawables (placeholder font glyphs gone;
  perspective uses the 2-point icon) and every "Take me there" (tips, help cards, the tour) leads with the room's icon
  (`joybot/IconViews`, `RoomIcons`; Setup, Remote, Detect, Space and Recently deleted have none drawn yet, so no icon).
  Harness: every bubble and tour stop has a real studiokit drawable that IconViews names (IdeaEngineTest 1,606).
  Not seen on a device yet.


## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): tricks and icons pass
- ✅ Typed in the lobby (an AI connected; answered at once by the app): "do a backflip", "go to sleep", "beg",
  "roll over", "shake", "hop": each got its line and he performed (`31_`, `32_` in `tasks/screens/phone-sweep-20261205/`;
  the motion was checked by frames only for the backflip, and it is small, in his corner).
- ✅ "Create something": the bubbles wear ICON-1 pictures and room colours (`33_`); "Take me there" wears the Studio picture (`30_`).
- ✅ Tile > 256 px lands in JoyBrush on a new tile board (`34_`). Closes the "landing not yet seen" row for Tile.
- Not tried: "show me a trick" through the model, Video/Titles/Sprite (edit one) landings.

## 11-27 create-tree landings on the cloud emulator (website lane; no AI key, Android 1080x2220 at the Note 9's density)
Script `tools/cloud/emulator/scripts/bot7_create_tree.sh`; runs 46051722601 and 46052578268 on `ec8c6e153`; shots in `tasks/screens/emulator-20261127/`. Each bubble answered by tapping the offered button, then the room reached was looked at.
| Bubble | Result | Evidence |
|---|---|---|
| Drawing or painting (1:1) | ✅ PASS | JoyBrush opens with an image board 756 x 756, locked (`bot7_drawing_lands.jpg`) |
| Drawing in perspective (1-point, 16:9) | ✅ PASS | JoyBrush with the 1-point guide on and a locked 756 x 425 board (`bot7_perspective_lands.jpg`). Note: the guide's vanishing point sits on the board's top edge |
| Sprite, make one (4 x 4) | ✅ PASS | JoyBrush with a sprite board 256 x 256, grid 4 x 4, cell 64 x 64, locked (`bot7_sprite_lands.jpg`) |
| Find and tidy ("recent") | ✅ PASS | Library opens with the three drawings just made, newest first (`bot7_find_lands_library.jpg`) |
| Tile | ⏳ asks "How big should the tile be?" with 256 / 512 / 1024 px, Type your own, Never mind (`bot7_tile_asks_size.jpg`); the script answered with a wrong word, so the landing itself is not yet seen. Script fixed to answer "256 px"; re-run owed |
| Hand animation, Video, Audio, Music visuals, Titles, Character, Sprite load-and-edit | not run yet (the sprite load needs a sprite file on the emulator) |
Joybot also answered "I want to make something" with the bubbles in the person's own order, and the "Opening JoyBrush with a square board." line shows before the room opens. Pen, paint and camera checks are not part of this: the phone lane's.
- **11-27 second emulator batch (run 46062765741, script on `joy-creator` 6952db5db):**
  | Bubble | Result | Evidence |
  |---|---|---|
  | Tile (256 px) | ✅ PASS | JoyBrush with a square tile board, tiling toggle lit, locked (`tasks/screens/emulator-20261127/bot7_tile_lands.jpg`) |
  | Hand animation (16:9, 12 fps) | ✅ PASS | JoyBrush Animation board 756 x 425, one frame on the strip, "When it ends: Loop / Ping-pong / Hold / Blank" (`bot7_handanimation_lands.jpg`) |
  | Music visuals | ✅ PASS | VisLab opens and plays "Sound City" on the demo song (`bot7_musicvisuals_lands.jpg`) |
  | Video, Titles | ⏳ not seen: the script's sideways swipes never reached these bubbles | script to fix |
  | Character | ⏳ not valid: the app was still on the Library when the script tapped it (shot `12_Character_asks`); needs a clean start | script to fix |
  Not yet run: Audio project, Sprite load-and-edit (needs a sprite file on the emulator). Lesson for the scripts: the emulator uses `tools/cloud/emulator/scripts` from `joy-creator`, not from the built branch, and a reused APK run does not change that.
- **11-27 third emulator batch (run 46068634845, each bubble from a clean start):**
  | Bubble | Result | Evidence |
  |---|---|---|
  | Titles | ✅ PASS | TextLab opens on "Dark Steel" with a TITAN preview (`bot7_titles_lands_textlab.jpg`) |
  | Character | ✅ PASS | Avatar Studio's library opens ("+ New avatar from image...") (`bot7_character_lands_avatar.jpg`) |
  | Video (16:9) | 🟡 partial | Joybot says "Making a new 16:9 (wide) Studio project." (`bot7_video_message.jpg`); the shot was taken 6 s later with the chat still up, so the Studio room itself is not seen: re-run with a longer wait |
  | Audio project | ⏳ bubble not found by that name; the real label needs reading from the bubble row |
  So of the twelve bubbles: Drawing, Perspective, Hand animation, Tile, Sprite, Find, Music visuals, Titles, Character pass; Video half-seen; Audio and Sprite load-and-edit not run.
- **11-27 fourth emulator batch (run 46074346372):** ✅ **Video (16:9)** lands in Studio, a new project "Untitled 16:9" with the 16:9 chip in the clip bar and one 3 s clip (`bot7_video_lands_studio.jpg`; "Opening project..." still showing: the first Studio launch on a fresh emulator install is slow because the app's big screen is verified first, so the script now waits for the room). ✅ **Audio project** lands in Studio, "Untitled audio", with the Add Asset sheet open (`bot7_audio_lands_studio.jpg`). **Result: 11 of the 12 bubbles pass** (Drawing, Perspective, Hand animation, Tile, Sprite, Find, Music visuals, Titles, Character, Video, Audio); only **Sprite: load and edit one** is not run (it needs a sprite file on the emulator).
- **11-28 twelfth bubble, "Sprite (edit one)": NOT REACHED on the emulator, stopped after the rule of two runs (runs 46170647521, 46171951892 [emulator's own system process died, an infrastructure fault], 46173116656, 46174756637).** The test sheet (`TestSheet.4x4.sprite.png`) was put in the chosen folder; every run was derailed after the folder step: a full-screen "What's New" page comes up (button "Got it") and the app then reopens on the Settings search, so the script's typing landed in the search box and the Joybot bubble row was never reached. Not an app fault that I can show; it needs the real first-run order after `choose_folder` (What's New, then the lobby) mapped by hand once, or a run with a folder pre-set. Row stays ⏳. BOT-7: 11 of 12 bubbles pass (see above).
- **11-28 diagnostic of the first-run path after the folder step (run 46177249622, `diag_after_folder.sh`, no taps after the folder step, a shot every 2 s for 30 s): the app does NOT go to the Settings search by itself.** Activity starts from the log: `SplashActivity` → `MainActivity` → `OnboardingActivity` → (after "Start creating") `MainActivity` with a cleared task → `JoyFolderSetupActivity` (the folder step). After the folder is chosen and "Start creating" is tapped, the lobby (Studio hero, Library, Recording / Project / Character / Import, bottom tabs) is shown and **stays there for all 30 s** (15 shots identical). No What's New page and no Settings screen appeared on this path. **So the derailment in the Sprite runs was caused by the script:** it force-stopped and relaunched the app (the What's New page is shown once on the next cold start after the first run, by design) and then typed into a field that took the focus (the Settings search). Recorded and stopped as agreed; not an app bug. The Sprite (edit one) bubble still needs a script that does not restart the app after the folder step.
- **12-22 twelfth bubble passes** (run 51044260919, `bot7_sprite_edit`, no restart after setup): Library lists the sprite_fx sheet "Stars"; Create something -> Sprite (edit one) asks "Which sheet?"; Stars opens `SpriteSheetEditorActivity` with the 4x4 sheet loaded (`03_lands.png`). **12 of 12 bubbles.** Left on BOT7-b: the model-picked trick and connected-AI checks (live OpenRouter key).
