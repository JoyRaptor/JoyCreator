# TAB-1: Every screen size: tablets, landscape and wide screens

**Milestone:** M1 (feeds M2)  ·  **State:** 🟡 helper + simple screens built, Note 9-checked; design page with the owner  ·  **Owner:** TAB-1 sizes lane (11-14)  ·  **Checked:** 2026-11-14

## Why it matters
Owner, 11-13: the UI must be "optimized for tablets and different aspect ratios so they look awesome in
every format. Studio drawers for instance may be able to become side panels so they no longer cover the
screen when on a big enough display." Until today the app had never been opened on a tablet. On the test
tablet (Tab S8 Ultra, 1848x2960, landscape) the welcome screen is a phone layout stretched wide: the top
two-thirds empty, one button across the whole width.

## Done when
- [ ] Every screen is checked at four sizes and listed with a screenshot each: phone portrait (the Note 9),
      phone landscape, tablet landscape, tablet portrait. Split-screen and a folded phone are noted where cheap.
      **12-11 (TAB-c):** every room as it opens (lobby, Library, Settings, Capture, Studio, JoyBrush, VisLab,
      TextLab, Avatar) at all four sizes, cloud emulator, 36 of 36 reached: list and shots in
      [screens/sizes-20261210](../screens/sizes-20261210/README.md) (script `sizes_sweep*.sh`). Left for this
      item: drawers, sheets and dialogs inside the rooms, and the same on the real tablet.
- [ ] No screen is a stretched phone layout: content has a sensible maximum width, and wide screens use the
      extra room for something (a second column, a side panel, a larger canvas).
- [ ] Studio: on a wide enough screen a drawer opens as a side panel beside the preview, not over it.
      The phone behaviour is unchanged.
- [ ] The owner has picked the wide-screen designs from a mix-and-match page, and has seen them on the tablet.
- [x] STATE rows say which sizes each wing is proven on (12-11: STATE §10.6, from the TAB-c sweep and the device checks below).

## Rules that apply (owner rulings; check memory and FUTURE_PLANS before designing)
- Phone-first: nothing here may make the phone worse; the phone layout stays exactly as drawn.
- dp values stay as drawn: he likes the Note 9's dense look. Do not inflate sizes for big screens; use the
  room for more content, not bigger controls.
- Drawers are never opaque; Frost adds blur only. A side panel follows the same rule.
- Design choices go to him as a mix-and-match page at true size; he picks, the pick becomes the spec.
- A reworked behaviour ships beside the old one where he may want to compare.
- One mechanism, app-wide: decide by the window's width and height classes (not by "is a tablet"), in one
  shared helper, so split-screen and landscape phones get the same treatment.

## §K The owner's picks (11-15): the wide-screen spec
Picks line from the design page: `S1 C · S2 A · S3 C · S4 A · S5 B · S6 C · S7 C | J1 A · J2 A · J3 B · J4 B | L1 A · L2 A · L3 A · L4 B · L5 A`.
His notes overrule the line where they differ (S5 especially). In his words, summarised:

**Studio drawers on a wide window**
- K1. **Editing desk** (side panel, timeline full width under picture and panel) and **Tall column** (panel full
  height, timeline under the picture only) are the two everyday layouts for a tablet sideways. Both must exist and
  be one touch-friendly switch apart in Studio, and be a choice in Settings: effects work wants the tall column,
  cutting wants the wide timeline.
- K2. **Where a drawer goes follows the free space**, which comes from the project's shape against the window's
  shape: a 16:9 piece on an upright tablet leaves room below, so drawers drop down from the bottom (two can stack
  there); a 9:16 piece leaves room beside, so a side panel. Easy to change by hand, because the project decides.
- K3. **The picture moves out of the way as far as the free space allows, never shrinks; where there is no room,
  the see-through drawer overlaps it** (as the transcript panel already does). This replaces pick S5 B.
- K4. Side: right, mirrored by a left-hand switch (S1 C). Width 360 dp, the phone drawer as drawn (S2 A).
- K5. Two drawers: stacked in the one column (S3 C), with a Settings option for **one left and one right**
  (After Effects feel). Small drawers (blend mode: one line) should not waste a tall slot; tall drawers (sprite
  animation) may use the extra room.
- K6. The panel mode is a Settings switch, starting from "wide windows (840 dp and up)" (S6 C). The phone drawer
  stays the default on a phone.
- K7. Joybot's chat stands beside a drawer as the second panel (S7 C).

