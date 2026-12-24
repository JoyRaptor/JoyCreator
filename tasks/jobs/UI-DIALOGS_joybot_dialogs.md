# UI-DIALOGS: one look for every pop-up, with Joybot built in

**Milestone:** M1  ·  **State:** 🟡 kit in every room; typing in pop-ups and the keyboard lift fixed 12-08, all 122 real text boxes driven (table below); owner's look owed  ·  **Owner:** unclaimed  ·  **Checked:** 2026-12-08 against `origin/joy-creator`

> **Owner, 2026-12-06:** the "Avatar only until 12-11" pause is **lifted** (new account, full speed on all of Joy Creator). Any "after 11 Dec" / "after 12-11" in this card or in its side branch's resume note no longer applies: resume now. The session that held this job is gone and its BOARD claim was released; claim it afresh. Where it stopped: [move triage](../audits/MOVE_TRIAGE_20261206.md).

## 12-06 evening: Note 9 check (owed-checks session)

- ⏳ Not landed, not proven. On the Note 9 the keyboard does not open at all from robot taps in the Rename project sheet or the Export sheet, on this branch and on an older build alike (the puppet name field does open it), so the lift could not be seen. Needs a pen or finger check on the phone. (Explained and fixed on 12-07, below.)

## 12-07/08: typing in pop-ups, and the keyboard lift (done)

- ✅ **Kit pop-ups could not open the keyboard at all** (every one with a box, since 12-04). The card replaces AlertDialog's layout, so AlertDialog marked the window "no keyboard" (`FLAG_ALT_FOCUSABLE_IM`). This was the 12-06 "robot taps do not open the keyboard". `JoyDialog` takes the mark off; the transcript version menu's rename had the same mark.
- ✅ **Nothing actually lifted on Android 10.** Window dump: the layout insets never include the keyboard (bottom 95), only the visible area does (651). So the parked 12-06 lift did nothing. New `ui/dialogkit/KeyboardCover` measures the visible area; `DialogStage` (pop-ups) and `KitSheet.liftAboveKeyboard` (sheets: fragments by the start-up hook, others through `SheetKit.install` or their own call) use it.
- ✅ Banner Joybot no longer clipped, sits bottom centre (from the parked branch).
- Proof: pictures in [screens/dialog-keyboard-20261207](../screens/dialog-keyboard-20261207/); the list of all 122 boxes by container in [POPUP_TEXTBOXES_20261207](../audits/POPUP_TEXTBOXES_20261207.md); `DialogKitRoutingTest` 45/45 (the new checks failed first); cloud tests all pass on ca91cf56c; emulator script `dialog_keyboard` (+ `dialog_keyboard_real`).
- Note 9 (Samsung keyboard): the name pop-up, the four-box form and the name, number, rename, confirm and Studio sheets all open the keyboard and sit above it, upright. Sideways that phone's keyboard floats; Android tells the app nothing about a floating keyboard, so it can lie over a card's title (buttons were clear; drag it aside).
- Left: Studio's own panels and on-picture text, SpriteLab and Avatar bars, the stock pop-ups and the real rename-project / library-rename routes were not typed into one by one; Android 12+ not seen; owner's look.

## 12-08: every real route driven with the keyboard up

Rows are those of [the inventory](../audits/POPUP_TEXTBOXES_20261207.md). Upright: 117 pass, 4 not reached, 1 not seen (12-08 later, all five taken up again below). Sideways: 109 pass, 1 fail, 4 not reached, 8 not applicable.
Driven on the cloud emulator (phone shape); the Note 9 (Samsung keyboard, upright) sampled rows 13, 24, 74, 86, 115, 118.
Not driven separately: row 5's To box, row 18's trim start and end, row 36's H/S/B numbers, row 33's Every Nth and Ramp.
Shots are in `tasks/screens/dialog-keyboard-20261207/routes/`.

**Three real faults fixed:** a sheet stayed low when Android had already scrolled to the cursor (rows 60, 62, 65, 72, 74, 75);
the screen annotation text editor never opened the keyboard (122); AI settings kept Save and Cancel under it (118).

**12-08 later, leftovers on the Note 9 (build d55caa26e):** rows 14, 64, 71 and 87 pass (14 and 87 needed fixes: the collapsed-label tap, and the keyboard staying up after a pop-up closed over TextLab); row 67 is not reachable by anyone (dead code). Upright is now 122 of 122 reached or explained.

**12-24, DLG-f and KBD-r2 closed:** messages pictured on the Note 9 (queue 1454b, `tools/phone-checks/joybot/toast_joybot_look.template.ps1`), Joybot clear of the first word. The seven keyboard rows without a route: 59, 61 and 67 are gone from the app, 69 and 84 have scripts (`kbd_shell_s`, `kbd_shell_t`), 64 and 71 a test that opens their sheets (`KeyboardSheetsTest`).

**Still open (not keyboard-lift faults):** row 37 and rows 15, 16, 34 in the narrow sideways transcript panel;
export and new-project crash on the x86 emulator (FFmpegKit); Screen recording's Video Splitting switch does not save;
wrong titles on player custom sheets (78, 81, 82); unreadable titles on annotation pop-ups (120, 121); no "Save as a recipe"
card after an ordinary Joybot change (`JoybotAgent.java` near line 1150).

