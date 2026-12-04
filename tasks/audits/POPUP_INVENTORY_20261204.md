# Everything that pops up, and where Joybot fits (2026-12-04)

For the owner and the app-wide dialog redesign (`dialog-design` session). Research only; no app code changed.

- **Read from:** `joy-creator` at `6e8c0f09c`. Line numbers are from that commit.
- **Full list, one line per pop-up with its Joybot pose:** [POPUP_INVENTORY_20261204_rows.tsv](POPUP_INVENTORY_20261204_rows.tsv)
  (2,358 lines: 2,296 reachable, 49 old or unreachable, 13 debug-only).
- **How it was made:** code reading in six sweeps, merged, duplicates removed, a sample checked back against the code.
  **Nothing was run on a phone.** A "pop-up" is one place in the code that shows something. Custom panels built from plain
  views are the easiest thing to miss, so treat counts as close, not exact. The pose and group on each line were assigned
  by keyword, so check a line before building from it.

## The answer

| | What | How many |
|---|---|---|
| ✅ | Windows where an animation he **already has** fits (includes 7 tips and coach marks) | 400 |
| 🟨 | Yes/no, reset and PIN windows: a **near fit** works today; the true "hands between the buttons" move is not drawn | 56 |
| 🟦 | Little passing messages (toasts): he **cannot** be in them as they are; they need our own banner, then a still is enough | 1,308 |
| ⬜ | Tools, pickers, menus, floating windows: **leave him out** | 328 |
| 🖼️ | Notifications: a **still picture** at most | 39 |
| ❌ | Android's own screens, and notification category names: he **cannot** be there | 165 |

**Still card or loop?** On 11-14 you ruled he is never still. A still card **with hover and rings** is alive, so it meets that.
Use a loop where the picture should *do* something (export, delete, typing, search). Use a still with hover and rings
for short messages.

## Counts by type

| Type | All | Studio | JoyBrush | App shell | Avatar | SpriteLab | TextLab | VisLab |
|---|---|---|---|---|---|---|---|---|
| Yes / no confirm | 46 | 36 | 2 | 3 | 0 | 0 | 5 | 0 |
| Delete / reset / overwrite confirm | 57 | 26 | 2 | 18 | 5 | 2 | 2 | 2 |
| Choose from a list | 152 | 45 | 8 | 79 | 13 | 2 | 2 | 3 |
| Type a name, words or number | 118 | 53 | 10 | 29 | 7 | 12 | 2 | 5 |
| Warning | 14 | 7 | 0 | 4 | 1 | 2 | 0 | 0 |
| Error window | 13 | 4 | 3 | 4 | 0 | 0 | 2 | 0 |
| Notice / info / help | 52 | 11 | 0 | 38 | 2 | 1 | 0 | 0 |
| Progress / export | 39 | 20 | 8 | 8 | 0 | 2 | 1 | 0 |
| Our own permission explainer | 8 | 0 | 0 | 8 | 0 | 0 | 0 | 0 |
| Picker grid / colour | 82 | 52 | 11 | 12 | 2 | 1 | 2 | 2 |
| Tool sheet / drawer | 147 | 72 | 18 | 44 | 10 | 0 | 1 | 2 |
| Menu | 39 | 10 | 10 | 14 | 3 | 1 | 1 | 0 |
| Toast: error | 406 | 92 | 81 | 165 | 38 | 11 | 11 | 8 |
| Toast: warning | 414 | 170 | 92 | 108 | 21 | 16 | 3 | 4 |
| Toast: done | 241 | 130 | 10 | 70 | 13 | 14 | 3 | 1 |
| Toast: information | 237 | 105 | 27 | 87 | 9 | 7 | 1 | 1 |
| Message with a button (snackbar, undo card) | 10 | 6 | 2 | 1 | 0 | 1 | 0 | 0 |
| Notification (incl. 16 category names) | 55 | 16 | 0 | 36 | 0 | 0 | 0 | 3 |
| Android's own screen or prompt | 149 | 40 | 12 | 54 | 32 | 4 | 2 | 5 |
| Window over other apps | 10 | 0 | 0 | 9 | 0 | 0 | 0 | 1 |
| Tip bubble / coach mark | 7 | 4 | 1 | 2 | 0 | 0 | 0 | 0 |
| **Total** | **2,296** | 899 | 297 | 793 | 156 | 76 | 38 | 37 |

"App shell" is the lobby, capture, library, settings, trash, forensics and services.

## What Joybot has today

