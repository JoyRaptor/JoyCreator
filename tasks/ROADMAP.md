# Joy Creator roadmap: the source of truth

> **Launch month (owner, 2026-11-14):** on the Play Store, with a website and a sizzle video, by mid-December.
> Until launch, [LAUNCH_MONTH_20261114.md](LAUNCH_MONTH_20261114.md) outranks the milestone order below: finish and
> fix only, no new big features, at most four or five lanes at once. The closed-test build must be on Play by 11-21.

**Point any agent at this one file.** It is enough to start work.

Reading order (progressive disclosure, stop as soon as you have what you need):

1. **This page**: the goal, the milestones, every job in one line, and what is waiting on the owner.
2. **Your job card** in [`tasks/jobs/`](jobs/): what "done" means, what is left, the specs and handoffs behind it.
3. **The specs and handoffs** the card links to: the detail.
4. **Every future plan, owner ruling and idea** lives in [`FUTURE_PLANS.md`](FUTURE_PLANS.md) (nothing is ever deleted;
   a plan that becomes a job points at its card). Check it before you propose to cut or skip anything.

Before you edit anything, read [`tasks/AGENT_START.md`](AGENT_START.md) (how to work here without
breaking other sessions) and check [`tasks/BOARD.md`](BOARD.md) (who is working on what right now).

| Wing | Its own source of truth | This roadmap holds |
|---|---|---|
| JoyBrush (paint and animate) | [`tasks/joybrush/ROADMAP.md`](joybrush/ROADMAP.md), run by the JoyBrush lead | one summary row, plus the jobs that cross into other wings |
| VisLab (music visualiser) | [`tasks/VISLAB_ROADMAP.md`](VISLAB_ROADMAP.md) | one summary row, plus the cross-wing jobs |
| Everything else: Studio, Joybot, Library and files, SpriteLab, puppets, Capture, the lobby, launch | **this page** | every job |

What exists, and how well proven, lives in [`tasks/STATE.md`](STATE.md). Joybot's in-app help and every
advertised feature are built from STATE, so **a feature missing from STATE is a feature users never find.**

**Rows checked 2026-11-13** by the launch-and-truth lane against the code and `git log` since 11-04 (STU-4, STU-6, UI-1, SAFE-1, ATLAS-SOLID, TEXT-1, FILE-1, HYG-5; rows others edit today got a date-checked note only). Rows not listed are still as old as their Checked date. **Last reconciled:** 2026-10-27 by the project lead (rows for FREE-1, DOOR-2, STU-2, STU-3, BOT-2, BOT-3, BOT-4 and HYG-5 re-checked 2026-11-04 by a Claude Sonnet 5.5 session) (Claude, session "JOY CREATOR SUPREME ORCHESTRATOR"),
against `origin/joy-creator` at `8d2c40e3a`, every Claude Code session on this machine (all accounts) and
the Codex sessions. Rows say when they were last checked. **A row checked more than 7 days ago is
suspect:** re-verify it against the code before you rely on it.

---

## The goal

Joy Creator is a complete creative studio on a phone, not a screen recorder: draw and paint
(JoyBrush), edit video (Studio), make music visuals (VisLab), build and puppet characters (SpriteLab,
Avatar), record (Capture), with Joybot as the helper who knows all of it.

- **Easy enough that iPhone fans like it.** One-handed, phone-first, every feature findable.
- **Free forever.** No ads, no subscription, no watermark, no export paywall. AI is bring-your-own-key at zero margin.
- **Free of FadCam.** Every FadCam-derived part is rebuilt or replaced, so Joy Creator stands on its own,
  legally and in how it feels.

## The milestones: how we chew this

The owner's order: finish and polish every wing, wire them together, then rebuild the front door,
then show it off. M3 runs alongside everything.

| | Milestone | Done when | State |
|---|---|---|---|
| **M0** | **Safe ground** | No unsaved work anywhere; one main line (`joy-creator`) holds everything; the clutter is archived; STATE.md is true | 🔨 started 10-27 |
| **M1** | **Every wing finished and polished** | Each wing's open list is empty or explicitly parked; every feature is phone-proven and has its STATE row | 🔨 wings at different stages: Studio strong, VisLab close, JoyBrush behind |
| **M2** | **One front door** | A first-time user knows at a glance what they can make, reaches every feature from the lobby, and nothing feels like FadCam | ⬜ the audit can start now; the redesign waits for M1 |
| **M3** | **Free of FadCam** | Every FadCam-derived screen and class is rebuilt, replaced or cut; licence position confirmed | ⬜ inventory first |
| **M4** | **Show it** | Play build, store listing, website, demo recordings, launch | ⬜ the calendar-time items can start now |

## Status key

| | Means |
|---|---|
| ✅ | Done and proven on a phone (the row says whether the owner or an agent proved it) |
| 🟡 | Built: compiles and its tests pass; phone test owed |
| 🔨 | In progress: claimed on [BOARD.md](BOARD.md) by a named session |
| ⬜ | Not started: ready to pick up |
| ⛔ | Blocked: the row names the blocker |
| ❓ | Unverified: a doc claims it, nobody has checked the current code |

---

## Waiting on the owner

Each of these needs the owner and nobody else. The lead's recommendation comes first where there is one.