| # | Route | Upright | Sideways | Shots | Note |
|---|---|---|---|---|---|
| 1 | Rename project (tap title) | PASS | PASS | `row001_up.jpg` `row001_side.jpg` |  |
| 2 | Custom crop ratio (Crop > Custom) | PASS | PASS | `row002_up.jpg` `row002_side.jpg` |  |
| 3 | Export: file name | PASS | PASS | `row003_up.jpg` `row003_side.jpg` | export crashes this emulator when a sound is present, so the sound was removed for 3 to 5 |
| 4 | Export: single-frame time | PASS | PASS | `row004_up.jpg` `row004_side.jpg` |  |
| 5 | Export: range From box | PASS | PASS | `row005_up.jpg` `row005_side.jpg` |  |
| 6 | Word Sync exact start time (hold word > tap time) | PASS | PASS | `row006_up.jpg` `row006_side.jpg` |  |
| 7 | Caption track name, video clip (hold track) | PASS | PASS | `row007_up.jpg` `row007_side.jpg` |  |
| 8 | Caption track name, sound (hold track) | PASS | PASS | `row008_up.jpg` `row008_side.jpg` |  |
| 9 | Caption words per line (Fit > Words) | PASS | PASS | `row009_up.jpg` `row009_side.jpg` |  |
| 10 | Caption max lines (Fit > Max lines) | PASS | PASS | `row010_up.jpg` `row010_side.jpg` |  |
| 11 | Save caption style | PASS | PASS | `row011_up.jpg` `row011_side.jpg` |  |
| 12 | Import caption style | PASS | PASS | `row012_up.jpg` `row012_side.jpg` |  |
| 13 | Text shadow angle (title drawer > degrees) | PASS | PASS | `row013_up.jpg` `row013_side.jpg` `note9_row013.jpg` | Note 9 3 of 3; the earlier emulator fail was on the old build |
| 14 | Rename paragraph (transcript rail) | PASS (fixed) | NOT REACHED | `row014_up.jpg` `note9_row014.jpg` `note9_row014_renamed.jpg` | the dead tap was `wordAt` skipping collapsed paragraphs; a collapsed label row now opens the box. Emulator run 48226323438 and Note 9: keyboard up, Cancel/OK above it, the new name shows in the label |
| 15 | Speaker name (rail > person button) | PASS | NOT REACHED | `row015_up.jpg` `row015_side.jpg` | sideways the transcript panel is too narrow to reach it |
| 16 | Import timestamped text (hold version chip > Import) | PASS | NOT REACHED | `row016_up.jpg` `row016_side.jpg` | sideways the transcript panel is too narrow to reach it |
| 17 | Jump to time (time readout) | PASS | PASS | `row017_up.jpg` `row017_side.jpg` |  |
| 18 | Type a time (solid colour length) | PASS | PASS | `row018_up.jpg` `row018_side.jpg` |  |
| 19 | Jump to time, object menu (via cross-fade) | PASS | PASS | `row019_up.jpg` `row019_side.jpg` |  |
| 20 | Jump to time, sound drawer Move readout | PASS | PASS | `row020_up.jpg` `row020_side.jpg` |  |
| 21 | Custom canvas resolution (Canvas > Custom) | PASS | PASS | `row021_up.jpg` `row021_side.jpg` |  |
| 22 | Save filter preset | PASS | PASS | `row022_up.jpg` `row022_side.jpg` |  |
| 23 | Save FX look (Adjust > Save look) | PASS | PASS | `row023_up.jpg` `row023_side.jpg` |  |
| 24 | Rename drawer item (title drawer name) | PASS | PASS | `row024_up.jpg` `row024_side.jpg` `note9_row024.jpg` | Note 9 3 of 3; same |
| 25 | Audio level (audio drawer > value) | PASS | PASS | `row025_up.jpg` `row025_side.jpg` |  |
| 26 | Audio pan | PASS | PASS | `row026_up.jpg` `row026_side.jpg` |  |
| 27 | Audio fade seconds | PASS | PASS | `row027_up.jpg` `row027_side.jpg` |  |
| 28 | Type a property value (picture drawer > Pos X) | PASS | PASS | `row028_up.jpg` `row028_side.jpg` |  |
| 29 | Mask angle (Mask tab > rotation number) | PASS | PASS | `row029_up.jpg` `row029_side.jpg` |  |
| 30 | Rename a file (asset browser pin > folder > tap item name) | PASS | PASS | `row030_up.jpg` `row030_side.jpg` |  |
| 31 | Edit bookmark (marks popup > pencil) | PASS | PASS | `row031_up.jpg` `row031_side.jpg` |  |
| 32 | Image-sequence import (Sprites > gear > from folder) | PASS | PASS | `row032_up.jpg` `row032_side.jpg` |  |
| 33 | Sequence palette number (imported sequence > dope sheet > Set xN) | PASS | PASS | `row033_up.jpg` `row033_side.jpg` |  |
| 34 | Transcript version rename (hold chip > pencil) | PASS | NOT REACHED | `row034_up.jpg` `row034_side.jpg` | sideways the transcript panel is too narrow to reach it |
| 35 | Slide code editor (double-tap slide) | PASS | PASS | `row035_up.jpg` `row035_side.jpg` |  |
| 36 | Colour picker: type opacity | PASS | PASS | `row036_up.jpg` `row036_side.jpg` |  |
| 37 | Transcript search | PASS | FAIL | `row037_up.jpg` `row037_side.jpg` | sideways the search box is off screen even without the keyboard (layout) |
| 38 | Move drawer: go to time | PASS | PASS | `row038_up.jpg` `row038_side.jpg` |  |
| 39 | Word Sync: edit the word (hold a word in transcript) | PASS | PASS | `row039_up.jpg` `row039_side.jpg` |  |
| 40 | Puppet pin name | PASS | PASS | `row040_up.jpg` `row040_side.jpg` |  |
| 41 | On-picture text (tap words / Text tool) | PASS | PASS | `row041_up.jpg` `row041_side.jpg` | very low words only just clear; a taller keyboard could cover them |
| 42 | JoyBrush Ask Joybot box | PASS | PASS | `row042_up.jpg` `row042_side.jpg` |  |
| 43 | JoyBrush layer name | PASS | PASS | `row043_up.jpg` `row043_side.jpg` |  |
| 44 | Board size | PASS | PASS | `row044_up.jpg` `row044_side.jpg` |  |
| 45 | Board number setting (Columns) | PASS | PASS | `row045_up.jpg` `row045_side.jpg` |  |
| 46 | Board name | PASS | PASS | `row046_up.jpg` `row046_side.jpg` |  |
| 47 | Cell size | PASS | PASS | `row047_up.jpg` `row047_side.jpg` |  |
| 48 | Frame hold ticks | PASS | PASS | `row048_up.jpg` `row048_side.jpg` |  |
| 49 | Board position | PASS | PASS | `row049_up.jpg` `row049_side.jpg` |  |
| 50 | New board (name, cols, rows) | PASS | PASS | `row050_up.jpg` `row050_side.jpg` |  |
| 51 | Export frame range | PASS | PASS | `row051_up.jpg` `row051_side.jpg` |  |
| 52 | Save as new brush | PASS | PASS | `row052_up.jpg` `row052_side.jpg` |  |
| 53 | Rename drawing | PASS | PASS | `row053_up.jpg` `row053_side.jpg` |  |
| 54 | Library search | PASS | PASS | `row054_up.jpg` `row054_side.jpg` |  |
| 55 | Rename library item (a project) | PASS | PASS | `row055_up.jpg` `row055_side.jpg` |  |
| 56 | Settings search | PASS | PASS | `row056_up.jpg` `row056_side.jpg` |  |
| 57 | Debug log search | PASS | PASS | `row057_up.jpg` `row057_side.jpg` |  |
| 58 | Custom notification title and text | PASS | PASS | `row058_up.jpg` `row058_side.jpg` |  |
| 59 | Battery info two numbers | PASS | PASS | `row059_up.jpg` `row059_side.jpg` |  |
| 60 | Rename recording | PASS (fixed) | PASS | `row060_up.jpg` `row060_side.jpg` `rows060_065_072_074_after.jpg` | sheet stayed low on some opens; 14 of 14 opens good after |
| 61 | Remote access password | PASS | PASS | `row061_up.jpg` `row061_side.jpg` |  |
| 62 | Rename app shortcut | PASS (fixed) | PASS | `row062_up.jpg` `row062_side.jpg` `rows062_075_after.jpg` | same; 12 of 12 opens good after |
| 63 | Custom watermark text | PASS | PASS | `row063_up.jpg` `row063_side.jpg` |  |
| 64 | Torch custom timer | PASS | n/a | `note9_row064.jpg` | Note 9, torch on, Auto-off Timer > Custom Duration > Seconds: keyboard up, box and Apply above it |
| 65 | Rename recording (watch screen) | PASS (fixed) | PASS | `row065_up.jpg` `row065_side.jpg` `rows060_065_072_074_after.jpg` | sheet stayed low on some opens; 14 of 14 opens good after |
| 66 | Delete all videos (type DELETE) | PASS | PASS | `row066_up.jpg` `row066_side.jpg` |  |
| 67 | Delete all, options sheet | NOT REACHABLE (dead code) | n/a | `row067_up.jpg` | `RecordsOptionsBottomSheet` is never created anywhere in the app (no Java, Kotlin or layout names it), so no user can open it; if it is ever wired in, re-check |
| 68 | Delete from trash (type DELETE) | PASS | PASS | `row068_up.jpg` `row068_side.jpg` |  |
| 69 | Empty trash (type DELETE) | PASS | PASS | `row069_up.jpg` `row069_side.jpg` |  |
| 70 | Reset all preferences (type DELETE) | PASS | PASS | `row070_up.jpg` `row070_side.jpg` |  |
| 71 | Dual camera PiP margin | PASS | n/a | `note9_row071.jpg` | Note 9: Recording > Camera video > Camera > Dual (PiP) > PiP Margin: keyboard up, OK and Cancel above it (camera setting put back to Back) |
| 72 | Screen-record bitrate | PASS (fixed) | PASS | `row072_up.jpg` `row072_side.jpg` `rows060_065_072_074_after.jpg` | sheet stayed low on some opens; 14 of 14 opens good after |
| 73 | Screen-record split size | PASS | PASS | `row073_up.jpg` `row073_side.jpg` |  |
| 74 | Audio bitrate | PASS (fixed) | PASS | `row074_up.jpg` `row074_side.jpg` `rows060_065_072_074_after.jpg` `note9_row074.jpg` | same; Note 9 3 of 3 |
| 75 | Motion Lab custom value | PASS (fixed) | PASS | `row075_up.jpg` `row075_side.jpg` `rows062_075_after.jpg` | same; 12 of 12 opens good after |
| 76 | Video bitrate custom | PASS | PASS | `row076_up.jpg` `row076_side.jpg` |  |
| 77 | Video split size custom | PASS | PASS | `row077_up.jpg` `row077_side.jpg` |  |
| 78 | Player settings: hide-controls delay | PASS | PASS | `row078_up.jpg` `row078_side.jpg` |  |
| 79 | Player settings: background timer | PASS | PASS | `row079_up.jpg` `row079_side.jpg` |  |
| 80 | Player settings: seek amount | PASS | PASS | `row080_up.jpg` `row080_side.jpg` |  |
| 81 | In-player: background timer | PASS | PASS | `row081_up.jpg` `row081_side.jpg` |  |
| 82 | In-player: hide-controls delay | PASS | PASS | `row082_up.jpg` `row082_side.jpg` |  |
| 83 | In-player: seek amount | PASS | PASS | `row083_up.jpg` `row083_side.jpg` |  |
| 84 | Name new multi-clip project | PASS | PASS | `row084_up.jpg` `row084_side.jpg` |  |
| 85 | TextLab: the words box | PASS | n/a | `row085_up.jpg` |  |
| 86 | TextLab: save as a new look | PASS | n/a | `row086_up.jpg` `note9_row086.jpg` | Note 9; the emulator screen froze on TextLab |
| 87 | TextLab: rename look | PASS (fixed) | n/a | `note9_row087.jpg` `note9_row087_keyboard_left_up_before.jpg` `note9_row087_cancel_after.jpg` | Note 9: title tap and the menu's Rename both open it with the keyboard up and the box above it. Found: after Cancel the keyboard stayed up over TextLab (its words box keeps focus); pop-ups now hide their keyboard when they close, and Cancel leaves it closed |
| 88 | TextLab: colour hex box | PASS | n/a | `row088_up.jpg` |  |
| 89 | VisLab: your own words | PASS | PASS | `row089_up.jpg` `row089_side.jpg` |  |
| 90 | VisLab: save as a part | PASS | PASS | `row090_up.jpg` `row090_side.jpg` |  |
| 91 | VisLab: duplicate look | PASS | PASS | `row091_up.jpg` `row091_side.jpg` |  |
| 92 | VisLab: rename look | PASS | PASS | `row092_up.jpg` `row092_side.jpg` |  |
| 93 | VisLab: words in a TextLab look | PASS | PASS | `row093_up.jpg` `row093_side.jpg` |  |
| 94 | Avatar: rename character (top bar) | PASS | PASS | `row094_up.jpg` `row094_side.jpg` |  |
| 95 | Avatar: new colour set name | PASS | PASS | `row095_up.jpg` `row095_side.jpg` |  |
| 96 | Avatar: rename colour set | PASS | PASS | `row096_up.jpg` `row096_side.jpg` |  |
| 97 | Avatar: shape name | PASS | PASS | `row097_up.jpg` `row097_side.jpg` |  |
| 98 | Avatar: rename part | PASS | PASS | `row098_up.jpg` `row098_side.jpg` |  |
| 99 | Avatar: stance name | PASS | PASS | `row099_up.jpg` `row099_side.jpg` |  |
| 100 | Avatar: rename character from the menu | PASS | PASS | `row100_up.jpg` `row100_side.jpg` |  |
| 101 | Avatar: rename scene | PASS | PASS | `row101_up.jpg` `row101_side.jpg` |  |
| 102 | Avatar: shot name | PASS | PASS | `row102_up.jpg` `row102_side.jpg` |  |
| 103 | Avatar: export file name | PASS | PASS | `row103_up.jpg` `row103_side.jpg` |  |
| 104 | Avatar classic: rig name | PASS | PASS | `row104_up.jpg` `row104_side.jpg` |  |
| 105 | Avatar classic: new part name | PASS | PASS | `row105_up.jpg` `row105_side.jpg` |  |
| 106 | SpriteLab: sheet name | PASS | PASS | `row106_up.jpg` `row106_side.jpg` |  |
| 107 | SpriteLab: cell name | PASS | PASS | `row107_up.jpg` `row107_side.jpg` |  |
| 108 | SpriteLab: new tag | PASS | PASS | `row108_up.jpg` `row108_side.jpg` |  |
| 109 | SpriteLab: name many cells | PASS | PASS | `row109_up.jpg` `row109_side.jpg` |  |
| 110 | SpriteLab: name this sequence | PASS | PASS | `row110_up.jpg` `row110_side.jpg` |  |
| 111 | SpriteLab: name this animation | PASS | PASS | `row111_up.jpg` `row111_side.jpg` |  |
| 112 | SpriteLab: edit clip | PASS | PASS | `row112_up.jpg` `row112_side.jpg` |  |
| 113 | SpriteLab: rename sheet | PASS | PASS | `row113_up.jpg` `row113_side.jpg` |  |
| 114 | SpriteLab: type a value | PASS | PASS | `row114_up.jpg` `row114_side.jpg` |  |
| 115 | Chat message box | PASS | PASS | `row115_up.jpg` `row115_side.jpg` `row115_avatar_up.jpg` `row115_tablet_avatar_tall.jpg` `row115_tablet_studio_tall.jpg` `note9_row115.jpg` | Note 9 good in Studio |
| 116 | Add own AI app | PASS | PASS | `row116_up.jpg` `row116_side.jpg` |  |
| 117 | Save recipe name | PASS | PASS | `row117_up.jpg` `row117_side.jpg` |  |
| 118 | AI settings | PASS (fixed) | PASS | `row118_up.jpg` `row118_side.jpg` `row118_after.jpg` `note9_row118.jpg` | Cancel and Save were under the keyboard; Note 9 good |
| 119 | Model picker search | PASS | PASS | `row119_up.jpg` `row119_side.jpg` |  |
| 120 | Annotation: rename layer and page | PASS | PASS | `row120_up.jpg` `row120_side.jpg` |  |
| 121 | Annotation: project name and description | PASS | PASS | `row121_up.jpg` `row121_side.jpg` |  |
| 122 | Annotation: text editor | PASS (fixed) | n/a | `row122_up.jpg` `row122_after.jpg` | no keyboard at all, editor never wired up; emulator only |