**40 animations** in `app/src/main/assets/joybot/` (catalogue `acts.json`; each has a way in, a loop and a way out):

- Resting: `idle`, `listen`, `listening`, `reading`, `sleeping`, `taking-notes`, `thinking-still`
- Talking and pointing: `talk` (both hands open), `present-right`, `show`, `point-left`, `point-right`, `point-down`, `double-point`, `salute`, `bow`
- Moods: `think`, `brainstorming`, `having-idea`, `confused`, `oops`, `checking-errors`, `excited`, `spin`
- Working: `work`, `joining-film`, `cutting-film`, `showcasing-video`, `inspecting-video`, `inspecting-files`, `arranging-clips`, `discarding-clip`, `comparing-videos`, `choosing-video` (A/B/C), `color-grading`, `adjusting-colors`, `painting`, `transcribing-audio`, `reading-transcript`, `checklists`
- Plus eight idle acts cut from those frames ([IDLES_20261203.md](../joybot/IDLES_20261203.md)).

**The live effects** (rules: [JOYBOT_ANIMATION_PRINCIPLES.md](../joybot/JOYBOT_ANIMATION_PRINCIPLES.md)):

| Effect | Where it lives | Ready for a dialog? |
|---|---|---|
| ✅ Hover, drift, lean, squash and stretch | `ui/lobby/JoybotBody`, inside `JoybotView` | Yes: put a `JoybotView` in the dialog |
| ✅ Faint magenta rings (every 1.1 s) and hot fast rings (every 0.26 s) | `JoybotView.drawCalmRings` (`ringsLit`) | Yes. "Red-hot" is the fast setting; stronger colour is a small tune |
| ✅ Sparks and zaps | `JoybotView` | Yes |
| 🟨 Plasma rings, sizzle, glints, light trail | GL stage `ui/lobby/arrival/stage/` (`Fx`) | Only runs while the chat opens |
| ❌ **Heat distortion** | `stage/StageRenderer.haze`, `assets/joybot/stage/haze.frag` | **Not at rest.** It bends a snapshot of the screen on that GL stage. A small resting version for dialogs is new work; measure its cost on the Note 9 |

**Where he shows up now:** lobby, chat, first-run welcome and the room-to-room hand-off (`cc/joycreator/handoff`).
None of the ordinary dialogs, error windows or toasts the sweeps read show him.

**Two build facts for the designer**
- **Size.** His packed frames are 240 px: sharp to about 92 dp on the Note 9. Only `home` has a 480 px copy.
  **Owner's ruling (12-04): use the dialog size, 104 dp, with the frames as they are; no repack for now.** His motion
  should cover the small stretch. Revisit only if he looks off on the phone (your source cells are about 418 px, so a
  sharper packing needs no new drawing).
- **JoyBrush** is a separate module and cannot use `JoybotView` directly. Its dialogs need a small bridge to the app.

## Type by type

Examples are `file:line`; full paths are in the list file. "Have" = works with today's art. "Near" = a stand-in.

### Yes / no confirm (46): he sits between the buttons

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| "This object is locked. Unlock?" | 11 | `FaditorEditorActivity.java:17733` | `talk`, then a point down at Unlock | 🟨 |
| Cost, AI and send-away questions | 2 | `ChatAssistantActivity.java:1958` | `talk` | 🟨 |
| Install or update a pack, relink done | 2 | `PackOpenActivity.java:110` | `present-right`, `bow` on yes | 🟨 |
| Every other yes / no | 31 | `FaditorEditorActivity.java:5163` | `talk` (hands spread to both sides), body leaning toward the button under your finger | 🟨 |

### Delete / reset / overwrite (57): between the buttons

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Delete, remove, empty trash, discard | 50 | `FaditorEditorActivity.java:7349`, `ChatAssistantActivity.java:2112` | `discarding-clip`: hold the clip over the bin with the "?" (cells 5 to 7). Yes drops it (8, 9); No takes it back | ✅ |
| Overwrite or replace | 3 | `FxPanel.java:1783` | `comparing-videos`: one in each hand | ✅ |
| Reset, revoke, start over | 4 | `FaditorEditorActivity.java:37015` | `confused` (open shrug) | 🟨 |

### Choose from a list (152)

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| A short fork (two or three roads) | 26 | `FaditorEditorActivity.java:11037`, `ChatAssistantActivity.java:3296` | `choosing-video` (A/B/C), lower left | ✅ |
| Pick a file, project, track, character | 76 | `ChatAssistantActivity.java:598` | `inspecting-files`, small; only when the list owns the screen | ✅ |
| Settings value lists (quality, grid, codec) | 50 | `FaditorEditorActivity.java:45174` | Nobody: he would be in the way | ⬜ |