**JoyBrush on a tablet**
- K8. Tool rail on the left as on the phone (J1 A).
- K9. Layers: the phone's compact strip by default, but **grab its edge and pull it wider** to show each layer's
  name, opacity, lock, duplicate, delete, merge down (what a double-tap opens today); pull it down and **move it
  around**: as much room as you want for layers, never a fixed slice of the screen (J2 A + his note).
- K10. Brushes: a **side panel that can stay open**, brushes listed vertically, most recent first with **starred
  favourites always on top**, filter by category; **hold a brush to keep its settings open** in a drawer or side
  tab while painting (an option) (J3 B). Favourites-on-the-rail: my call.
- K11. Paper fills the screen or steps aside: a Settings option (J4 B; Atlas makes it matter less).

**Lobby** (L1 A · L2 A · L3 A · L4 B · L5 A for now): two columns, room names once, New buttons at phone size in a
row, recent work as one row, floor words grouped bottom left. He will rethink the lobby later: it can show all the
cool things at once and none of the options used the room well.

## §K built (11-15, branch `claude/tab1-sizes-20261114-7011d5`)
Tablet-checked 11-15 on the Tab S8 Ultra sideways (shots `tasks/screens/tab1-20261114/k_*`):
- [x] **Studio K1-K4, K6:** on a window 600 dp or wider the object drawers (Text, Image, Sprite, Audio, PiP, FX,
      Caption, Puppet: everything built on `ObjectDrawer`) stand beside the picture as the **Editing desk** (360 dp,
      from under the header to the timeline) or the **Tall column** (full height; the timeline and tool row narrow to
      the picture's side while it is open). The picture slides aside only as far as the panel covers it and its own
      room allows, never shrinks; the see-through panel overlaps the rest. **Automatic** (the default) picks beside
      or drop-down from the free room (16:9 on an upright tablet still drops down). Two header switches (beside /
      drop down; desk / tall column) and Studio Settings rows (Drawers on a wide screen: Automatic / Drop down /
      Beside; Tall column; Left-hand drawers). Source `tools/DrawerPlace` (JVM test `run-drawerplace.sh`),
      `ObjectDrawer.setSide/PlaceSwitch`, `FaditorEditorActivity.placeObjectDrawer/reflowBesidePanel`.
      Tablet: desk, column and drop-down each seen, the switches flip live.
- [x] **Lobby (L1 A, L2 A, L3 A, L4 B, L5 A):** two columns on a window 840 dp or wider (`ui/lobby/LobbyWide`, the
      same views moved); room names shown once. Tablet-seen; the once-only room names fixed after a second look
      (62f94949e; not re-seen on the tablet yet).
- [x] **JoyBrush K9:** on a window 600 dp or wider a grip on the layer column's left edge pulls it out (tap:
      out / in; drag sideways: width; drag up or down: moves it): names, opacity and blend, then hide, lock,
      duplicate, merge down, delete. Tablet: pull-out, move and hide/show each seen.
- [x] **JoyBrush K10:** on a window 840 dp or wider the brush drawer stands as a panel beside the rail that stays
      open while you work: "Mine" (starred first, then the latest picks) above the kinds, a star on every row; hold a
      brush for its settings as before. Tablet: panel, star, Mine seen. **Note 9 (548 dp):** lobby still one column; JoyBrush's layer column and brush drawer pixel-identical before/after (`note9_k_before_*` / `note9_k_after_*`, main line 4bc535455 vs this branch 62f94949e); Studio's drawer not opened there (its phone path is unchanged code).
- [x] **Studio K5 + the small top drawers** (c854aa023): on a wide window the small drawers (volume, opacity, loop,
      caption keyframes, visualizer, move, word timing) stand beside the picture too, 360 dp under the header; with
      the Text (or any object) drawer open they stack above it in the same column, or, with Studio Settings'
      **Second drawer on the other side** on, one stands left and one right and the picture centres between them
      (`DrawerPlace.sidesShift`, JVM test 21 pass). Phone and drop-down mode: untouched (one layout listener,
      returns at once under 600 dp).
- [x] **JoyBrush K10 second half:** hold a brush in the standing brush panel and its settings stand beside it,
      staying open while you paint; picking another brush moves them to that brush. Classic and Unibrush brushes
      alike (0d9b36d44: Unibrush's own sheet had opened over the panel on the tablet; `UnibrushHostController`
      got a `SettingsHost` hook). The settings' own Done / x put them away; the panel's x closes both.
- [x] **JoyBrush K11:** "Paper beside panels" in the ... menu (wide windows only, off by default): opening the
      standing panels slides the drawing aside by their width, so what lay under them shows beside them; closing
      slides it back (40530171e: a pan of the drawing's own view, so guides, symmetry, reference, Select and boards
      move with it and the paper still fills the screen. The first try narrowed the canvas instead: on the Fold the
      top icons lost their paper behind them, on the tablet the symmetry guide stayed behind).