## Why it matters (for the user)
Every question, warning and progress box in Joy Creator looks like one studio and has Joybot in it, doing something that
fits the moment (binning the clip, taking notes while you type, joining film while it exports). Today they are a mix of
four house looks and stock Android, and Joybot is in none of them.

## Done when
- [ ] One dialog kit exists, and every route in "Routing" below draws through it. Nothing builds its own pop-up look.
- [ ] Each kind in the pose table shows its pose, place and arrival, on a phone held upright and sideways, a tablet both
      ways, and a tablet in desktop mode.
- [ ] Joybot never covers words, an icon or a button anywhere (checked with screenshots of every kind on every shape).
- [ ] Older Android (no blur) shows the solid card with the art fading at the edge, never a broken see-through card.
- [ ] Phone look on the Note 9 by the owner. Agent checks do not count as his look.
- [ ] STATE.md row (§7.5 visual system) with proof level and help mapping; roadmap row updated.

## Where it stands
- **12-05/06 pause, superseded** by the 12-07/08 section above (parked branch `claude/dialogkit-keyboard-lift` landed with it). Still open from then: the tilt pad shows through the brush-settings glass (UI-JBRAND); real paint, pressure and tilt need the owner's S Pen.
- **12-05, "Dialog kit" round 3, branch `claude/adoring-varahamihira-751009`: JoyBrush bridge (step 7) and app-shell sheets (step 3).**
  - **JoyBrush bridge.** JoyBrush cannot reach Joybot, so it has `chrome/JbPopups` (`note`, `ask` → `JbAsk`, `JbShown`) and the app installs `ui/dialogkit/JoyBrushPopups` at start-up. Messages become `JoyBanner`s (black action pill kept: Undo, Paste); questions become kit pop-ups with a kind (`JbAsk.Kind` names a `DialogKind`). A message's kind is read from its sentence (`JbNoteKind.guess`: failed + file → file error, "not … yet" → limit, "first" → select first, saved/copied → done), so the engine files held by other lanes were not touched. Routed: the room's `toast()`, canvas notices and refusals, board refusals, the select bar's notes (one guarded line in `SelectToast.show`, agreed with Select parity; notes with an action keep it), the hover label, the folder-copy notice, the "drawing didn't open" pop-up, Library (rename, delete, menu), board menus, confirms and forms (Remove is a danger pop-up), Unibrush tip texture, save-as and stabilizer. Words pass `PlainWords` first: no technical error reaches the person.
  - **Sheets.** Every slide-up sheet wears the kit's card (`KitSheet` + `KitSheetWall`: the solid wall, graffiti fading out, tab, soft shadow, 20 dp top corners). A start-up hook skins every `BottomSheetDialogFragment`; the 25 sheets that painted their own gradient now call `KitSheet.skin`; Studio's `SheetKit.sheetBackground` returns the wall (old flat look kept as `flatSheetBackground`). Always the solid card: a sheet moves under the finger and the glass is a still picture. The typing and asking sheets (name, number, reset, confirm) get Joybot perched above their top edge at the right (`KitSheet.perch`), never over words; he hides when the sheet is too tall to leave room. TextLab's `TlSheet` menus, asks and name box are kit pop-ups.
  - **Left out, on purpose:** JoyBrush's popovers and the board export sheet are tool panels in UI-JBRAND's glass (its spec: no title tab in JoyBrush; tools are not messages). The overlay dialogs over other apps and the TextLab debug screen stay stock (round 2).
  - **Proof:** failing first: jb-android run 47493465139 (the 5 new tests failed, 703 passed); host `DialogKitRoutingTest` fails 27/34 on e62d6d88c, passes 34/34 (in `run-dialogkit.sh`, studio suite). Cloud tests on f3fdd2a99 (run 47499934924): jb-android 708/708, studio 141/141 (incl. dialogkit + plain-errors), jb-core, jb-androidkit, Joybot suites pass (joybot-spriteframes and joybot-bench fail there only because this branch was 50 commits behind: the spriteframes script is newer than the branch; re-run after landing). Cloud emulator `dialog_kit_round3` (run 47500721373) on phone and tablet, upright and sideways: JoyBrush note with its Paste pill, refusal, menu (grey rows, Delete red, Cancel, no X), the didn't-open pop-up (Joybot clear, unchosen buttons black), name sheet (card + tab, Joybot perched above), picker sheet; no crash on either (the tablet job reported failure after its script ended cleanly, in the runner's teardown). Android 10, solid card only. **Limits:** inside a sheet, its own rows and buttons keep their look (only the card changed; the name sheet's Cancel/OK are still the theme's buttons). Note 9 and owner look owed.