| # | Decision or action | Recommendation | Unblocks |
|---|---|---|---|
| S1 | **Pick the permanent app ID** (changing it later loses every user) | `cc.joycreator.app`: it matches JoyBrush's code name `cc.joycreator.joybrush` | [SHOW-1](jobs/SHOW-1_play_build.md), [FREE-2](jobs/FREE-2_names_and_ids.md) |
| S2 | ~~Pick the new folder name~~ **Decided 10-27:** `C:\+Projects\JoyCreator` | done | [HYG-4](jobs/HYG-4_rename_folder.md) |
| S3 | **Move `tasks/api.txt` out of the project folder.** It holds an AI API key in plain text, and GitHub refused a push because of it | Keep it in a password manager or outside the repo | safety |
| S4 | Contact email for the privacy policy, and a read of the README and PRIVACY drafts | `studio@joycreator.cc` (named in START_HERE): confirm it receives mail | [SHOW-2](jobs/SHOW-2_store_and_legal.md) |
| S5 | Paste the intro text approved on 9-09 (it was never saved to the repo) | | [DOOR-3](jobs/DOOR-3_first_run.md) |
| S6 | Google Play developer account, a public developer email, 12 closed testers | Start now: these cost only calendar time | [SHOW-2](jobs/SHOW-2_store_and_legal.md) |
| S7 | JoyBrush: three paper-sourcing choices (scanner, phone photos or generated images; ship the strong crumple now; is a photographer credit OK) | Flatbed scanner, about 10 scans | JoyBrush roadmap PAPER-PORTFOLIO |
| S8 | JoyBrush: Pencil Tuner on the Note 9 against JoyBrush, same paper, and say how they differ | | JoyBrush pencil |
| S9 | Studio and app UI calls: the About "View source" link, the Camera label, Remote ring colours (**decided 11-15: rings B**, green/amber/red in house colours, flat), Smart Detection chip colours | | [UI-1](jobs/UI-1_app_ui_leftovers.md) |
| [BRUSH-DRAG](jobs/BRUSH-DRAG_brush_button_drag_and_vector_defaults.md) | JoyBrush: drag the brush button up/down for its size, sideways onto the drawing to pick a colour (back = size again); every Unibrush brush makes editable lines by default (owner 12-04) | 🟡 12-05 landed: cloud tests, cloud emulator and Note 9 agent-checked (all 22 Unibrush modes stay lines and redraw pixel-identical on its GPU); Fill pen as lines needs engine work first | "Brush drag + vector defaults" | Owner look with finger and S Pen; Fill pen lines (engine job) | 12-05 |
| [UI-DIALOGS](jobs/UI-DIALOGS_joybot_dialogs.md) | One look for every pop-up, with Joybot built in: frosted graffiti card with a slanted title tab, slanted buttons (no grey), Joybot never over words, his pose and arrival by kind, every screen shape | BOT-5 (flight from his button, larger dialog poses, owed art), TAB-1 (screen shapes) | 🟡 kit landed 12-04; lists/menus and every room's pop-ups and toasts routed; 12-05 JoyBrush's messages and questions (bridge) and every app-shell slide-up sheet (solid kit card, Joybot perched on typing sheets) too; emulator-checked phone + tablet, not on the Note 9, not owner-seen | "Dialog kit" session | keyline removal + lobby/Library chips to 6.5/14 (owner 12-04; 41 dp OK), glass on the tablet / Note 20, Note 9 look | 12-05 |
| [UI-JBRAND](jobs/UI-JBRAND_joybrush_on_brand.md) | JoyBrush on brand: every drawer, sheet, menu and picker in graffiti glass with a soft shadow, house type, a brush-swash "chosen" (gradient fallback), an icon brush shelf, the brush button as its category icon on your colour, Joybot top right with the menu in his panel, one rule for ✕ / ✓ / Cancel / Done, and a Look sheet for the calls the owner makes on the phone | ART-1 (icons, swash), UI-DIALOGS (JoyBrush bridge for toasts and dialogs) | 🟡 12-04: most surfaces built with art placeholders on `claude/dazzling-poitras-7c7e21` (glass panels, Joybot corner + tile menu, tilt pad modes + water gauge, strip buttons, icon shelf, ✓ on live panels, Look sheet); phone look and ART-1 art owed | "JoyBrush on brand" lane | toast/dialog bridge (dialog kit lane); Note 9 feel check; owner look | 12-04 |
| [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | JoyBrush Select picks up PAINT, not only editable lines: move, flip, scale, turn, duplicate, copy/cut/paste, fill, delete, each one undo step; box select beside the lasso (owner report 12-04: "could not move or copy the selection") | 🟡 12-05 built, host-tested, cloud emulator bench, Note 9 bench 11/11 + 26/26; owner try on the Note 20 owed | Select parity session | Owner try; paint clip, dim the rest, Bend on the ring, copy to other apps | 12-05 |
| [ART-1](jobs/ART-1_fable_joybrush_art.md) | JoyBrush's art by a Fable 5.2 specialist, "stunning and award winning": brush-category icons (tip over its mark, invert when chosen), the chosen swash in variants, palette, watercolour drop, wedge | ICON-1 (one icon style) | 🟨 12-05: the owner picked; 37 vector drawables + SVG masters exported (16 shelf icons, 8 menu icons, swash + dab x4, palette, drop, upright wedge, underline) and the seven redraws built and landed by the icons lane (`dfffca7a7`, checked against the drawings); pages: [art](design/ART-1-art-options.html), [redraws](design/ART-1-icon-redraws.html). Icons, swash, dab and palette are drop-in; drop, wedge and underline need the builder's wiring. Select tool: he picked the rope lasso, exported as `ic_jb_tool_select` (strip wiring is the builder's); the colour button's hole he set aside. Seen in the app on the cloud emulator (run 47490735776); not on a phone | "JoyBrush art" (Claude Fable 5.2, `claude/zealous-kilby-c28641`) | builder wires the drop, the wedge, the underline, the palette outline and the strip's eraser + smudge art and lands it; the owner's pick of a Select tool take ([page](design/ART-1-icon-redraws.html)); owner look on the phone | 12-05 |
| [TAB-1](jobs/TAB-1_every_screen_size.md) | Every screen size: tablets, landscape and wide screens; Studio drawers become side panels when there is room (owner 11-13) | 🟡 12-04: Joybot's chat is a side panel on wide screens (K7); in Studio it is a view inside the editor, so the work beside it stays touchable (K7b, evening); 12-05 in SpriteLab, VisLab, TextLab, lobby and Library too (SpriteLab live with one undo per request; emulator proof except VisLab on a tablet). Earlier 11-15: the owner's picks (§K) built and tablet-checked: Studio drawers beside the picture (Editing desk / Tall column, Automatic by the project's shape, header switches, Settings), the lobby in two columns, JoyBrush pull-out layers and a brush panel with stars and recents; phones unchanged. Earlier: size helper, centred columns, wide Library, full-height sheets. [Design page](design/UI-TAB1-wide-screens.html) | TAB-1 sizes lane | VisLab beside the chat on a real tablet/Note 9; the owner's wide-lobby rethink | 12-05 |
| [BRUSH-UI](jobs/BRUSH-UI_one_brush_editor.md) | JoyBrush: one brush editor for every brush, a standard live test stroke, a true hover outline, oil taper, readable Unibrush settings (owner hands-on 11-14) | ⬜ card written 11-14; test stroke as data in the core, every brush preview draws it (a3b1c0175, tests only, not seen on a device); the owner's own reference strokes (28b733947, `tasks/joybrush/research/test_stroke_20261114/`) replace that first shape; 11-15 watercolour paints on the settings stage (own 38 MB wet sheet, Note 9 seen); 11-16 pencil and oil too (4 x 3 preview atlas, 86-92 MB, let go on pause and close; wet oil laid without its thinner), every stage shows a stroke and dials re-lay it (Note 9 seen); 11-16 underpaint the brush works into (smudge/eraser checkerboard, second-colour blob for wet paint, plain paper else; selector rows stroke only) | JoyBrush screens lane + brush lane | Owner look at the stages; wet oil's true wet spread on the stage; Unibrush stage; hover outline | 11-16 |
| [TEXT-1](jobs/TEXT-1_textlab.md) | **TextLab** (name pending), a new wing: title text that looks like a film poster (chrome, gold, steel, neon, fire), with its own lab; its looks become one-tap styles on any text in Studio, VisLab and JoyBrush | 🔨 11-11: the look engine and a web look book are built (shader files written once, in the app's assets); five hero looks; all five run on the Note 9's own GPU through its browser (11 to 35 ms a frame at 1280 wide). 11-12: the phone engine is built (branch `claude/textlab-phone-20261112`, debug screen only); on the Note 9 it draws the look book's picture (Neon Bar identical, Slime / Dust / Ink Bleed within 0.01 of 255) **11-13:** T14-T17 landed (2fd524f18): packs read by VisLab and Studio, VisLab words in a look, WebP previews, 206 strings moved to strings_textlab.xml; the eight slow looks trimmed (T13, agent-timed on the Note 9). Date-checked against the log; the TextLab sessions own this row | Claude Fable 5.2 "TextLab"; phone engine: Claude Opus 5.5 | Phone engine: look previews done (chips, moving Library cards, 11-12, not owner-tried); see-through output for Studio done and phone-checked (11-12); **Studio done 11-12** (a title wears a look: Look row, light Still / Sway / Record tilt, progress; live preview and exact export; agent-checked on the Note 9; the owner's first try owed, including a real hand tilt); **quick export from the TextLab screen done 11-12 late**; **night run 11-12: the TextLab room, lobby door, Joybot, Studio Edit in TextLab, Library look actions built** (agent-checked; wing roadmap [TEXTLAB_ROADMAP](TEXTLAB_ROADMAP.md)) (picture / video / moving sheet, shape and size; agent-checked on the Note 9); left: looks on titles with FX, bend / pin on a look, VisLab and JoyBrush; the owner's verdict on wave five (35 looks); the owner's yes on the light / progress helper and the VisLab wiring (card, 11-12); the owner's verdict on the fourteen newest looks (28 in all; fourteen new pieces, the last seven: vines, water splashes, stitch, foil balloon, sand, sequins, ink bleed); trim the looks over 33 ms on the Note 9; then the phone engine and Studio's carousel | 11-13 |
| [PACK-1](jobs/PACK-1_joypacks.md) | **Joy packs**: one `.joypack` file brings looks (and later brushes, papers, fonts, VisLab pieces and more) into the app, from us or from anyone; releases in waves; selling later | 🟡 11-12: the pack format, three built-in TextLab packs (all in), one shelf of looks, installing a pack from a file; 11-13: VisLab looks and parts, Studio fonts, grades and caption styles read from packs (branch `claude/textlab-cross-wing-2dd79d`); agent-checked on the Note 9 with test packs | Claude Opus 5.5 (TextLab phone engine and cross-wing sessions) | The owner's first try; opening a pack from the Library or a share; JoyBrush's shelf (spec on the card); VisLab element packs; signing; the shop and how payment works (owner and business lane) | 11-13 |
| S10 | OK to remove 11 FadCam classes nothing calls and 4 unused drawables, once their replacements are proven | Yes, in one pass | [FREE-1](jobs/FREE-1_fadcam_inventory.md) |
| S11 | Puppets: a screenshot of the overlapping corner widget; and do you miss an "Everything" chip? | | [ANI-1](jobs/ANI-1_puppets_and_sprites.md) |
| [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | Avatar Studio redesign: one room to rig a whole character or a face (layered file, sheet or one drawing in; pins guessed; drag and talk to perform; drops into Studio). Web pilot first, then the phone | 🔨 web pilot through round 21 (characters; scenes inside Perform; export sheet), checked on the Note 9 in Chrome. **Ships in Joy Creator (owner, 11-22: "Avatar Studio will ship in Joy Creator"); no longer hidden for launch.** **The phone room is built and landed on `joy-creator` (slices 1, 2, 2b, 3), about 168 of 197 points ([PROGRESS](avatar/PROGRESS.md)); 12-05 the Avatar solid pass made it solid on the cloud emulator (Studio faults, scenes into Studio with the camera, haze and wind and a real video file, room parity, the look measured by `LookSweep`, and a dialog kit bug that made every pop-up list untappable); NOT yet tried on a phone, the Note 9 run and the owner's look are owed.** Phone spec written 11-23 ([tasks/avatar/AVA_PHONE_SPEC.md](avatar/AVA_PHONE_SPEC.md): screens, ONE shared character and scene file with the owner's landmark model and its round-trip tests, port map, Video Studio reuse, slices) | "Avatar Studio" lead session; pilot and phone sessions it starts | The owner's go-ahead on the spec; then slice 0 (the pilot reads the shared file and the new landmarks), slice 1 the character room, slice 2 into Video Studio, slice 3 scenes | 12-05 |
| [FACE-1](jobs/FACE-1_face_capture.md) | Face capture: your face drives the character (a wink, one raised brow, a half smile, the jaw apart from the lips, lean), one tap for a neutral face, a small private preview, recorded in passes. Part of Avatar Studio | 🔨 11-27 evening: in the phone room to pilot parity (the face row, Walk with your face, Puff, Check directions, face pins in Set up, the mask; his face take played into the real room on a cloud emulator; `04fa621b6`); Shoulders landed `a5a1337fc`; the face and the body each read the camera chosen (`6e927d830`). Earlier, 11-22: inventory and Note 9 proof of the old code (camera runs cool, but only head turn and nod reached a character). Premium engine built (`avatar/face/`, the seam `FaceCapture`), PC-tested (every planted fault caught; the web pilot's `al-face.js` reads faces identically), and its bench runs on the Note 9 (Avatar Studio, 🙂 Face test: 12-14 faces a second, about 100 ms camera to character, cool). Not yet seen with a face | "face capture scout" (side session of the Avatar lead) | The owner's two minutes with the Note 9 (Face test); the AVA-1 lead adds the pilot hook; the phone room plugs in `FaceCapture` | 11-22 |
| [SHRUG-1](jobs/SHRUG-1_shoulder_shrugs.md) | Shoulder shrugs from the camera: shrug and the character shrugs with you, one side or both (the owner's ask, 11-22). Part of Avatar Studio, beside FACE-1 | ✅ (pilot) 11-22: built in the web pilot (body model on its own thread, Note 9 keeps 60 frames a second); owner: "That looks good" after two rounds (bigger, smooth), shoulder sensitivity on a slider (his ask). **Phone half landed 11-27 evening** (`a5a1337fc`: Google's body model in the app, the room sets you up, Shoulders and sensitivity in Perform, Shrug in Motion; emulator-tested in the real room, not yet on a phone) | "face capture scout" (side session of the Avatar lead) | Build, then the owner shrugs on the Note 9 | 11-22 |
| [FACE-2](jobs/FACE-2_face_mask_and_poses.md) | A face mask and expression poses: put a mask on each drawing of a head once (mostly guessed for you), pose a few expressions yourself, and your face drives any creature at every angle and in between. Part of Avatar Studio, after FACE-1 | 🔨 11-27: his design in two mockup rounds, **"Build it"**; built in the web pilot on the head's landmarks (`set.marks`): the mask on every drawing, your face driving it, poses with drawing swaps, smooth across the turn (`84fe631bb`); 1.2 ms a frame on the Note 9. **Fixed 11-27:** the owner found turning and nodding his head did not turn the head in the face test; Test now drives the head pad as Perform does. His look when everything is done. **Phone half landed 11-27 evening** (`04fa621b6`: the mask pass matches the pilot within 0.005 px, your face drives it); making and posing a mask stays in the pilot | "face capture scout" (side session of the Avatar lead) | The format addition agreed in the Avatar channel | 11-27 |
| S12 | Owner checks you said you want to do: Studio transitions, and the new VisLab effects inside Studio | | M1 |
| S13 | Joybot: your labelled sprite sheet, and OK the mood names (idle, listen, think, work, talk, excited, show, oops) | The names as listed | [BOT-5](jobs/BOT-5_joybot_character.md) |
| [BOT-7](jobs/BOT-7_lobby_wizard_and_room_colours.md) | Joybot in the lobby is your guide: checks before he promises, asks before touching a project you can't see, Create something lands you in the right room set up, colours say where it happens; jokes (first run and tours: the owner's own job) | BOT-5 (moods, tricks), ICON-1 (icons), JoyBrush screens (board launch) | 🟡 landed 11-15: 1,204 Joybot tests + bench 65/65; agent-checked on the Note 9 and test Fold, fixes re-seen ([shots](screens/bot7-20261115/README.md)); owner look owed; tricks tool waits on BOT-5 | BOT-7 lane (side session of the 11-15 orchestrator) | 11-15 |
| S14 | Joybot: an OpenRouter key on the PC for the live free-model test (or about $10 credit for four models) | Key in an environment variable, never in a file | [BOT-3](jobs/BOT-3_joybot_trust.md) |
| S15 | Joybot defaults: paid picture model (FLUX.2 Klein ~1½¢ or Nano Banana ~4¢), ask before every paid picture, read replies aloud | Klein; always ask (a "don't ask under 5¢" switch); read-aloud off | [BOT-4](jobs/BOT-4_joybot_reach.md) |
| S16 | Joybot: try him with your own voice (hands-free loop) and, when you have API credit, with OpenAI | | [BOT-1](jobs/BOT-1_joybot_owed.md) |
| S17 | Joybot: ask Anthropic (in writing) whether Joy Creator may start a person's own Claude Code on their own computer, so they can talk to it from Joybot. Their terms forbid apps routing requests through Pro/Max plans "on behalf of their users"; this case isn't addressed | Ask before building that half; everything else in BOT-6 doesn't need it | [BOT-6](jobs/BOT-6_bring_your_own_ai.md) |
| S18 | **Pick the front door**: open `tasks/design/UI-Front-door-picks_20261028.html` on the phone, tap a direction and one option per part, and paste back the copy line | Direction 1 ("Marquee, made clear") is the smallest step from today; direction 2 is the most iPhone-simple | [DOOR-2](jobs/DOOR-2_lobby_landing.md) |
| S19 | ~~Cut FadCam's cloud and promo parts~~ **Decided 10-28: yes, cut** (the code talks to the FadCam developer's servers: `fadseclab.com`, their Supabase project). LAN Remote on your own Wi-Fi stays | done | [FREE-1](jobs/FREE-1_fadcam_inventory.md) |
| S20 | ~~FadCam extras for the launch build~~ **Decided 10-28: fold in and rebrand, do not cut**, as already ruled 10-17 (Remote/Server Room and Smart Detection are launch features) and planned in `DESIGN_JOY_CREATOR.md` §7: the forensics evidence board becomes a **Story Board**; motion/noise/object detection becomes **auto-markers** and finding things in a scene; Remote becomes **Remote Studio**; dual/multi-camera feeds Capture; Annotation folds into recording (and later a JoyBrush layer). Disguise icons and the accessibility screenshot service: still a Play-policy question (SHOW-1) | done | [FREE-1](jobs/FREE-1_fadcam_inventory.md) |

---

## Jobs

One line per job. The card holds the detail. "Owner" is the session or harness that holds the job;
"open" means anyone may claim it on the BOARD.

### M0 Safe ground

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [HYG-1](jobs/HYG-1_main_folder_rescue.md) | Land the unsaved work from the main folder and bring the folder back in step with GitHub | 🟡 folder synced 10-28; timeline marks landed | lead | JoyBrush pieces of the rescue (tuft tuning files, staged tween reviews) go to the JoyBrush lane | 10-28 |
| [HYG-2](jobs/HYG-2_one_main_line.md) | One main line: JoyBrush integrated onto `joy-creator` | ✅ landed10-30 | Engine Lead | Confirmed against completed card and one-line device receipt; use `joy-creator` as base. Paper evaluation pack remains isolated. | 11-04 |
| [HYG-3](jobs/HYG-3_cleanup.md) | Clean up: archive stale docs, remove tracked junk, audit about 156 worktrees and 256 local branches, OpenCode leftovers | ⬜ | open (cheap model for the inventory) | Inventory first; archive, never delete unique work | 10-27 |
| [HYG-4](jobs/HYG-4_rename_folder.md) | Rename the project folder away from "Screenrecorder/FadCam" | ✅ | lead | Done 10-27: moved, worktrees repaired, scripts repointed | 10-27 |
| [HYG-5](jobs/HYG-5_state_sync.md) | Make STATE.md true: every shipped feature has a row, a proof level and a help mapping | 🔨 first pass done 10-27 (app screens added, 4 stale rows fixed); 11-04 rows added for Settings location/Tips, Library sheet/sub-filter/multi-select, lobby recents, Joybot naming/budget/help, STU-2/3 re-checks; 11-23 third pass (commits 11-17 to 11-23 grouped; rows for Avatar phone room skeleton, hover labels, tick boxes, round 4 hardening; motion blur row says hidden; Avatar help text fixed); 11-13 launch-and-truth lane: Joybot picture and character rows corrected, export-finished and effect-swatch rows added (still no whole-product pass) | "Joybrush roadmap task" (account C) | Audit STATE against the code and the last two weeks of commits; fill the help mappings marked pending | 11-13 |

### M1 Every wing finished and polished

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| **JB** | **JoyBrush**: see [its roadmap](joybrush/ROADMAP.md). HYG-2 landed. [Save/reopen ordering](joybrush/reviews/LIVE_SAVE_HANDOFF_20261104.md): full Android555 passed; exact Note9 APK and scratch archive handoff verified,280saved files unchanged. Paper loading gate passed; [paper plan](joybrush/reviews/PAPER_TEST_PLAN_20261030.md) retains brush/creative/compression/pack gates. | 🔨 | Claude lead: noncentral backlog; Codex: live/save goal | Central captured-source integration and domain acceptance remain open; writer-fault follow-up isolated pending test admission | 11-04 |
| **VIS** | **VisLab**: see [its roadmap](VISLAB_ROADMAP.md). R1-R16 built, on `joy-creator`, and agent phone-tested on the Note 9 (10-27/28), including R8's "Keeps its place" and "copies" (Position / Size / Rotation) choices; Joybot help covers R8, R9 and R12; the web look book is current (v7). Left: the owner trying them and signing off; avatars shown in a look not tried on the phone | 🟡 | VisLab lead (session "Music visualizer effects design") | The owner tries the new pieces | 10-28 |
| [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | JoyBrush: realistic paint never stops an artist for a technical reason (full paint room, far marks, taps, error text, lost tiles) | 🟡 built 11-10, Note 9 agent-checked: oil and pencil no longer refused when the room is full. 11-11: watercolour rebuilt as the wet sheet (no squares, the clock's pace on the owner's page), agent-checked on the Note 9. 11-12/13: Dry the wash now, a save made while painting keeps the wash wet (8188b9791), a quick wash may be laid a little uneven (Wash row), the paper's grain read at the document's pixel, symmetry for pencil and oil in the atlas (2a23c082e). **11-13 (the owner's items 2-8):** watercolour on animation frames is on the wet sheet; a wash wider than the view is parted softly instead of setting whole; every tile failure is kept in a file on the phone and a memory-starvation bench finds none; honest water speed 0.76 to 0.94 of the clock on the fine grid. The owner has not yet painted his own page on the wet sheet | Claude Fable 5.2 "atlas solid" (engine and JoyBrush save path, per the 11-13 orchestrator) | Owner paints his own page on the wet sheet; **a save that rewrites only what changed** (the rest of streaming saves; the paint itself is saved again since 11-15, the newest 128 MB of it: card, handoff section); strokes surviving recreation (JBX-37); ~~the lost-tile cause (JBX-35)~~ found and proven on two phones 11-15, and the before-save check now finds every dead tile (card, section 2026-11-15); wet sheet on layers with editable lines (no owner) | 11-13 |
| [OIL-KNIFE](jobs/OIL-KNIFE_real_knife_and_glop.md) | JoyBrush: a palette knife that handles like a real one (lay, break, cut, carve by how it is held) and oil that pulls where strokes cross | 🔨 soft passage, a first Palette knife 3 and varied hairs on `joy-creator` 11-11; hair brushes pull wet colour along at a crossing 11-13 (PC lab pictures, Note 9 timing); the knife itself is parked by the owner; his try of all of it owed | Claude Fable 5.2 "atlas solid" | The owner looks at crossings and the varied hairs; then thick paint heaped ahead of a brush (ledger E2) and Knife 3 by his rulings | 11-13 |
| [STU-1](jobs/STU-1_studio_phone_backlog.md) | Studio: phone-test backlog (undo after reopening, adjustment layers really applying, bend and corner pin, single-frame export) | 🟡 | open | One phone session down the list | 10-27 |
| [STU-2](jobs/STU-2_slide_preview_after_undo.md) | Studio orphan: after an undo the preview keeps showing a removed slide | 🟡 ✔ landed 10-28 (77d27970c, 1a7a8637e), agent-checked | lead | Undo after adding text re-checked on the Note 9 11-04; the owner's exact case (a Joybot title slide) needs an AI key: owner check | 11-04 |
| [STU-3](jobs/STU-3_timeline_marks.md) | Studio: timeline bookmarks and regions (named marks, In/Out regions, loop, region export) | 🟡 ✔ landed 10-28 (b3c2b23b0), all checks agent-passed on the Note 9 | lead | Tap/hold popup and Set Out re-checked on the Note 9 11-04 (finishing a region, loop, export, rename, undo of a mark not re-run); the owner tries it; Joybot lane switches on `add_marker` | 11-04 |
| [STU-4](jobs/STU-4_studio_sweep_leftovers.md) | Studio sweep leftovers (caption motion, caption eye and outline, Invert on images, Puppet RECORDING tab, sprite Lanes pills, audio envelope) | 🟡 11-10 per its card: the red items are fixed and built (99f8b3ad5, 3422a7a5a, d95fc897c: caption motion, caption eye and outline, Invert on images, Fix audio, title rename, Edit/Done, tap to reopen the text drawer, Joybot mark undo); phone proof partly owed. Row was ❓ and stale; another session is editing STU-4 today, so this is a date-checked note only 11-15 launch polish: every Studio dialog wears the Studio frame (STU-D4, one `StudioDialog` builder, agent-seen on the Fold), colour picker hex air (D6), mini-map audio colour (F9), same-pixel drawer de-duplication (D5; three look calls left on the card). | open | Phone checks listed on the card (audio cut itself, text-drawer reopen tap, Fix audio waveform, Joybot add_marker undo); found, not fixed: dead Clean-tab code and a toast naming a control that does not exist, audio 'cut' spans ignored by playback and export, v1 bakes keep early timing. **11-15 STU-B3 built and Note 9 agent-checked: struck words and cut silences jump in playback and export, black jump marks (card "STU-B3 cut jumps")** | 11-15 |
| [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | Studio structure (one time authority, one snapping authority, export speed) and new primitives (paths, text on a path) | 🟡 time authority: export half built, agent A/B on the Note 9 (11-12). **12-05 ripple line built and on: a length change that moves (or leaves) layers above says so in one line with a one-tap "Leave them"/"Move them"; one Undo; Settings row picks Ask/Move/Leave (Studio harness 142/0, emulator ripple_check)** | open | Editor side of the time authority (D7, D9), then E5; owner's ripple picks page; transitions overlap (choice A): build plan on the card 12-05, not started. 12-05 picture-only project fixed (reads its picture's length, SpineTail) | 12-05 |
| [UI-TOPBAR](jobs/UI-TOPBAR_studio_top_bar_in_play_row.md) | Studio: on a tablet and on a phone held sideways, Back, pin and title sit at the start of the play row and Export and Joybot at its end (the owner's direction 4); the upright phone is unchanged | 🟡 built 11-28; emulator-checked on phone and tablet, upright and sideways; Note 9 look owed | website lane | Note 9 landscape look | 11-28 |
| [STU-6](jobs/STU-6_effect_swatches_and_textlab_generators.md) | Studio effects: a picture for every effect (the picker is a grid, each stack card shows a live swatch) and TextLab's pieces as new effects (Tiles, Cells, Halftone, Brushed metal, Chipped wear, Caustics, Glitter; over video: Burn away, Stained glass, LED board, Flag wave, Steamed glass) | 🔨 11-23: steps 1-3 built (picture tiles + card swatches, 7 Generate cards, 5 over-video effects), cloud green; shaders not yet compiled on a phone, Note 9 pass owed | TextLab phone-engine / Studio session (Opus) | Swatches first, then the Generate cards, then the over-video effects; owner look after each | 11-13 |
| [STU-7](jobs/STU-7_motion_blur.md) | Studio motion blur: keyframed items, puppets, avatars, effect layers and optical flow for filmed video; Note 9 floor. Also advances the shared GPU compositor. | 🔨 C2–C3 landed behind the launch gate. Snapdragon C4 compatibility, true order, old-project stability and latch checks passed. The exact-latch PiP candidate passed all four Snapdragon export comparisons and the 30-second timing check. Ordered graphics memory was flat across 50 settled seeks. C4 landed at `3c0179278` with its internal rollout switch off. The paused PiP fix and the exact C4-only integration passed Snapdragon verification. C5 recorded-avatar preview and export matched exactly on the emulator. Physical Snapdragon avatar and authored-puppet pairs missed the strict pixel threshold. C6 High export, source-cut fallback and Inspect Frame were exercised on Snapdragon. The corrected flow sampler improved all six matched export frames across two filmed references. Rigid-item help and the Joybot tip landed behind the hidden feature key. | Claude (took over from Codex 11-27; [channel](motionblur/CHANNEL.md)) | **12-05: effect-layer Motion Blur card landed (all object kinds, preview and export).** Next: video trails beyond one frame (shared plan built 12-05, drawing owed), Note 9 re-time. 11-27: card + C5/C6 landed `e2da7ba60` (hidden); keyframes on a branch. Next: long trails, effect-layer card, phone checks (card, boxing cut repeat). Then: resolve physical preview/export differences, finish C6 footage quality, profile the available physical Snapdragon floor, check Android compatibility and complete blind and owner reviews. | 12-05 |
| [STU-7 step 2](jobs/STU-7_motion_blur.md) | **Everything in one GL compositor ("True layer order")**: every layer (video, pictures, titles, sprites, PiP, effect layers) drawn in lane order in one GL pass, with preview and export agreeing. Owner 11-28: never done before, now owned by the Motion blur session. Needed by effect-layer Motion Blur. | 🔨 S1–S4 landed `79a1ccf9a`: one shared route rule, ordered export in release, Canvas tick on his build; new projects still legacy. **12-05: S5 (preview on the shared rule) and S6 (one plain "old order here: why" line) built. 12-05 later: S8 (emulator test: paused preview matches the export frame; found and fixed single-frame exports ignoring the order) and S9 (new projects start in true order) done.** Next: Note 9 look, then widening (per-piece transitions, two PiPs, loops/speed, waveforms, animated titles/sprites live). |
| [BOT-1](jobs/BOT-1_joybot_owed.md) | Joybot: finish and prove what is built (JoyBrush room's wrong buttons, the owed phone checks, STATE rows, honest "can't do that") | 🔨 JoyBrush buttons, audit checks, chat colours, list_items phone ✅ 10-28 | "JoyBot UX vision and capabilities" | Fallback/borrowed eyes, add_media, ducking on the phone; S16 owner voice | 10-28 |
| [BOT-2](jobs/BOT-2_joybot_everywhere.md) | Joybot everywhere and findable: help for every STATE feature, ideas in every room, hover labels, empty-state copy | 🔨 VisLab + Director help, "Did you know?" tips, "What can I do here?", chat hover sweep: done 10-28; hover labels in every room 11-23 ([HOVER-1](jobs/HOVER-1_hover_labels.md): installed app-wide, Avatar paths and phone hover check owed) (tips and What here phone ✅); JoyBrush, SpriteLab and Library help (18 topics) 11-04, harness 769/769 | "JoyBot UX vision and capabilities" | 18 help topics not yet asked in the app on a phone; JoyBrush layer-op help (needs a STATE row), Capture help (needs STATE entry points), JoyBrush ideas that read the drawing | 11-04 |
| [BOT-3](jobs/BOT-3_joybot_trust.md) | Joybot you can trust: "done" checked against real changes, resumable VisLab/JoyBrush jobs, live free-model benchmark, edits against a revision | 🔨 size budget built 11-04, harness-tested | open | Size budget for small-window models built 11-04 (harness 50 pass, not compiled/phone-tested); next: read the `request size` log with a free model, honesty by measurement; live bench needs S14 | 11-04 |
| [BOT-4](jobs/BOT-4_joybot_reach.md) | Joybot's new reach: naming layers, Capture, deeper JoyBrush/SpriteLab, cross-wing jobs, pictures, recipe triggers, per-step model routing | 🔨 | open | Naming: data + Joybot half built 11-04, harness-tested (28/28), older project opens on the Note 9 build; renaming not tried on a phone; drawer/timeline UI left for a Studio job | 11-04 |
| [BOT-6](jobs/BOT-6_bring_your_own_ai.md) | Bring your own AI: pair Claude Code, Codex, OpenCode or Hermes with the phone over Wi-Fi or USB (a stylish Joybot QR + code); they get every Joybot tool and can be talked to from Joybot. Nothing runs on our side | 🔨 tools half built 10-28: pairing screen + owner's QR, MCP door, connect-an-AI chat with the key kept on the phone; PC 19/19 and Note 9 agent ✅ (USB) | "JoyBot UX vision and capabilities" | A real Claude Code / Codex on Wi-Fi (owner); the talk half (OpenCode first; Claude Code waits on S17) | 10-28 |
| [BOT-5](jobs/BOT-5_joybot_character.md) | Joybot's character (the owner's sprite sheet) and Joybot as the first-run guide | DOOR-3 (first-run guide) | 🟡 landed 11-15 evening (owner watched the clips, said land it): 40 animations incl. his nine new sets and the notepad, hover and body language, tricks, touch, fly home on X, the between-actions purple flash fixed; seen on the Note 9 and tablet. 11-20: idle's frames steadied (sheet v5); [animation principles](joybot/JOYBOT_ANIMATION_PRINCIPLES.md) written for new Joybot work. 12-04: cloud jobs 21-22 put right after the owner's review: the tumble uses his own drawings (no card flips, the card only rolls), wall sparks back, a calm rest with his book at 45 s and sleep at 3 minutes, notes as you type, an animation for each of the 151 tools and each kind of thinking; a freeze in his idle (no book, no sleep) found on the cloud emulator and fixed. 12-04 later: the flight from his button into big pop-ups (UI-DIALOGS step 8) landed on `joy-creator` after the kit: he grows toward you on every path, rings follow Faint ⇄ Red-hot, his button tagged in every room (which also opens his flight pictures ahead); cloud emulator 4 of 4 pop-ups flew on the landed code (run 47424581708). Left: owner's own phone look (flick, rest, pencil per key, options, the pop-up flight); sheet v6 packs his seven unpacked sets (presenting the player, organising files, greeting in-betweens, the excited wave, pointing up left and right, presenting from behind); first-run guide is the owner's (11-15) | Sprites session | 12-04 |
| [FX-1](jobs/FX-1_joybot_carries_it_between_rooms.md) | Joybot carries your work from one room to the next: sending a board from JoyBrush to Studio or SpriteLab is a show with four moves, skippable, and the real room is live the moment the item lands | BOT-5 (his sprites and flight light), VisLab (Lyric Flight for the star field) | 🟡 landed 11-16: all four moves, both routes, cancel and skip seen by the agent on the Note 9, the Big Pull on the Fold (Android 14); about 4 ms a frame; owner look owed; VisLab and TextLab routes, the Settings row, tablet and landscape checks left | "FX-1 hand-off" (Claude Fable 5.2) | 11-16 |
| [SAFE-1](jobs/SAFE-1_work_loss.md) | No way to lose work: every save, delete, move and restart in every wing hunted for loss ([report](audits/work_loss_20261110.md)) | 🟡 first pass and a second Studio pass landed 11-10/11: 26 findings, 21 fixed with tests that fail on the old code; 11-12: restores put files back inside their project (5fe9c0c36), characters and fonts live in the folder, VisLab follows a change of folder (STATE section 7), exports never replace a finished export, Cancel leaves no half-made file (E7-E18). Agent-checked at most; owner has not seen it | open (started by Claude Fable 5.2) | Phone checks listed in the report; 11-23 second pass done over SpriteLab, TextLab, VisLab (7 findings fixed, host-tested, cloud green; the rest of the old list was already done); open: J6 engine, a screen for kept copies, TextLab title edit | 11-23 |
| [FILE-1](jobs/FILE-1_folder_leftovers.md) | Joy Creator folder and storage leftovers (undo after a Move, Space's "Move unused to Trash", large share-ins, the JoyBrush half) | 🟡; 11-04 to 11-12: Library sheet and Recordings sub-filter (FREE-1), Library pictures of drawings with editable lines drawn as the screen shows them (f7221c86f), a look's card exports, renames and trashes with its moving preview (ac5763a9a), the export finished screen names the Joy Creator folder (ae9ceae73) | open | Two phone checks, one rule change | 11-13 |
| [ANI-1](jobs/ANI-1_puppets_and_sprites.md) | Puppets, sprites, SpriteLab and Avatar: prove puppeteering on a phone, close the finish ledger, give sprites their missing doors | 🟡 built 9-16; live-take collapse fixed and Note 9-proven 11-28 | open | Dangle without a bone; tape drags, bone tap on the phone | 11-28 |
| [UI-1](jobs/UI-1_app_ui_leftovers.md) | App UI leftovers from the two retired UI sessions (sidebars, fullscreen preview, What's New, update sheets, five legacy-themed screens, watermark text) | 🔨 11-10 text sweep of 20 keys; 11-13 fullscreen camera preview and dock colours on the Joy Creator theme and tokens, landscape Home colour tokens (3a471e49d; landscape structure still old and not seen); the card (8b8931e55) lists what is open | open | 11-23: tick-box + palette sweep built, see [STYLE-1](jobs/STYLE-1_tickbox_and_palette.md) (JoybotSwitch call owed to owner). Per the card's 11-13 findings; the legacy-themed screens, hover-label sweep and S9 calls remain | 11-13 |

#### Stranded cloud-job work integrated 12-03 (branch `integrate/stranded-20261203`, **not yet on `joy-creator`**)

Sixteen `cloud-job/*` branches were built but never merged into `joy-creator`; they are now merged on top of
`6c0fbc283` so the owner can try them together on the phone. All compile and their host tests pass; **phone
check owed** for every row. Two further branches were duplicates and were dropped, not merged: LumaKey
(`47181074616`, the landed STU-G7 version is newer) and MarkNames (`47239968202`, `MarkStep` already says
"3 of 7, Verse (start)"). Full merge log, dropped-branch reasoning and proof list:
[20-integration-20261203](cloud-jobs/results/20-integration-20261203.md). STATE rows are in the 12-03 section of [STATE.md](STATE.md).

| Run | What the user gets | Belongs to |
|---|---|---|
| `47245909617` | Launcher and shortcut icon pickers offer only the app's own art, not FadCam's joke icons | ICON-1 |
| `47247426330` | Avatar: a picture on every stance button, and "A new stance" creates one (PARITY 25) | AVA-1 |
| `47036521129` | Top/bottom bars keep the right inset when the phone is rotated or folded (job 19) | TAB-1 |
| `47245080622` | Studio object drawer moves into the column on a wide window instead of covering the picture | TAB-1 |
| `47190667556` | JoyBrush exports layers as a Photoshop `.psd` (JBX-19) | JoyBrush roadmap |
| `47244480322` | Studio: trim several selected objects at the playhead at once, one Undo (STU-F4) | STU-1 |
| `47245324580` | Low-bandwidth export asks for H.264 Baseline so old players open it | STU-1 |
| `47246898264` | Puppet column opens short in landscape so it does not cover the picture | TAB-1 |
| `47243940307` | Joybot stops and re-reads when the project changed under it (BOT-3) | BOT-3 |
| `47245440438` | Avatar Perform: "Turn right round" slider and finer turn pads (PARITY 36) | AVA-1 |
| `47246415752` | Avatar Perform: Show-off loop with a voice meter (PARITY 35) | AVA-1 |
| `47239981611` | One live pill in every room for a running recording or export (SHELL-20) | FILE-1 |
| `47241152686` | Brush import says plainly that a picture is not a brush file | JoyBrush roadmap |
| `47178348122` | SpriteLab key eyedropper samples the pixel actually under the finger after reorder/nudge | ANI-1 |
| `47179100287` | Library: a sprite clip loops its frames on its card | ANI-1 |
| `47167592379` | JoyBrush: moving the symmetry line is one Undo step (JBX-04) | JoyBrush roadmap |
| `47164196223` | Joybot: a model for each kind of step (BOT-4) | BOT-4 |

### M2 One front door: the lobby and first run (the owner's biggest worry)

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [DOOR-1](jobs/DOOR-1_feature_map_audit.md) | Map every feature to the path a user takes to reach it; find the dead ends, the hidden pockets and the FadCam-shaped routes | ✅ report written 10-28, lead to review | Sonnet Worker 1 | [tasks/audits/feature_reach_20261028.md](audits/feature_reach_20261028.md) | 10-28 |
| [DOOR-2](jobs/DOOR-2_lobby_landing.md) | The lobby: clear at a glance whether you are here to draw, edit, visualise, animate or record; every room and button honest | ⬜ design can start; build after M1; recents with sheets, characters and looks built 11-04 (compiled, lobby not regressed on the Note 9, new cards not yet seen); 11-13 honesty pass landed (0c5a597dc): floor words go where they say, stat line opens Space, heroes move (owner request); tablet landscape findings listed in the card | open | Mix-and-match design page; open a sprite sheet and look for its lobby card; owner call: cap recents at 10 or a slot per kind | 11-14 |
| [DOOR-3](jobs/DOOR-3_first_run.md) | First run: intro, permissions asked where they are used, folder step, a demo project | ⬜; 11-13: the folder step was skipped on Android 11+ (the picker lookup was empty under targetSdk 36); fixed in 0c5a597dc by declaring it in the manifest, found on the Android 15 test tablet; not re-seen after the fix by this lane | open | Needs S5 for the copy | 11-13 |
| [DOOR-4](jobs/DOOR-4_interwoven.md) | Wings that hand work to each other (JoyBrush to an existing Studio project, VisLab and Studio, SpriteLab, the Library showing everything) | ⬜ partly built | open | Inventory from DOOR-1, then one flow at a time | 10-27 |

### M3 Free of FadCam

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [FREE-1](jobs/FREE-1_fadcam_inventory.md) | Inventory every FadCam-derived part and decide for each: rebuild clean, replace, or cut | 🟡 inventory done 10-28 ([report](audits/fadcam_inventory_20261028.md)): ~160,500 FadCam lines left, 37% of the app module; JoyBrush, VisLab, lobby, Library, Settings hub have none | lead | No-loss map 11-04: gaps 1-7 closed or pending checks (location row, Library Save/Open in Studio/Details/sub-filter/multi-select, Tips); phone still owes Save to gallery, Details, batch actions; then cut cloud/promo, replace classic Records/Trash/Studio list | 11-04 |
| [FREE-2](jobs/FREE-2_names_and_ids.md) | Names: app ID, package names, folder names on the phone ("FadCam" folders), watermark, translations | ⛔ S1 | lead | After S1 | 10-27 |
| [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | Fold FadCam's features in under Joy Creator names: Remote Studio, multi-camera, Smart Detection, auto-markers, Story Board, Annotation | ⬜ planned (owner direction 10-17, 10-28); 11-13 names landed: Remote Studio, Detect (0c5a597dc) | open | Agree the order with the owner | 11-14 |

### M4 Show it

| ID | Job | State | Owner | Next step | Checked |
|---|---|---|---|---|---|
| [SHOW-1](jobs/SHOW-1_play_build.md) | Play build: remove the disguise icons, the accessibility screenshot service, all-files storage access, cloud and streaming | 🟡 | Play build lane | Candidate signed bundle built and Note 9 smoke-tested (145 MB download, 21/21 aligned); upload bundle after the detector switch lands; owner: S1 app ID, key backup, Play account | 11-14 |
| [SHOW-2](jobs/SHOW-2_store_and_legal.md) | Store and legal: privacy policy hosted, README, listing, closed test | ⛔ S4, S6 | owner + lead | | 10-27 |
| [SHOW-3](jobs/SHOW-3_website_and_demos.md) | Website, screenshots, demo video, recordings of building things | 🔨 first draft built 11-23 | open | Draft site in `docs/` (home, 8 room pages, contact, privacy; built by `tools/make_site.py` from `tools/site_pages.py`). Placeholders: sizzle video, screenshots, Play link, contact email. Owner has not seen it | 11-23 |

---

## After launch (ordered by current thinking; reorder freely)

Carried from the 10-15 roadmap ([archive](archive/ROADMAP_20261015.md)); not jobs yet.

- [WATER-CARRY](jobs/WATER-CARRY_brush_water_between_strokes.md): brush water that carries between strokes. **Parked 12-04**: the owner's refill-on-lift water gauge (UI-JBRAND) is the default; reopen only if he misses the run-down feel
- Video generation (prompt, background job, cost confirm, lands on the timeline)
- Sprite read-back: saved animations as chips, cell names on chips, a sheet library across projects (STATE §9 #11–13)
- Semantic cells in the AI toolkit
- Pack manager, theme packs, template gallery
- Automatic lip sync; live-performance polish; bend on sprites
- Lecture mode; multi-camera (composed-frame vision was built 10-24: Joybot's `look`, 95c7cd868)
- Supporter tier via Play Billing; F-Droid
- **Joybot the brush maker** (owner, 2026-11-11): Joybot builds new JoyBrush brushes and edits yours "like a pro",
  through an AI skill of his own (he knows every brush setting and what it does to a mark, and tries the brush before
  he hands it over). **Only after** the base brushes are perfected and there is a whole library of them to start from.
  Not a job yet; when it becomes one it joins the Joybot lane (BOT-4's JoyBrush reach).
- **Restored 10-28** (dropped from the list when the roadmap was rewritten 10-27; checked in code 10-28):
  project sizes in the project list (not built); luma key (spec only, STATE §2; chroma key exists);
  community pack index (not built); automated tests for the Studio app module (none; JoyBrush and the
  JVM harness have them); mesh warp shown to users (built and device-verified 09-10; whether it is still
  hidden is unchecked); Remote is a **launch** feature (owner 10-17), folded in as Remote Studio: job FOLD-1;
  AI proposal tools for audio clips (built for video; audio is refused with a reason).
  **Small ones may move before launch** if they fit a job already open (project sizes → FILE-1; mesh warp → STU-1).

**Parked on purpose:** on-device LLM, hosted AI credits, native plugins, music generation, iOS,
any subscription, any advert, any export paywall, any watermark.

---

## From the plans ledger: the top 25, given homes (10-28)

The full list (106 plans and ideas, 94 rulings) is in [`FUTURE_PLANS.md`](FUTURE_PLANS.md). These are the ones most at risk:

| # | Plan | Home |
|---|---|---|
| 1 | Remote and Smart Detection are launch features (owner 10-17) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md); S20 corrected |
| 2 | Play's 200 MB app-size limit: measure what the app bundles | [SHOW-1](jobs/SHOW-1_play_build.md) |
| 3 | Story Board (the forensics evidence board, reskinned: sequence clips, hand a rough cut to Studio) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 4 | Auto-markers from motion/noise on long recordings (timeline marks now exist to receive them) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 5 | Re-run the 41-check device sweep (14 features never looked at) | [STU-1](jobs/STU-1_studio_phone_backlog.md), [HYG-5](jobs/HYG-5_state_sync.md) |
| 6 | The 09-22 nav spec: search palette, live strip, hold-to-fan floor ([`NAV_SPEC.md`](NAV_SPEC.md), [`NAV_PLAN.md`](NAV_PLAN.md)) | [DOOR-2](jobs/DOOR-2_lobby_landing.md) |
| 7 | Pack folder contract (before launch; the pack manager comes after): **done 11-24**, [contract](jobs/PACK-1_joypacks.md) and `PackFolders` helpers with tests | [FILE-1](jobs/FILE-1_folder_leftovers.md) |
| 8 | Sprites get a row in Add asset | [ANI-1](jobs/ANI-1_puppets_and_sprites.md) |
| 9 | App-wide hover-label sweep | [UI-1](jobs/UI-1_app_ui_leftovers.md) |
| 10 | A remote phone as a second camera (multicam) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 11 | JoyBrush puppet and character boards (JB-7.01–7.04) | JoyBrush roadmap (message to the JoyBrush lane) |
| 12 | Studio primitives: path object, text on a path, per-letter channels, motion paths | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 13 | One authority for timeline time to source time (four copies disagree) | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 14 | One snapping authority, app-wide | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |
| 15 | Business: letter to the FadCam author, our own donation links, trademark search, store listing still says FadCam | [SHOW-2](jobs/SHOW-2_store_and_legal.md) |
| 16 | 24 owner decisions owed beyond S1–S20 | [`FUTURE_PLANS.md` §2.12](FUTURE_PLANS.md); the lead brings them to the owner a few at a time |
| 17 | Hide unproven 🟡 features from the launch UI | [SHOW-1](jobs/SHOW-1_play_build.md) |
| 18 | Dual-stream recording finish (the webcam file never rolls over on long recordings) | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) |
| 19 | ~~A video row's own audio sub-drawer~~ already built (07-11, `a91b01921`; owner 10-28) | done |
| 20 | Tablet layouts | [UI-1](jobs/UI-1_app_ui_leftovers.md) |
| 21 | VisLab element packs from other people | VisLab roadmap |
| 22 | Joybot inbox extras (skins, launch buttons, prompt packing, notices, per-project log) | Joybot lane (BOT-4) |
| 23 | Paste a picture from the clipboard (the third "way in") | [FILE-1](jobs/FILE-1_folder_leftovers.md) |
| 24 | Annotation becomes a JoyBrush layer | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md); JoyBrush roadmap |
| 25 | Export speed: the one-pass GPU stage, "one tap, fast" | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) |

---

## Keeping this true (every agent, every harness)

1. **Update as you go, not at the end.** Every milestone in your job (a spec written, a build passing, a
   phone test, a merge) updates your job card, and the job's row here if its state changed. The detail
   goes in the card and its handoff; this page gets one line.
2. **A job is not done until STATE.md says so.** Your last step is always the STATE row: what the user
   gets, where they find it, its proof level, and its help mapping. No STATE row means not done.
3. **Edit rows, never whole files.** Never paste an older copy of this page over a newer one. If your
   push conflicts here, keep both changes.
4. **Check before you claim.** Before you call something open, missing or broken, check the date of
   your source and the current code. Old lists (todo.md, INBOX.md, LANES.md, old handoffs) are history,
   not a queue.
5. **Contradictions get fixed, not followed.** If two documents disagree, the code and git win; fix
   the document that is wrong, and say so in your report.
6. **New ideas go to [INBOX.md](INBOX.md)**, not into new spec files or new rows. The lead promotes them.
7. **A new job gets a card** from [`jobs/_TEMPLATE.md`](jobs/_TEMPLATE.md) and a row here. Specs and
8. **A plan never just disappears.** Before removing, cutting or parking anything, search [`FUTURE_PLANS.md`](FUTURE_PLANS.md),
   the OWNER DECISIONS sections and `DESIGN_JOY_CREATOR.md` for it and quote what was ruled. When a plan leaves this page,
   its row moves to `FUTURE_PLANS.md` with the reason.
   handoffs hang off the card, never off this page.

- [STU-VOICE · One-tap cached dialogue cleanup](jobs/STU-VOICE_note9_cleanup.md) is on the audio review branch. Note 9 and listening checks remain open.
## Suite performance and stability review

| Job | State | Evidence |
|---|---|---|
| PERF-4 | Audit delivered November 19 · 20 ranked findings, runtime follow-up open | [Audit card](jobs/PERF-4_suite_audit.md) |