- Checked 11-15 on the test Fold at a forced wide window (wm size 2176x1812, density 360 = 967 x 805 dp; shots
  `tasks/screens/tab1-20261114/fold-k5-*`, `fold-k10-*`, `fold-k11-*`): small drawer beside, stacked above the
  Text drawer, left/right split, settings beside the brush panel and following a new pick, paper aside on.
  (The narrowed-canvas K11 seen there was replaced by the pan, below.) Then at the Fold's own phone
  width (344 dp, size and density reset and checked): the lobby one column, Studio's Opacity drops from the top full
  width, JoyBrush's brush drawer is the old phone drawer (no Mine, no stars) (`fold-phone-*`).
  Small thing seen: Opacity's drawer is see-through by its own design, so beside the picture it reads faint.
  (The settings' two closes seen on the Fold are gone: the extra header is dropped, their own Done / x work.)
- Tablet-checked 11-15 evening at the true size (Tab S8 Ultra sideways, build 40530171e; shots `k5_tablet_*`,
  `k10_tablet_*`, `k11_tablet_*`): Volume beside the picture, stacked above the Text drawer, left/right split;
  Unibrush and classic settings beside the brush panel, following a new pick, their Done closing them; Paper
  beside panels sliding the drawing (guide and symmetry pill with it) and back exactly. Settings left as found.
- [x] Joybot's chat as a panel (K7, 12-04): see "12-04: K7 built" below.
- [~] The layer column floating anywhere (TAB-b, 12-11): hold the grip, then drag; let go within 48 dp of the right
      edge to dock. Built + jb-android 827/0 (`ColumnFloat`, `ColumnFloatTest`, fail-first shown); tablet look owed.

## What is left
- [ ] Survey: each lane lists its screens' problems on the tablet in its own card (the UI leftovers and lobby
      sessions started 11-13; Studio, JoyBrush, VisLab, TextLab, SpriteLab, Library, Settings to follow).
      Studio (11-13, test tablet, landscape): see [STU-4](STU-4_studio_sweep_leftovers.md) "11-13 afternoon":
      the tool row fits; text drawer rows sit over the preview's upper third; bottom sheets open only peeking;
      the floating pencil covers the first tool cell.
- [x] Shared size-class helper (11-14): `ui/size/SizeClass` (pure; AndroidX's breakpoints 600/840 wide,
      480/900 tall; JVM test `tools/jvm-harness/run-sizeclass.sh`), `WindowSize` (the window's classes, never
      "is a tablet"), `ContentColumn` (centred column measured from the view itself; keeps padding an insets
      listener sets). XML side: `values-w600dp` / `values-w840dp`, never `sw600dp` (the welcome column moved).
      **Use these for every wide-screen change** (Joybot's chat panel already plans to).
- [x] Maximum content width for the simple screens (11-14, built): Settings hub and all 19 settings pages,
      the intro's permissions and consent pages, What's New sit in a 640 dp centred column on a window wider than
      that (`ContentColumn.Page` marker, `ContentColumn.watch` in MainActivity and OnboardingActivity). The
      Library fits more cards across at phone size on a window 600 dp or more (cards >= 168 dp, list rows
      >= 360 dp); under 600 dp it keeps the phone's 2 / 1. Bottom sheets stop at 640 dp (`CustomBottomSheetStyle`
      maxWidth; the Material 3 theme already did). The folder step already had its own column (5a390fa4d).
      **Note 9 (548 dp wide at the owner's dense setting, 1127 dp sideways):** Settings and Library pixel-identical
      before/after (the only change was a "4h ago" turning "5h ago"); the first build showed 3 Library cards there, fixed by the under-600 rule and re-seen: 2 cards (`note9_after_library_projects_grid.png`). Shots
      `tasks/screens/tab1-20261114/`. **Tablet, 11-14 18:03 (sideways, 1480 dp):** Settings in a centred column, the Library 8 phone-size cards across (was 2 cards ~980 dp wide each), the Library options sheet 640 dp and centred (`tablet_land_before/after_*`). **Fold 4 (adb only, broken screen):** cover screen (344 dp) intro unchanged; the unfolded size (829 dp, `wm size`, reset after) puts the permissions page in the column; the tablet's upright size (924 dp) puts the welcome words in their 560 dp column (`fold_*`). Seen there: on a short window (690 dp tall) the permissions page's button sits over the page dots until scrolled (page height, not the column).
      **Fixed 11-14 night (da1e4b702):** sheets open to their full height on any landscape window (`values-land/sheets_tab1.xml`: the app's two sheet bases, `Base.JoySheet.MC` under `CustomBottomSheetStyle` and `Base.JoySheet.M3` via `JoySheetDialog.M3` in the Material 3 themes, get a first height larger than any screen; Material's own automatic height is window height - width x 9/16, about 60 dp on the tablet sideways). Tablet-checked: the Library options sheet and an item's sheet open fully (`tablet_land_sheet_fixed.png`, `tablet_land_item_sheet_fixed.png`). Upright windows unchanged. The intro's permissions and consent pages keep their button above the page dots on a short window (`ui/size/BarClearance`, sum `SizeClass.clearBottomPadding`, JVM-tested); Fold-checked at the short 829 x 690 dp window: the button now sits above the dots (`fold_open_sideways_intro_permissions_after.png`); the cover screen's page is pixel-identical to before (only Samsung's edge-panel handle differs). A page that already clears the dots keeps its padding.
      Open: dialog widths on the tablet not looked at.
