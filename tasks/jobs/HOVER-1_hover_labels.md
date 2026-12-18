# HOVER-1: every button gets a hover label (owner rule; queue job 1)

Branch `claude/hover-labels-8c53af`. Parent: [BOT-2](BOT-2_joybot_everywhere.md).

## How it is done (one way)
`ui/faditor/util/HoverLabels`: a tappable view with a spoken name (content description) and no hover label gets that name
as its hover label (Android 8+). It was switched on in two rooms only (Studio, SpriteLab). **Now
`HoverLabels.installEverywhere(app)` runs from `FadCamApplication.onCreate`**, so every activity in the process
(lobby, Studio, JoyBrush, VisLab, TextLab, SpriteLab, Library, Capture, Settings, Joybot chat, Avatar) is covered, and
views built later (drawers, fragments) are covered by the throttled layout pass.

## Inventory (layouts, by script `tools/check_hover_labels.py`)
Clickable image buttons with no name at all were six: player back, watch-player play/pause, and the close X of the
home, lab, records sidebars and the mini-app sheet. All six now have a name (strings `close`, `back`,
`watch_play_pause_cd`). The script now reports 0 and fails the build step if one comes back.

## Owed (not yet done)
- (Done 11-23) Code-built icon views: `tools/scan_hover_code.py` lists click-listened views with no name in their file (skips Avatar and motion-blur paths). 50 hits, nearly all text rows or already named through the Kit/label helpers; the one real gap, the Debug log's Previous/Next arrows, is named. Custom-drawn canvas views with their own touch handling (JoyBrush brush/layer panels, timeline) are not views with listeners and stay owed to a phone hover check.
- Dialogs and popup windows are separate windows. 11-24: DialogFragments and bottom sheets (about 52 in the app) are now watched too (`HoverLabels.watchDialogFragments`, cloud build run 45415134938 green). Plain `Dialog`/`AlertDialog` and `PopupWindow`s (lane menu, pickers) are still not covered.
- JoyBrush engine/canvas custom views, Avatar/FACE and STU-7 files were not touched (claimed on BOARD).
- Avatar Studio (`tools/avatarlab/**`, `tasks/avatar/**`, the avatar room classes, the lobby Avatar door): not touched, per the
  command session 11-23. Buttons there are owed their own pass after that lane lands; the global install already labels any that carry a name. Phone: the Avatar slice-1 lane holds the Note 9 lock, so the phone check waits.
- Phone check (hover event on the Note 9) owed; cloud build result recorded below.

## Done log
- 11-23: global install + six layout names + host check. Cloud build run 45296875486 green (defaultDebug, 11-23).
- 11-23: debug-log arrows named; merged and landed on joy-creator. Scanner added.

## Note 9 check 11-23 (build df093b915, agent)
- **Hover label seen:** a long press on the lobby's search icon shows "Search everything" (`tasks/screens/hover1-20261123/longpress_search.png`). Android shows the same label for a hover; the Note 9 (Android 10) cannot be given an injected hover (`input motionevent` does not exist there), so a real mouse or S Pen look is still owed.
- One more long press in the lobby's top right opened Recently deleted (which purges items older than 30 days by design, toast "5 old items were deleted for good") on the Note 9 sandbox: nothing of mine was deleted, but I did not know which control I had hit. Shot `longpress_export.png`.
- **Owed:** tick-box screenshots on a few screens; a hover look with a real mouse; other rooms' labels by long press.

## 12-05 sweep finished (code-built buttons)
- Batch 1 (`2cf74d17d`, on joy-creator): swatches, TextLab export, forensics bars, share scrim, gesture tip, volume icon, colour picker.
- Batch 2 (this commit): the remaining 36 views, text buttons get a plain English label string; rows and containers get a tooltip so TalkBack still reads their child text.
- Coverage: `python -B tools/check_hover_code.py` failed on 36 before the batch and passes at 0 now. It fails on any new click-listened view built in code with no name or tooltip.
- Owed: Note 9 long-press sample in each room (phone unplugged 12-05; the owner approved this step, the landing does not wait on it); plain Dialog and PopupWindow menus; custom-drawn canvas views (JoyBrush).

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator: press-and-hold shows the label in the lobby, Studio, VisLab, TextLab, JoyBrush, Library, Capture, Avatar and Joybot's chat (run 48100626380, [shots](../screens/phone-sweep-20261208/hover_1.jpg)).
- Seen: JoyBrush's Opacity control shows no label on a hold (it is a drag control); Studio's magnet opens its settings on a hold, as its label says. S Pen or mouse hover is still owed on a phone.