- **12-04 (later), "Dialog kit" session, branch `claude/wizardly-wilson-b89f80`.**
  - **Lists and menus are in the kit** (`KitList`, a real `ListView`, so `getListView()` keeps working). Rows are grey full pills (`s_zinc_60`), 4 dp apart. The picked row is solid cyan with black words, and rows that lose something are red. `setItems` guesses MENU (Joybot `checklists`, 84 dp). Single and multiple choice guess SETTING_LIST (no Joybot, bare X). Lists built from an adapter or a cursor keep the old frame.
  - **Delete move-in: measured, not guessed.** Run 47430880662 took nine frames on phone and tablet and kept every pixel that moved. Beside the bottom row he reaches 62.5 dp right of the card edge. His head rises only 37.6 dp above the card bottom, not 75. So only the Delete row is beside him (`DialogGeometry.ENVELOPE_MENU`), and it moves **41 dp**, against the page's 34. **Owner's OK, 12-04: "41 is fine".**
  - **Toasts:** every room goes through `JoyToast` (`route_toasts.py`, one commit per room): Library, lobby, Settings, Avatar, TextLab, VisLab, Capture and the app shell. Services fall back to a stock toast when no screen is showing. JoyBrush is not routed yet: it is a separate Kotlin module, so it needs the step 7 bridge. A wording pass gave 52 plain-info toasts the right kind: 41 of Studio's 112 and 11 elsewhere. The rest are toggles, tips and progress messages, and plain info is honest for those.
  - **Pop-ups:** the raw AlertDialogs in Avatar, TextLab packs, Capture, Records/Trash, Settings and About now go through `StudioDialog` (danger for deletes, kinds where the guess was wrong). Old frame-restyling code that would read null views was removed. Three kinds stay stock: the dialogs that draw over other apps (`AnnotationService` and the three FadRec `*DialogActivity` overlay windows), and the TextLab debug screen.
  - **Proof:** cloud tests Studio 141/141 and every Joybot suite, on the lists commit and again on the routed head. Cloud emulator `dialog_kit`, every kind plus menu, list and multi: phone run 47433810760 and tablet run 47437040525, no crash, only Delete moved in (words at 70 dp, the other rows at 31). Library walk run 47437137199 (rename, trash, put back): no crash. Every run is Android 10, so only the solid card was seen. Check the glass on the tablet or the Note 20.
  - **Emulator script:** the phone's sideways shots now turn. The bench sets its own orientation (`--es side 1`); before, the phone's upright home screen undid the system rotation. `rotation.txt` records every shot's shape (phone side = 2220×1080).