### Type a name, words or a number (118): lower left, working while you type

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Name or rename | 51 | `FaditorEditorActivity.java:6570` | `taking-notes` | ✅ |
| Numbers and times | 50 | `FaditorEditorActivity.java:10217` | `taking-notes`, small | ✅ |
| Captions, prompts, other words | 11 | `FaditorEditorActivity.java:21114` | `transcribing-audio` (keyboard) | ✅ |
| PIN and password | 6 | `RecordsFragment.java:5240` | `salute`, on guard | 🟨 |

The keyboard covers the lower left, so here he has to ride on top of the box.

### Warning (14): lower left

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Files missing or not copied | 4 | `FaditorEditorActivity.java:7032`, `:22618` | `checking-errors` (red triangle) | ✅ |
| This phone cannot do that | 4 | `FxPanel.java:1943`, `FaceSheet.java:147` | `confused` | ✅ |
| Read-only project, unsaved sheet, privacy | 6 | `FaditorEditorActivity.java:28550`, `SpriteSheetEditorActivity.java:381` | `oops`, gently | ✅ |

### Error window (13): worried, lower left

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Export failed | 3 | `FaditorEditorActivity.java:12046`, `FaditorMiniFragment.java:1256` | `checking-errors`. Your tangled-in-film drawing (`film.png`) would be better; it is not packed | ✅ |
| Could not open, load or save | 7 | `FaditorEditorActivity.java:28591`, `JoyBrushActivity.kt:3265`, `PackOpenActivity.java:72` | `checking-errors` | ✅ |
| Others | 3 | `HomeFragment.java:2406`, `TipProfilePointEditorView.kt:124` | `oops` | ✅ |

### Notice / info / help (52): lower left

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Help and "about this" sheets | 20 | `FaditorEditorActivity.java:24742` | `reading` | ✅ |
| What is new, updates, welcome | 8 | `HomeFragment.java:1398` | `salute`, then `present-right` | ✅ |
| Results, reports, offers | 24 | `FaditorEditorActivity.java:6956` | `having-idea` or `present-right` | ✅ |

### Progress / export (39): in the corner, with film

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Export, bake, render, GIF, picture or video | 11 | `FaditorEditorActivity.java:15853`, `LookExportDialog.java:198` | `joining-film` loop (film in both hands), `cutting-film` for variety; done: `showcasing-video`, then `excited` | ✅ |
| Open, copy, import, save, restore | 16 | `FaditorEditorActivity.java:2384`, `ShareInActivity.java:111` | `inspecting-files` or `arranging-clips` | ✅ |
| Tracking, tracing, checking | 5 | `FaditorEditorActivity.java:28229` | `inspecting-video` | ✅ |
| Transcribe, audio repair | 4 | `FaditorEditorActivity.java:47506` | `transcribing-audio` | ✅ |
| AI jobs | 2 | `ChatAssistantActivity.java:419` | `work` or `think` | ✅ |
| Background delete | 1 | `RecordsFragment.java:4556` | `discarding-clip` | ✅ |