- [x] Design page (11-14): [UI-TAB1-wide-screens.html](../design/UI-TAB1-wide-screens.html), sent to the
      orchestrator for the owner. Studio side panels S1-S7 (S7 = Joybot's chat in the same panel region, the
      owner's 11-14 ask), JoyBrush J1-J4, lobby L1-L5 (with DOOR-2). Provisional rule agreed with the Joybot sprites
      lane until he picks: 360 dp, right, full height, from 840 dp. **Waiting on his picks line.**
- [ ] Build the picked designs, wing by wing; phone-check that nothing moved on the Note 9.

## Survey notes from the UI leftovers lane (Tab S8 Ultra, 2960 x 1848, 11-13)
Shots in `tasks/screens/tablet/`.
- Onboarding welcome: phone layout stretched (words bottom-left, one full-width button, empty glow above). Fixed for width >= 600dp with a centred 560dp column; not yet seen on the tablet.
- Onboarding permissions page: rows and the "Allow what's missing" bar run the full width; text is phone-size. Needs the same column.
- Choose-a-folder screen: stock grey, unthemed, content top-left. Needs the Joy Creator look and a centred column.
- Lobby: headline strip, row of four buttons across the whole width, empty lower third.
- Lobby (11-14): the hero picture stretches the full width, Library cards sit at far left with a mostly empty right side (`ui1_tablet_lobby2_20261114.png`).
- What's New (11-14): text hugs the left third, "Got it" is a full-width bar; needs a centred column (`ui1_tablet_whats_new_20261114.png`).
- Settings hub: rows run edge to edge (2900 px wide); tab chips and search bar fine.

## Files and traps
- Studio drawers: `app/.../ui/faditor/**` (ObjectDrawer, TextOverlayDrawer and their Kit); the editor is one
  ~36k-line activity: add the panel host beside the existing drawer host, do not rewrite the drawers.
- The tablet is on Wi-Fi debugging (`PHONE_SLOT=tablet`); its rotation is locked to landscape by the owner:
  do not change it. Tablet portrait needs him to turn it.

## 11-24 wide-screen check of rooms added since 11-15, from the code (hover-1 lane; not seen on a tablet)
- **Studio effect picker** (`FxPanel.addRow`, tiles from `FxSwatchViews.tile`): three tiles per row, each a fixed square (`side` x `side`), grouped by family. Fixed-size tiles never stretch, so on a wide drawer the grid keeps its size and leaves empty space at the right; nothing overlaps or breaks. A wide-screen upgrade (more tiles per row from the drawer's width via `WindowSize`) is a design choice, not a fault: owner pick, owed.
- **Part pickers** (`PartThumbs.listAdapter`, used in AlertDialog lists in the Avatar room and the Studio editor, and the LUT panel): platform dialogs cap their own width on tablets; the thumbnails are fixed-size. No break expected.
- **Detect moments** and the **path options** screen: not built (a model and a hidden switch only), so nothing to check. Re-check when their screens exist.
- Result: no layout fix needed. The tablet look (checked on the test tablet before) is still owed for these three.

## 12-04: K7 built, Joybot's chat as a panel
- [x] Where (`lobby/arrival/ChatPlace`, pure; JVM `tools/jvm-harness/run-chatplace.sh`, 33 checks, 19 failed first
      against a stub): under 600 dp wide nothing changes. Wider and sideways: 360 dp, full height, right (left with
      Studio's Left-hand drawers). Upright: along the bottom for a wide or square project or none, beside for a tall one.
- [x] It is the same chat screen (`ChatAssistantActivity`) laid out as a docked, square-edged, see-through panel, so
      one conversation, kept through turning and reopening. Joybot's settings: "The chat on a wide screen": Side panel
      (default) / Floating card (the 11-15 card).
- [x] Studio slides the picture aside only as far as the panel covers it and its room allows (never shrinks), and
      moves a drawer on that side in so the chat is the second panel (from 840 dp).
- **Limit:** over a room with work the panel is modal, as the card was (bug hunt A10): the work is seen but not
      touched, and a tap beside it closes the chat. In the lobby and Library the screen beside stays usable.
- [ ] Left, if the owner wants to work while he talks: the chat as a view inside the Studio editor. It needs the
      5300-line chat taken out of its Activity, and its Undo, Show me, bring-in and layer inserts rewired to the
      editor on screen (`AIChatState.liveEditor` covers the writes JoybotStorage makes; `DirectRunner` and the
      chat's own step list read the file).
- Checked 12-04: cloud suites on b06929aa2 (Studio 139/139, every Joybot suite); cloud emulators, phone and tablet,
      upright and sideways: runs 47407076215, 47410424542 (found a chat turned back from its own window spilling under
      the system bars; fixed dd65653eb) and 47411639451 (fix seen, the new setting seen, an Opacity drawer moving in
      beside the chat on the sideways phone).
- [ ] Not seen: a drawer beside the chat on the tablet, a project picture with content moving aside (the demo's first
      frame is nearly black), a real tablet or phone, real Frost on a phone GPU.
- [x] Black strip (older than K7), fixed 12-04: `canvas_frame` sits inside `fx_below_group`, which was slid whole, so
      the backdrop art went along and the black canvas rect moved twice. `faditor/player/PictureShift` opens the
      group and slides its layers one by one (`run-pictureshift.sh`; 2 of 11 failed first on the old rule).
      Cloud on a2334ef2e: Studio 140/140 and Joybot suites (run 47415046303); emulator run 47415048834: on the tablet
      the art holds and fills the side the picture left. Seen there too, cause not checked: after the typed-text and
      turning steps the bar behind the timeline's drag handle shows grey (outside the preview; likely key focus).
- Emulator scripts: `joybot_panel`, `joybot_panel_more` (TextLab starves the emulator's software GPU; use Settings).

## 12-04 evening: K7b built, work beside the open chat (Studio)
**Asked (orchestrator, 12-04):** the point of a side panel is to work beside it. Built for Studio on branch
`claude/youthful-snyder-33c8cb`, landed on `joy-creator`.
- [x] **One chat, two homes.** The chat's body moved out of its Activity into `ui/faditor/ai/ChatPane` (a
      `ContextWrapper` over the room, given a view root, the extras and a `Host`: close, inRoom, afterStep, the live
      playhead and selection, hasProject). `ChatAssistantActivity` is now a 100-line host: phone upright, the floating
      card, and every room not moved yet, all as before.
- [x] **Studio holds it** when `ChatPlace.holdInRoom` (a docked panel: sideways, or an upright tablet): the chat's
      layout goes on Studio's window's top view (`FaditorEditorActivity.openChatHere` / `dropChatHere`). Studio stays
      resumed, so a tap or a scrub beside the panel works and the chat stays. Back, or Joybot's button again, closes it.
      Placement, Side panel / Floating card, the picture sliding aside without shrinking and the backdrop are the K7
      code unchanged (`standBesideChat`, `PictureShift`).
- [x] **Joybot's changes land live.** Studio never pauses, so Joybot's writes go to the open editor
      (`AIChatState.liveEditor`, one undo step per request). What `onResume` used to pick up (layer inserts, bring-ins,
      shared files, a reload of a changed file, Show me / Show me how / moments) is now `reloadIfChangedOnDisk` +
      `takeJoybotRequests`, called by onResume as before and by `pickUpFromJoybot` after each step. In the room, Show
      me, Show me how, the moments list and a bring-in keep the chat open; "open this project" for the project already
      open never stacks a second editor.
- [x] **Undo never rewrites the file under the open editor:** `DirectRunner.undo` sends the before-state to the
      editor as its own undo step when it is live (`JoybotStorage.saveAs`).
- [x] **Keyboard:** Studio's window never resizes, so `lobby/arrival/KeyboardLift` (a zero-width popup that does)
      measures it; the panel ends above it or, along the bottom, rides up (`ChatPlace.aboveKeyboard`). On a sideways
      phone Android's own keyboard fills the screen, as it did for the chat's own screen.
- [x] **The navigation bar's strip:** Studio draws under its hidden bar; the chat stays out of that strip
      (`ChatPlace.inside`). Found by the emulator: on the content view the close and send buttons, and on the upright
      tablet the typing box, sat under it.
- Tests: `run-chatplace.sh` 49 (the 33 K7 checks plus 16; each new rule failed first: 7, then 2). Cloud suites on
  a88f8a0cc: Studio 141/141 and every Joybot suite (run 47438916157). Emulator `joybot_beside` (new) and
  `joybot_panel`: runs 47430808321, 47434385177, 47438911093 and 47443067720 (close by its button, after the keyboard is put away). Sideways phone: the chat open beside the work,
  a scrub of the timeline moves the playhead 00:00 to 00:05 with the chat still open and Studio the screen in front
  (`04_after_timeline_scrub.png`); half-typed words kept through turning upright and back; Back closes the chat
  before Studio; the phone held upright still opens the chat's own screen. Tablet: placement and close seen.
- **Limits, not checked:** the upright tablet puts the panel along the bottom (the K7 rule for a wide project), which
  covers the timeline there, so working beside it means turning the tablet or choosing the floating card; the
  emulator's typing on the tablet is too slow to judge the kept words there; a real Joybot request with a model (the
  cloud has none), so "his change shows at once and undoes in one press" is from the code path, not seen; Frost in
  the room is the plain see-through panel (a still picture would go stale under live work); no real device. The
  chat's own reads of the project (`new ProjectStorage(..).load`, and `JoybotAgent.snapshot` for Review's put-back)
  read the file, which can be behind edits not yet autosaved.
- [x] **Other rooms**: built 12-05, see "12-05: K7b in every room" below. (Was: still use the chat's own screen (modal over their work): SpriteLab, VisLab, TextLab, lobby,
      Library. Each needs the same steps as Studio: a host, its onResume pick-ups called after a step, and an audit of
      what it loses or reloads while the chat is open (SpriteLab first: it can lose unsaved work).)

## 12-05: K7b in every room (SpriteLab, VisLab, TextLab, lobby, Library)
**Asked (orchestrator, 12-04):** the work beside the chat stays usable in every room, SpriteLab first. Branch
`claude/elastic-shamir-f1d86c`.
- [x] **One host for every room:** `ui/faditor/ai/RoomChat` holds the same `ChatPane` as Studio inside any room's window
      when `ChatPlace.holdInRoom` (a panel: sideways, or an upright tablet). A phone held upright and the floating card
      keep the chat's own screen. Back and his button again close it; the room's Back runs after. The room's keyboard
      rule is "adjust nothing" while it is open (the panel rides above the keyboard, `KeyboardLift`), put back after.
- [x] **Making room (owner rule: shift, never squeeze, overlap where there is no room):** a panel beside pads the room's
      tool column clear of it where at least 360 dp is left (`ChatPlace.roomInsets`), so no button sits under the panel;
      a panel below overlaps, as in Studio. SpriteLab and TextLab reflow their column; VisLab keeps the look whole under
      the see-through panel and moves only its top bar, look strip and knob drawer; the main screen (lobby, Library) moves
      its screens by margins (their padding belongs to the system bars).
- [x] **SpriteLab, never lose unsaved work:** while it is on screen it is Joybot's live editor (`AIChatState.liveEditor`,
      as Studio is): he reads the sheet as held here, unsaved edits and the typed name included, and his change lands in
      it at once, is saved, and is one undo step per request (`ai/LiveSteps`: a second write of the same request joins
      the step unless the person changed something between). Before, the chat paused the room and a reload threw away
      the undo history; on its own screen (phone upright) that old path still runs.
- [x] **VisLab and TextLab** already took his changes live into the open look (`VisLabSession`, `TextLabRoom`, one undo
      group per request); they now stay resumed beside the chat, so the look keeps playing and the knobs stay live.
- [x] **Lobby and Library:** the main screen holds one chat (`RoomChat.Holder`); the lobby reads its projects and recents
      again after each of his steps (`RoomChat.StepListener`). The Library's Joybot button is on its classic view
      (`RecordsFragment`); the new Library has none.
- Tests (each new rule failed first): `run-chatplace.sh` 57 (8 new, 3 failed on a stub), `run-livesteps.sh` 11 (9 failed
  on a stub). Emulator script `joybot_beside_rooms` with the debug build's `JoybotWriteProbe` (a broadcast makes his
  writes through `JoybotStorage` and the app tools, no model, nothing covers the room).