- **12-04 kit landed ("Dialog kit" session).** `com.fadcam.ui.dialogkit`: `JoyDialogCard` (glass from a PixelCopy still
  blurred 22 dp + saturation 1.2 on Android 12+ with cross-window blur on; otherwise the solid card with the graffiti
  fading out), `CardWall` (2 dp gap + keyline, title tab), `SlantRow` + `SlantButtonDrawable` + `KitButtons` (6.5/14,
  10 dp across the seam, pill when alone, zinc not-chosen, hatched off, 14 → 12 sp then stack), `DialogJoybot` (wraps the
  real `JoybotView` through `ui/lobby/DialogActs`; pop with ring burst, hop; `setFlight()` hook for BOT-5), `DialogKind`
  (the pose table), `DialogStage` (screen shapes, insets, tap-outside), `JoyDialog` + `JoyDialogBuilder` (still an
  `AlertDialog`; `getButton`, show listeners, setTitle/setMessage keep working), `JoyBanner` + `JoyToast` (our toast:
  glass card with its tab, black Undo pill, Joybot for errors and warnings), Rings Faint ⇄ Red-hot in
  `ArrivalSettings` (stored; JoybotView reading it is BOT-5's).
- **Routing now:** every `StudioDialog.builder/danger/dangerNeutral` call draws through the kit (kind guessed: danger =
  delete, two buttons = yes/no, three = fork, a typing box = name, else notice without Joybot; callers may add
  `.kind(...)`). Lists, single/multiple choice and custom titles still take the old Studio frame (fallback only).
  Studio's 505 toasts (15 files under `ui/faditor`) go through `JoyToast`, kinds matched to the inventory by what they
  say (`tools/dialogkit/route_toasts.py`); stored `Toast` variables stay stock.
- **Measured, not guessed:** JoybotView fits his body to the whole view and acts move him, so clearances use a measured
  envelope (`DialogGeometry.ENVELOPE`), not `acts.json` focus (the first build had him over words on the emulator).
- **Proof:** `run-dialogkit.sh` 344 checks with positive controls (in `run-studio-all`); cloud tests Studio 139/139,
  Joybot 8/8 suites, jb-core 3075; cloud emulator `dialog_kit` (phone + tablet, every kind) runs 47408764901,
  47411412027, 47414383214: no crash, words and buttons clear of Joybot. The emulator is API 29, so only the SOLID
  card was seen; glass is unseen anywhere. Phone sideways shots did not rotate (script; tablet rotates).
- Options page, round 4, with all his notes applied: `tasks/design/DIALOG-redesign-options.html`
  (+ `tasks/design/dialog-kit/`). Published privately: https://claude.ai/artifact/JTF2j1izDp7xnSWNdJaeZK
- What exists today: [popup inventory](../audits/POPUP_INVENTORY_20261204.md). It lists 2,296 reachable pop-ups, 40 Joybot
  animations, the live effects, and what is missing.
- Branch `claude/awesome-edison-9fc0f3`. Design files only.

## §K: the owner's picks (12-04, locked)

```
UI-DIALOGS picks: direction=F; wallpaper=glass; edge=tab; behind=blur; buttons=slant; slant=fwd; chosen=full; not-chosen=zinc; switched-off=hatch; joybot=M; place=corner; motion=loop; rings=faint; joybot-arrives=weight; card-arrives=pop; round-over=6.5dp; lean=14dp; gap=10dp; delete-in=34dp
```

His line came before the gap dial. Round 5 (12-04): the "10" he meant was the gap, so **gap = 10 dp**, measured across the seam.

**12-04 follow-up:** his round-4 review undid two over-reaches. List and menu rows went back to the round-1 look, and the toast kept its tab. The page added a dial, `delete-in`, with a default of 34 dp. His round-5 notes set gap 10 dp and delete-in 34 dp, put both ring heats in Joybot's settings, and added the one-button pill and the long-label rule. The not-chosen and switched-off looks are on the page; his pick is owed.

| Part | Ruling |
|---|---|
| Card | Graffiti (`studio_backdrop_graffiti`) at about 30% on frosted glass: blur about 22 dp and saturation 1.2 over `#0D0D10` at 50%. |
| Older Android, no blur | Solid `#0D0D10` card. The graffiti sits at about 45% and fades out toward the edge (radial mask). The scrim behind gets darker instead of blurred. This is his ruling for **cards**. Drawers keep the older rule: see-through, blur only on API 31+, never solid. |
| Edge | **No keyline** (owner, 12-04: "no keyline anywhere"; it read as a plain stroke). The card's edge is the glass itself with the **soft drop shadow** JoyBrush's panels use (UI-JBRAND §K "Lift"). The 2 dp black gap goes with the keyline, since it only separated the two. A slanted title tab (magenta to violet, 132 × 9 dp, leaning 8 dp) sits on the top edge at 18 dp from the left. **Every pop-up has the tab, toasts and menus included** (owner 12-04: the toast "lost its embellishment" without it). |
| Behind | The app is dimmed (black at about 55%) and blurred about 5 dp. |
| Buttons | Slanted seams, leaning forward ( / ). Corner round-over 6.5 dp; lean 14 dp; **gap 10 dp** (owner 12-04: his "10" was the gap) **measured across the seam**, so it stays the same at any lean. Neighbours overlap by the lean, then open the gap: overlap = lean − gap × √(h² + lean²) / h. Icons never shrink. |
| One button | A pop-up with a single button ("Got it") gets a **full round-over**: a pill, radius = half its height. |
| Long labels | Padding stays (lean + 8 dp each side, clear of the slanted ends). If the words still do not fit, they shrink (`autoSizeTextType` uniform, 14 → 12 sp). If they still do not fit at 12 sp, the row stacks: each button full width, still following the slant rule. Rare on a real phone, but the page showed it on narrow cards. |
| Slant rule | A finished set is square, slant … slant, square. A progression is square at the start and slanted at the end. One direction per row (`tasks/lessons.md` 12-04; options page §2). |
| Chosen / not (option buttons) | Chosen: full gradient fill with words and icon knocked out. **Not chosen: zinc** (owner's final pick, 12-04): raised zinc `#1C1C22` fill, **no outline**, words in ink `#E4E4E7`, only the icon in the button's colour. A pair uses one colour: "No" is the zinc version of "Yes", with a green icon. This applies to option buttons and chips only. List and menu rows keep their round-1 tiles. |
| Switched off for now | A third state for a button that is temporarily unavailable, different from not chosen. **Hatched** (owner's final pick, 12-04): the button at about 62% strength with diagonal dark lines (3 dp on, 4 dp off, 135°) between its fill and its words, clipped to its slanted shape. Its hover label says why it is off. |
| List and menu rows | **As in round 1, unchanged** (owner 12-04: "keep literally everything the same except for the Delete"): grey tiles (`#1C1C22` at 60%) with no outline, **each a full pill: radius = half the row height** (owner 12-04: "those should all be at 100% round over, not square"); the picked row is solid cyan with black words. The **only** change: the row Joybot sits beside (Delete in a clip menu) moves its icon and word **34 dp** further in, so he never covers the bin (owner 12-04: "34 dp is fine, keep it"). **The rule is the clearance; 34 dp is the number that cleared him on the page.** The kit lane measured his real movement range on an emulator: at 84 dp it reaches 67 dp right of the card edge, past where the 34 dp icon sits. So the menu step measures on screen and moves the row in as far as it takes to clear him. Show the owner if that comes out much over 34. |
| Corner X | Just the X, with no circle (36 dp to tap, 18 dp to see). **Only on pop-ups that have no No or Cancel button.** On a yes/no, the X, No and tapping outside all do the same thing, so the X goes. |
| Toast Undo | A pill (full round-over). Black with a cyan outline and cyan words. Never the cloudy grey. The toast itself keeps the glass card and the title tab. |
| Joybot | Medium, 104 dp. Lower-left corner. Frame loop. Sparks and heat shimmer. Hover never stops, even when reduced motion is on (ruling of 11-14). **Ring heat is the user's choice in Joybot's own settings**: add a "Rings" choice, Faint ⇄ Red-hot, to the "How Joybot arrives" section (`ui/lobby/arrival/ArrivalSettings.java`), reached from his chat's gear and Settings › AI and Joybot. **Default Faint** (owner's final pick, 12-04). It is a sliding switch, because the two choices are equal (house rule). It applies to dialogs and to Joybot everywhere else. |
| **Joybot and words** | **He never sits in front of words, an icon or a button.** |
| Yes / no | The two buttons butt together as a finished set of two, centred. Joybot hovers **under the card**, pointing up at the joint. The card rises by about 0.9 × his size to make room. Owner 12-04: "looks good below". |
| Card arrives | Pop: scale from 0.82 with a little overshoot. |
| Joybot arrives | It depends on the size of the ask. See the arrival table below. |
| Screen shapes | On a phone held upright: full width, along the bottom (12 dp sides, 16 dp from the bottom). Wider than 600 dp: stays 440 dp wide and sits low in the middle, 44 dp up. On a phone held sideways (height 500 dp or less): 420 dp wide, 10 dp up. In desktop mode: inside the app's own window. Joybot keeps 104 dp on every screen. |

### How he arrives (by the size of the ask)

| Ask | Kinds | Arrival |
|---|---|---|
| Small | toast or banner, notice, menu, **yes/no** | **Pop** onto the card: from 0 to 118% to 100% with a ring burst. He always likes this one. |
| Typing or picking | type a name or number, choose from a list | **Hop** in from the near edge to the corner. Never on a centred Joybot: on yes/no it pulls him to one side, so yes/no pops. |
| Big | warning, error, delete, export or progress | **Flight from his button.** He starts small at his button, grows to about 300% toward the camera with trails and a whoosh, then lands in his seat. **This is the Joybot sprites session's job (BOT-5), not this one.** The page's J flight is only a stand-in, and he does not like how it is done there. Until that session lands it, big asks use Pop. |

**Hook for the flight:** the kit calls one method, roughly
`DialogJoybot.arrive(Arrival kind, Rect from /* his button, or null */, Rect seat, Runnable landed)`. When the flight
is not available, or `from` is null (no button on screen), `FLY` runs `POP`. The sprites session builds the flight
behind this method. It uses the GL stage's light trail and plasma (`ui/lobby/arrival/stage/`) and follows
[the animation principles](../joybot/JOYBOT_ANIMATION_PRINCIPLES.md) on wind-ups, arcs and growing toward you.

## The one dialog kit (plan)

Small new classes (house rule: small files), in a new package `com.fadcam.ui.dialogkit`. Legacy code stays until the
kit is definitely better.

| Class | Does |
|---|---|
| `JoyDialogCard` | The card view: glass wall plus graffiti, the older-Android fallback, gap + keyline, title tab, behind-scrim. It also handles placement for each screen shape (the rules in §K). |
| `SlantRow` | A row of buttons following the slant rule. Finished set or progression, chosen or not. It holds round-over, lean and gap measured across the seam. It extends `ui/lobby/SlantDrawable` with a round-over setting instead of the fixed 3 dp. |
| `DialogJoybot` | Wraps `JoybotView`, which keeps its hover, rings and sparks. It provides size, seat (corner / under / toast) and `arrive(…)`. **No JoybotView rewrite.** |
| `DialogKind` | An enum of the kinds in the pose table below. Each kind carries its pose, its seat, its arrival and whether it has an X. |
| `JoyBanner` | The app's own banner that replaces stock toasts, one kind at a time (see step 6). |
| `RestingHaze` | A small heat shimmer under him at rest. It is new: today haze only runs on the GL stage while the chat opens. Measure its cost on the Note 9 and keep it only if it is cheap (ambient extras stay subtle and cost no frame rate). |

### Routing: existing builders draw through the kit

| Today | Count | Route |
|---|---|---|
| `StudioDialog.builder()`, `.danger()`, `.dangerNeutral()` (Studio; returns `MaterialAlertDialogBuilder`) | 171 calls | Keep the method names. `StudioDialog.install(dialog, …)` swaps in `JoyDialogCard`, `SlantRow` buttons and `DialogJoybot`. Callers add `.kind(DialogKind.X)` one call at a time; until then a default kind (notice, without Joybot) still gets the new look. |
| `SheetKit` (Studio sheets) | about 720 lines | It already draws Studio's sheet background. Point `sheetBackground()` at the card's wall and edge. Sheets that are tools stay without Joybot (inventory: tools are not messages). |
| App-shell bottom sheets: `InputActionBottomSheetFragment`, `ui/picker/*`, update and info sheets | about 20 files | Input and picker go through the kit with their kinds. Info sheets use the notice kind. |
| `cc/joycreator/textlab/TlSheet` | 1 | Same card and rows. |
| Plain `AlertDialog` and `MaterialAlertDialogBuilder` outside `StudioDialog` | 35 files | Move to `StudioDialog.builder` with a kind, room by room. |
| JoyBrush: `Popovers`, `BoardPanels`, `SelectToast` (separate module) | — | Needs a **bridge**: JoyBrush cannot use `JoybotView`. Expose a small interface in the module, with the app providing the implementation. Last, after the app side is proven. |
| Stock `Toast` | 1,298 | `JoyBanner`, room by room. Errors and warnings get him. Repeats stack into the same Joybot. Most information toasts go without him. |
| Android's own screens (149) | — | Out of reach. Where it matters, show our own kit card just before. |

## Archetype → Joybot pose table

Poses and counts are from [the popup inventory](../audits/POPUP_INVENTORY_20261204.md). Each name is an act in
`app/src/main/assets/joybot/acts.json`. "Still" means a still card that keeps hover and rings, which counts as alive
under the 11-14 ruling.

| Kind | n | Pose | Seat | Arrival | X |
|---|---|---|---|---|---|
| Yes / no | 31 | `talk` (hands to both sides), leaning toward the button under your finger. The options page uses `yes-no` (point-left, point-right). | under the card, pointing up at the joint | pop | no |
| Locked: unlock? | 11 | `talk`, then a point at Unlock | under | pop | no |
| Cost / AI / send-away question | 2 | `talk` | under | pop | no |
| Install or update a pack | 2 | `present-right`; `bow` on yes | under | pop | no |
| Delete / discard / empty trash | 50 | `discarding-clip`: cells 5 to 7 hold the clip over the bin. Yes drops it (8, 9); No takes it back. | corner | flight (pop until then) | no |
| Overwrite / replace | 3 | `comparing-videos` | corner | flight | no |
| Reset / start over | 4 | `confused` | corner | flight | no |
| Short fork (2 or 3 roads) | 26 | `choosing-video` (A/B/C) | corner | hop | yes |
| Pick a file, project, track or character | 76 | `inspecting-files`, small; only when the list fills the screen | corner | hop | yes |
| Settings value lists | 50 | none | — | — | yes |
| Name / rename | 51 | `taking-notes` | corner; rides on top of the box when the keyboard is up | hop | no |
| Numbers and times | 50 | `taking-notes`, small | corner | hop | no |
| Captions, prompts, other words | 11 | `transcribing-audio` | corner | hop | no |
| PIN / password | 6 | `salute` | corner | hop | no |
| Warning: files missing | 4 | `checking-errors` | corner | flight | if there is no cancel |
| Warning: this phone can't | 4 | `confused` | corner | flight | if there is no cancel |
| Warning: read-only, unsaved, privacy | 6 | `oops`, gently | corner | flight | if there is no cancel |
| Error: export failed | 3 | `checking-errors`; his tangled-film drawing once packed | corner | flight | if there is no cancel |
| Error: couldn't open, load or save | 7 | `checking-errors` | corner | flight | if there is no cancel |
| Error: other | 3 | `oops` | corner | flight | if there is no cancel |
| Help / about | 20 | `reading` | corner | pop | yes |
| What's new / welcome | 8 | `salute`, then `present-right` | corner | pop | yes |
| Results, reports, offers | 24 | `having-idea` or `present-right` | corner | pop | yes |
| Export / render / bake | 11 | `joining-film` loop, `cutting-film` for variety; when done: `showcasing-video`, then `excited`; if it fails: `oops` | corner, with film | flight | no (Cancel) |
| Open, copy, import, save, restore | 16 | `inspecting-files` or `arranging-clips` | corner | flight | no |
| Tracking, tracing, checking | 5 | `inspecting-video` | corner | flight | no |
| Transcribe, audio repair | 4 | `transcribing-audio` | corner | flight | no |
| AI jobs | 2 | `work` or `think` | corner | flight | no |
| Permission: microphone | 1 | `listening` | corner | pop | no |
| Permission: camera, overlay, location, folder | 7 | `present-right`, then a point at Allow | corner | pop | no |
| Menu on a thing | 39 | `checklists`, small (84 dp); only the row beside him moves in | corner | pop | — |
| Picker grids, colour, tool sheets | 229 | none | — | — | — |
| Banner: error | 406 | still `oops` (`checking-errors` for files) | banner start | pop | — |
| Banner: "select something first" | 133 | still `point-down` / `point-left` | banner start | pop | — |
| Banner: other warnings and limits | 281 | still `confused` | banner start | pop | — |
| Banner: done | 241 | still `bow`; for exports `showcasing-video` | banner start | pop | — |
| Banner: information | 237 | still `idle`, or no Joybot | banner start | pop | — |
| Banner with a button (Undo) | 10 | still `point-right` at the button; the button is a black pill | banner start | pop | — |

**Art still owed (his hand, never generated):**
- "Weighing it": palms rising lower-left, then lower-right. This is the true yes/no pose.
- Points down-left and down-right.

**Packing owed (BOT-5):**
- `presenting-player` and the large stills (`film`, `surprised`, `suggestion`, `laughing`, `asleep`).
- The unpacked sets found 12-04 under `art/Joybot-sprite-assets/` (offering-help, editing-timeline, celebrating, and others).

## What is left
- [x] 1. (12-04, emulator only; Note 9 and owner owed) **Kit core.** Build `JoyDialogCard`, `SlantRow`, `DialogJoybot` (pop and hop; flight falls back to pop), and
      `DialogKind`. Add a bench screen showing every kind (like `SelectBench`). Check it on cloud emulators across five
      shapes (`claude-job.yml`), then the Note 9.
- [~] 2. (12-04: `StudioDialog` routed, kinds guessed. 12-10: 226 calls in 63 files now name their kind, see [DLG_A_KINDS](../audits/DLG_A_KINDS_20261210.md), 141 differ from the guess; cloud Studio 353/353, run 48687405123. Helper callers done b7d946e0e (About already had kinds; Trash's two tagged; the Records and video player helpers have no callers). Still owed: before/after shots per screen) **Studio first.** Route `StudioDialog` through the kit. Give a kind to every yes/no and delete call first. Take
      before and after shots per screen (`tasks/screens/`).
- [x] 3. (12-04 later: AlertDialogs routed in every room; 12-05: app-shell sheets, `TlSheet`, SheetKit; emulator only) **The rest of the app.** App-shell sheets, `TlSheet`, the 35 files with plain AlertDialogs, and Avatar.
- [ ] 4. **Size: decided (owner, 12-04).** Build at 104 dp with the 240 px cells as they are; **no 480 px repack for
      now**. It is only a little past the sharp size (about 92 dp) and his motion should cover it. Revisit only if he
      looks off on the phone.
- [x] 5. **Resting heat shimmer.** Build it, measure it on the Note 9 with a temperature log, and keep it only if it
      costs nothing visible. **Built 12-11 (DLG-b):** `RestingHaze` (pure: three strands of 12 points, a 2.4 s seamless
      loop, alpha at most 0.16, up over 0.7 s once he lands) and `RestingHazeView` behind him in `DialogJoybot`, from
      his seat up around his rings and cone; plain line strokes on frames he already draws, off while he pops, hops or
      flies. JVM `DialogKitHazeTest` 10239/10239 in `run-dialogkit.sh` (a naive always-on version fails 5463).
      Emulator `dialog_haze` run 48725536639: faint wavering strands under his rings (yes/no, delete). One switch,
      `RestingHazeView.ON`; the debug bench takes `--es haze 0` for the A/B. **Left:** the device cost check (queued
      in phone-queue pending-any: three rounds on/off, gfxinfo p90/janky + battery temperature), then keep or flip `ON`.
      **Kept 12-11 (queue 1021, the test tablet, real GPU):** three 20 s rounds each way, 2175-2423 frames a round;
      p90 18-21 ms with the shimmer vs 20-21 ms without, janky 4-6 vs 4-5, battery 25.8-25.9 C both ways. (Queue
      1020 before it drew no frames: the screen was off; not a verdict.) The Note 9 itself was not the device.
- [~] 6. (12-04: `JoyBanner`/`JoyToast` built; Studio room routed; other rooms owed: `python tools/dialogkit/route_toasts.py <dir>`) **`JoyBanner`** replaces toasts, room by room, errors first. Rewrite any wording that breaks the "no technical
      errors shown" rule along the way. The inventory lists a stack trace, "nuke", "REORDER op" and "Error stop svc".
- [x] 7. (12-05: `JbPopups` bridge; popovers stay JoyBrush tool panels, see Where it stands) **JoyBrush bridge.** Popovers, BoardPanels and SelectToast.
- [x] 8. (landed 12-04 by BOT-5: `ui/lobby/arrival/DialogFlight` fills `DialogJoybot.setFlight`; rooms mark his button with `JoybotOpen.markButton`; cloud emulator 4 of 4 big pop-ups flew, run 47424581708; owner look rides on step 9; see [BOT-5](BOT-5_joybot_character.md) "12-04 (later)") **(BOT-5, Joybot sprites session)** The flight from his button behind `DialogJoybot.arrive(FLY, …)`.
- [ ] 9. Owner look on the Note 9, then the STATE row.

## Specs, handoffs and evidence
- Options page (round 4): `tasks/design/DIALOG-redesign-options.html`, with sprite strips in `tasks/design/dialog-kit/`.
- Inventory: `tasks/audits/POPUP_INVENTORY_20261204.md` (+ `_rows.tsv`).
- Joybot motion rules: `tasks/joybot/JOYBOT_ANIMATION_PRINCIPLES.md`.

## Files and traps
- `StudioDialog` has 171 callers. Keep its method names, so no caller breaks.
- `JoybotView` (about 1,650 lines) is shared with the lobby and chat. Wrap it; never fork it.
- `SlantDrawable` is used by the lobby and Library chips. **Owner, 12-04: move them to the kit's 6.5 dp round-over / 14 dp lean**,
  and keep a note of the old values in case he prefers them once he sees it. **Old values (checked in code 12-04):** lobby chips
  `LobbyFragment` round-over 3 dp, lean 10 dp (`CHIP_SLANT`); Library kind chips `LibraryChipsView` 3 dp / 10 dp (`SLANT_DP`);
  Library source chips `LibrarySourceChips` 3 dp / 8 dp. Put each old pair beside the new constant as a comment so a revert
  is one line.
- Blur is API 31+ (`RenderEffect`). Below that, the solid card in §K. Never a see-through card without blur.
- With the keyboard up, the lower-left corner is covered, so typing kinds ride on top of the text box.
- The Note 9 driver dislikes big shaders. Split the haze into passes and measure it.
- Don't touch the phones without the BOARD's say. Never launch with `monkey`. Never install while he is drawing.

## 12-24 No pale strip under a card
- On the Note 9 a near-white strip (242) showed at the very bottom under every kit card and under the lobby's search. A window that
  fills the screen and does not say it looks after the phone's bars gets them painted by the phone, in the phone's colour. Android ignores
  that setting in a pop-up's theme, so it has to be said in code.
- `com.fadcam.ui.window.DarkBars`: `clear(window)` makes the bars clear, so the dimmed room behind carries on to the edge. Called by
  `JoyDialog` and `SearchPalette`; `install` catches any see-through screen whose theme says nothing. **A new full-screen pop-up of your
  own calls `DarkBars.clear` too.** The QR scanner names its own black.
- Proof: emulator script `bars_rooms` (Android 10, given the Note 9's bar colour), the same card over 12 rooms, with the gesture line and
  with three buttons: old code 242 under every card (run 51605795949), new code 0 to 4 (run 51605829971).
  [Gesture line](../screens/dark-bars-20261224/rooms-line.png), [three buttons](../screens/dark-bars-20261224/rooms-three.png).
- Not photographed: the QR scanner and the see-through screens. Owed: the Note 9 itself, queue entry 1500.

### After the restart (edge-hunt, 12-24 10:55)
- **Done and on joy-creator:** the pale strip (9c5c3f1b75, records 8b77f63367); Share a video, interrupted (b644b6a40b). Nothing half done in code.
- **Waiting:** Note 9 queue entry `1500-edge-bars-note9` (silent; build ebb8375cb, APKs in `C:\Temp\phone-queue\apk\1500-edge-bars-note9`).
  It photographs nine rooms bare and under a card, then runs the corrected `ShareInterruptedTest`. It needs the queue runner started again.
- **Next step:** read `C:\Temp\phone-queue\results\1500-edge-bars-note9\result.txt`, look at `strip\*.png` and `pictures\`, write what was seen
  here, in STATE and in the TEXT-1 card, then delete that APK folder. A bare JoyBrush page is white to the edge and that is right.
- **Branch:** `claude/edge-hunt`, same as joy-creator. **Cloud runs, all read:** 51605795949 (old), 51605829971 (new), 51610872302 (Studio suite, 437 passed).