## 12-09 HOV-b landed (d263cb9cb)
Plain Dialog and PopupWindow hover labels: HoverLabels.watch(Dialog/PopupWindow), all JoyDialog dialogs, Studio pop-ups (Ease, Text animation, Image preset, Blend, Pivot, Timeline marks, Link tool, Look sliders), TextLab dialogs, Avatar pop-ups. Gate and cloud build green. Owed after the rush: a real mouse / S Pen hover check on a phone; the ~20 other plain AlertDialog/PopupMenu sites (RecordsAdapter, Trash sheets, FxPanel popup menus, SpritePalettePanel, VisLab sheets, fadrec); custom-drawn canvas controls (JoyBrush panels, timeline). HOV-b stays open on the ledger.

## 12-10 HOV-b rest (room-sweep worker)
- **Red gate fixed:** Studio's edit-word sheet "Bold in captions" label (tappable, unnamed) now has its label.
- **Icon-glyph buttons:** the layout check read a symbol-font ligature ("undo", "delete_sweep") as a name, so 49 icon-only
  TextView buttons slipped through. `tools/check_hover_labels.py` now fails on them (fail-first: 49 on the old tree, 0 now)
  and all 49 are named (`values/strings_annotation_hover.xml`, plus existing words): the drawing-over-recording toolbar
  (undo, redo, pages, layers, clear, colour, the small bar's record/pause/webcam/turn/full), its layer and page panels
  and rows (drag, rename, delete, visibility, lock, pin, add, smaller, close), the floating webcam (smaller, lens,
  front/back, avatar, background, turn, both mirrors, close), the QR gallery button, the mini editor's choose bar.
- **Windows no activity owns:** the drawing toolbar and its arrow are service overlays, which `installEverywhere` never
  sees: `AnnotationService` now watches both, and its project list. Also watched: the pivot pop-over, the Settings
  mode pop-up, the search palette.
- Plain AlertDialog / PopupMenu with text-only rows need nothing (text is its own name; `fill` only copies names).
- Proof: hover checks ok 0 / ok 0; cloud debug build 48647304936 green. Owed: S Pen / mouse hover on a phone over the drawing
  toolbar; custom-drawn canvas controls (JoyBrush engine views, held by the JoyBrush lane) and Avatar canvas handles.

## 12-18 HOV-b canvas hover labels (jb-goto) — landed 84a97e468
- One shared helper `studiokit/.../HoverSpots`: a view that paints its own parts asks "what is under the pen?" on each hover
  move; while the answer is a label it is the view's tooltip, and the old tooltip comes back off the part. Touch untouched.
- Labelled: the Select box (Studio and JoyBrush) corners by role (Scale / Tilt / Free / pinned / Distort), edges, turn knob,
  the long-press ring's four options, Bend and Done pills, the bring-back ghost (`TransformHoverLabels`); JoyBrush text-layer
  words inside the box; guide ends (symmetry ends, vanishing points, ruler ends; the line itself stays quiet so a pen pausing
  by the axis is not shown one); the reference picture; puppet pins by part name; the clone source cross; the Avatar stage's
  pins by name, flip arrow, box corners, move cross, turn knob and turns-about point (`StageHoverLabels`).
- Gradient has no lasting handles (drag to lay), so nothing to label. Brush-setting editors (curves, tilt pad, tip points)
  already carried labels.
- Proof: `CanvasHoverLabelsTest` 5 checks + `BrushSettingsIconTest` (jb-android 917/0 at cfe4c5c5e); the same checks on
  joy-creator without the fix all fail (control 71eaeb42c). `StageHoverLabelsTest` (studio harness `avatar-hoverlabels`, 402/0).
- Owed: S Pen hover on a phone (owner try; scripts cannot send pen hover on the Note 9). HOV-a long-press samples: note9 1170.
- **HOV-a Note 9 (12-18, note9 1170, APK cfe4c5c5e):** a labelled button held 2.5 s in each room showed Android's label
  window (checked in the window list, picture taken while held) in the lobby, Capture, JoyBrush, Studio, Avatar, TextLab and
  VisLab. Library and Settings open over the lobby and the script picked a lobby button behind them (1170 and 1171), so those
  two are not proven yet. Pictures: [screens/hov-a-note9-20261218](../screens/hov-a-note9-20261218/). No crash.