- RESULTS (12-05):
  - Cloud tests on 3c12c5c0a all pass (run 47492442549): jb-core 3075, androidkit 1469, jb-android 690, Studio 142/142,
    every Joybot suite. The emulator APKs came from 0c3dd1500 and a28818261.
  - SpriteLab (run 47495269710, phone sideways 2125x1080 + tablet 2560x1688): the chat opens inside the room (it stays the
    resumed screen) and the name box ends before the panel (phone 85..1566 -> 85..857). Two writes of one request land
    live; ONE press of the room's Undo brings back the name from before the request; a second request is its own step.
    Back closes the chat first. Upright: a panel below inside the room on the tablet, the chat's own screen on the phone.
  - Lobby (same run): the lobby moves aside (phone 2125 -> 1416 wide, tablet 2560 -> 1840); "Open the library" tapped
    beside the chat works with the chat still open; Back closes the chat.
  - Library, classic view (same run): Joybot's button moves clear of the panel (1983 -> 1179), the chat opens, Back
    closes it.
  - VisLab (run 47498564117, phone sideways): the chat opens inside the room (panel 1416..2125) and the top bar moves
    clear (his button 2018 -> 1214). Back closes it (the close is logged), but only after about two minutes: the
    emulator's software GPU leaves the room's main thread thousands of frames behind. Its tool calls timed out the same
    way, so the live pick of a look was not seen here (that path is older, from VisLabSession). On the tablet the
    emulator's own system died under the load (DeadSystemException; Google's services crashed too, the app did not).
    Tablet VisLab needs the Note 9.
  - TextLab (same run, tablet upright): the chat opens inside the room as a panel below (0,1296..1800,2448); Back closes
    it (logged). The live pick was not sent (the look name had an apostrophe that adb's shell broke; the script now skips
    such names). Phone: TextLab stayed upright then (TAB-d since 12-11: it turns; the chat on a sideways phone not yet seen), so it kept the chat's own screen; that run ran out of time
    first.
  - Not seen: a real model request, a real device, VisLab on a tablet.
  - The emulator proofs read the screen through the debug build's `JoybotWriteProbe` (`do=watch/joybot/state`):
    rooms that draw all the time never give uiautomator a still screen to read.