Failed: `oops`. Some of these are thin stripes or one-line toasts today (`FaditorEditorActivity.java:15915`,
`JoyBrushActivity.kt:3820`, which is JoyBrush's only sign of a board export): there is no window to put him in yet.

### Our permission explainers (8)

| Which | n | Examples | Pose | Fit |
|---|---|---|---|---|
| Microphone | 1 | `FadRecHomeFragment.java:1300` | `listening` | ✅ |
| Camera, overlay, location, your Joy Creator folder | 7 | `CaptureAccess.java:102`, `MainActivity.java:1438` | `present-right`, then point at Allow | ✅ |

### Picker grids (82), tool sheets (147), menus (39): leave him out

| Type | Examples | Why |
|---|---|---|
| Picker grid / colour | `CanvasPickerBottomSheet.java:31`, `FaditorEditorActivity.java:45286` | The pictures are the point. If you ever want him: `painting` by the colour picker |
| Tool sheet / drawer | `FaditorSettingsBottomSheet.java:37` | Tools, not messages |
| Menu | `LibraryFragment.java:433`, `RoomMenu.java:126` | Open and gone in a second |

### Toasts (1,298) and messages with a button (10)

An Android toast cannot carry an animated character. To put him in the lower left, the app needs **one banner of its own**
that replaces them. Then each is a still with hover and rings:

| Which | n | Examples | Still |
|---|---|---|---|
| Error | 406 | `AvatarRoomActivity.java:2601`, `FaditorEditorActivity.java:2056` | `oops`, or `checking-errors` for files |
| "Select something first" | 133 | `FaditorEditorActivity.java:1051` | `point-down` / `point-left` |
| Other warnings and limits | 281 | `FaditorEditorActivity.java:4002` | `confused` |
| Done | 241 | `FaditorEditorActivity.java:2113` | `bow`; exports `showcasing-video` |
| Information | 237 | `FaditorEditorActivity.java:1908` | `idle`, or no Joybot for the chatty ones |
| With a button | 10 | `FaditorEditorActivity.java:6406`, `LibraryFragment.java:352` | `point-right` at the button |

Suggestion for the designer: with this many, he should not bounce in for every one. Errors and warnings get him;
repeats stack into the same Joybot; information toasts mostly go without.

## Missing art

Draw these (your hand; never generated frames):

| Priority | What | Why | Until then |
|---|---|---|---|
| 1 | **Weighing it**: palms rising toward the lower left, then the lower right, eyes following | Your yes/no idea; 50 windows with no true fit | `talk` + lean |
| 2 | Point **down-left** and **down-right** (or a pair that may be mirrored) | Pointing at the button you should press; `point-down` is marked never-mirror | `point-down` |

Already drawn by you, **not in the app** (packing only): `presenting-player` (clapperboard and player, good for "export
done"), and the large stills `film` (tangled), `surprised`, `suggestion`, `laughing`, `asleep` in
`art/Joybot-sprite-assets/Polished character referances for generation/`.

Everything else has a loop, or a still with hover and rings is enough.

## Things that pop up that you may not know about

**Android's own windows (149 places; he cannot be inside them).** Mostly file open and save pickers, then permission
asks, share sheets, screen-recording consent, folder pickers, "delete these files?" consent, settings screens (draw over
other apps, battery) and pin-to-home-screen. Where it matters, show our own card with Joybot just before.

**Notifications (39 posts, plus 16 category names in Android settings).**
- The camera recording notification can be disguised as "System Update", "Downloading" or "Syncing Data".
- The remote web page can raise a "Security Alarm" notification on the phone.
- Joybot has two of his own: an AI job running, and "tools are open to your computer".
- Two torch notifications exist, and two categories are both called "Studio Export".

**Windows over other apps (10).** Screen annotation puts its toolbar, panels and even dialogs ("Delete All Projects?",
`AnnotationService.java:450`) on top of other apps. The webcam bubble and floating visualiser do too.

**Ones that appear on their own.**
- The "transcribe this?" question after adding video (`FaditorEditorActivity.java:52399`).
- "Analyze waveforms: Eagerly / Lazily", which cannot be dismissed without choosing (`:11037`).
- The missing-files warning shortly after opening a project (`:7032`).
- The avatar face camera's shoulder tips (`AvatarRoomActivity.java:2578`).

**Joybot's own bubbles.** The lobby line (`LobbyFragment.java:2344`), his shouts when flung (`JoybotView.java:1170`),
tip buttons in chat (`ChatAssistantActivity.java:1018`), the "double-tap to edit" card and the "show me how" rings in
Studio (`FaditorEditorActivity.java:19836`, `:1917`).

**Words that break the "never a technical error" bar.** Worth fixing during the redesign, because a worried Joybot beside
them will draw the eye:
- "Recording Failed" shows a full stack trace (`HomeFragment.java:2406`).
- "Error stop svc", "TextureView clicked! (fallback)" and raw error text appear as toasts.
- A toast ending "needs audio REORDER op" (`FaditorEditorActivity.java:43296`).
- Batch delete asks whether to "nuke these video(s) out of existence".

**Different looks to unify.** Studio's `StudioDialog` and `SheetKit`; the app shell's picker and input bottom sheets;
JoyBrush's `Popovers`, `BoardPanels` and `SelectToast`; TextLab's `TlSheet`; plus plain stock Android dialogs, old-style
progress boxes and the PIN lock library's own screens. Toasts are stock Android almost everywhere.

## Not covered

- No phone check: nothing here proves a pop-up appears, or how it looks.
- Reachability of old classic screens was judged by searching for callers only.
- Not listed: hover labels, drag read-outs, inline hint lines, controls inside a sheet, the home-screen clock widget's own
  behaviour, and permissions added by third-party libraries.