## 12-05: VisLab on wide windows (tablet, split screen, phone sideways)
**Asked (orchestrator, 12-05):** run VisLab on the tablet emulator, upright and sideways, and fix what breaks the wide
window rules. Branch `claude/vislab-tablet-3de111`.

**What was broken** (pictures `tasks/screens/tab1-vislab-20261205/`, run 47569362862): opening the editor on a tablet
sideways drew the look at 29% size above a phone drawer stretched across the whole width (39% upright, 25% on a phone
sideways); the looks and sound buttons disappeared; Joybot's chat squeezed the same drawer further.

**Now** (`vislab/room/RoomPlace`, the owner's Studio rules and Studio's own saved choice, `DrawerPlace`):
- [x] A window 600 dp or wider **never draws the look smaller**. The look fills the window, so there is nothing to slide
      into: the see-through drawer overlaps it.
- [x] Sideways: the drawer stands beside the look, 360 dp, right (Left-hand drawers moves it). **Editing desk** (under the
      top bar, looks strip whole and usable) or **Tall column** (full height, strip under the look only). Upright: a
      centred drawer along the bottom, at most 640 dp.
- [x] Two switches in the drawer's head (`PlaceButtons`, Studio's icons, ON = solid cyan): beside / along the bottom, and
      desk / column. The choice is Studio's: switching in VisLab switches Studio too, and Studio's Settings rows govern both.
- [x] Joybot's chat beside: the drawer moves in next to it. The sound-source row stops at 420 dp.
- [x] Phone held upright (under 600 dp): as before (cloud pictures before and after match).
- [x] Found in the first after pictures and fixed: tab names cut off in the side drawer; on a phone sideways the side
      system bar narrowed the drawer and left a gap beside it.
- Tests: `run-vislabplace.sh`, failing first both times (stub: 22 pass / 36 fail; the side-bar rules on ecadcec8a).
  Emulator script `vislab_wide` (the debug probe gained `do=press` and `do=views`).
- RESULTS: cloud Studio tests 154/154 on a66afc3a6 (run 47583480846); emulator tablet (1280x900 dp, upright and sideways) and phone profile, runs 47569362862 (before) and 47582106747 (after): sideways the look stays full size with the drawer 360 dp wide beside it, both switches pressed and the choice followed, Joybot's chat moves the drawer in, Back closes chat then editor; no VisLab crash. The run's one crash report is the lobby's, before and after alike (see the follow-up).
- **Limits:** the cloud tablet cannot carry a moving look (its Android system died), so the pictures are the look held
  still, at half the pixels with the same dp. Not seen: a moving look, a real tablet or the Note 9. On an upright tablet
  Joybot's chat comes along the bottom and covers the editor drawer (two bottom panels are not stacked). A phone sideways
  that is 840 dp or wider (the Note 9) now gets the side drawer instead of the shrunk picture. New strings are English only.

## 12-09: 12-03 cloud jobs proved (cloud-verify)

- [x] Bars keep their inset when rotated (run 47036521129), Studio object drawer in the column on a wide window (run 47245080622), puppet column opens short sideways (run 47246898264): cloud emulator pass, run 48231881567. [cloud-verify-20261208](../cloud-jobs/results/cloud-verify-20261208.md)

## 12-11 TAB-a: two bottom panels on an upright tablet (room-sweep) - fixed 11c2e6917
- **Was:** on an upright tablet Joybot's chat comes along the bottom and VisLab's editor drawer (also along the bottom)
  lay under it: emulator before run 48816610057, chat y 644..1220, drawer y 704..1280.
- **Fix:** `RoomChat.Room.stacksAboveBottomChat()` (default false: every other room keeps the overlap); VisLab says
  yes and gets the bottom chat's height as `makeRoom`'s bottom inset; `RoomPlace.plan(... chatBottom ...)` ends a
  drawer along the bottom at the chat's top, shortened to stay below the top bar; it slides away past the chat.
- **Proof:** `run-vislabplace.sh` 74/0 (new upright-tablet cases), 73/1 with the chat height ignored. Emulator
  `taba_stack` (tablet33 upright, half pixels as vislab_wide): after run 48817420982 PASS, drawer y 78..644 ends at the
  chat's top 644, 566 px tall; no crashes. Shots `tasks/screens/taba-stack-20261211/`.
- Left on TAB-a: the moving look on a real tablet (the cloud tablet cannot carry one).

## 12-11 TAB-a closed: a moving look on the real tablet

Queue entry `taba-vislab-moving-look2-tablet` (VisLab + SpriteLab worker; am start and label taps only): on the Tab S8, held sideways (never rotated by the test), VisLab's look moves alone, with the editor drawer open and with Joybot's chat open inside the room: 5.6%, 5.1% and 5.5% of the look's area change between shots 1.5 s apart; a shot against itself reads 0, so the rule can fail. The chat opened inside VisLab (the room stayed in front); the drawer moved in beside it and overlapped the look without shrinking it. Pictures: `tasks/screens/tab1-vislab-20261205/tabS8-moving-drawer.jpg`, `tabS8-moving-chat.jpg`. Not seen: upright on the real tablet.

## 12-23: Studio walked on a tablet and on a sideways phone (ux-grp-build), landed 9f8611e84

By thumb and pen, with a long project name and big text; pictures looked at. Fixed:
- Typing a title on a sideways phone put a white page over the whole film; the film and the drawer now stay in sight.
- The video over the film was missing from the small picture, and Bend lay on it.
- The Transitions bar shrank the picture. Drawers stand beside the small picture and no longer cover it.
- Text's tabs and the close buttons of Text and Sound ran off the side panel. Snap to beats had no name.
- The whole name line takes the tap that renames. A double tap on a small object's handle opens its drawer.
- "1 objects selected" says "1 object". The two older walks that opened a menu by holding use More.

[Before and after](../screens/studio-wide-20261223/sideways_before_after.png). Walks: `tools/cloud/emulator/stwide.py`
(`stwide_side_*`, `stwide_tab_*`, `stwide_up_tools`).
- [x] TAB-f: Puppet's four buttons stand under the small picture, two by two; they lay on the very spot where pins are placed.
  [Before and now](../screens/studio-joint-20261223/puppet_sideways.png). Pins are dragged out of them and dropped back on them.
- [x] The same fault upright: the first pin made the drawer grow over the pinned picture, so a second had nowhere to go. It now
  keeps to the name, the tools and the page buttons; the rest is under MORE (`drawer_peek_rows`, `PuppetDrawerPeek.shortUpright`).
  [Before and now](../screens/studio-joint-20261223/puppet_upright_first_pin.png). Walks `stwide_up_puppet` 15 of 15,
  `stwide_side_puppet` 16 of 16 (run 51441196132).
- Seen, not chased: about a second after its first pin the picture itself can be blank on the emulator, before this work too.
- The emulator's picture sometimes freezes while a title's looks are drawn; the controls go on. A real phone does not
  (Note 9, queue 1416). Not seen on a real tablet.
