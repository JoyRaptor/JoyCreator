# Every pop-up, sheet and panel with a text box (12-07, UI-DIALOGS keyboard lift)

Made by reading the code, then checked by container type. How each type behaves after the 12-07 fix:

| Type | What it is | Before 12-07 | After | Checked on |
|---|---|---|---|---|
| A kit (68) | `StudioDialog` / `JbPopups` pop-ups | **keyboard never opened** | opens; card, buttons and Joybot sit above it | Note 9 + emulator |
| B (27) | slide-up sheet fragments | field and buttons under the keyboard | sheet rises above it | Note 9 + emulator |
| C (7), SheetKit | other slide-up sheets (VisLab names, Library rename, notification text) | under the keyboard | rises above it | Note 9 + emulator (one SheetKit stand-in) |
| F, JoyBrush ask box and layer name | panels in the room | fine upright (near the top) | unchanged | emulator |
| F, TextLab words | in the room | fine (window resizes) | unchanged | emulator |
| Sideways, all | | Android's own full-screen typing view | unchanged | emulator |

Not opened one by one: the other rows share these containers. Not driven at all: the Studio panels (type F), SpriteLab,
Avatar Studio's own bars, the stock pop-ups (colour number, annotation tools) and the TextLab hex box.

## Orientation

Only TextLabActivity (and no other host here) is locked to portrait. No code calls setRequestedOrientation in app/studiokit/joybrush main sources, so the rest can appear sideways.

## Studio (video editor)

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 1 | Rename project | tap project title | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:7031 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 2 | Custom crop ratio (W:H) | Crop tool > Custom | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:10657 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 3 | Export: file name | Export button | app/src/main/java/com/fadcam/ui/faditor/export/ExportSheetParts.java:76 (called app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:15324) | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 4 | Export: single-frame time | Export > tick single frame | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:15475 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 5 | Export: range From / To | Export > Range chip, typed | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:15536 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 6 | Word Sync: exact start time | word scrub drawer > tap timestamp | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:21239 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 7 | Caption track name (video clip) | long-press caption track | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:25333 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 8 | Caption track name (audio clip) | long-press caption track | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:25358 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 9 | Caption words per line | caption fit row > tap Words value | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:25858 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 10 | Caption max lines | caption fit row > tap Lines value | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:25935 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 11 | Save caption style (name) | caption drawer > save icon | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:26753 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 12 | Import caption style (paste) | caption drawer > download icon | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:26809 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 13 | Text shadow angle | text drawer > Shadow > tap degrees | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:42529 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 14 | Rename paragraph / chapter | transcript panel > paragraph rail gesture | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:43498 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 15 | Speaker name | transcript panel > select paragraph > person button | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:43626 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 16 | Import timestamped text (paste) | transcript version chip long-press > Import | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:48854 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 17 | Jump to time | tap the current-time readout | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:50361 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 18 | Type a time (trim start/end, solid colour length) | Trim start/end here value; add solid | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:50417 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 19 | Jump to time (object menu) | object menu > tap time readout | app/src/main/java/com/fadcam/ui/faditor/ObjectMenuSheet.java:643 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 20 | Jump to time (time-move panel) | time-move panel > tap readout | app/src/main/java/com/fadcam/ui/faditor/TimeMovePanel.java:91 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 21 | Custom canvas resolution | Canvas picker sheet > Custom | app/src/main/java/com/fadcam/ui/faditor/CanvasPickerBottomSheet.java:242 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 22 | Save filter preset | Filter sheet > Save | app/src/main/java/com/fadcam/ui/faditor/FilterBottomSheet.java:359 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 23 | Save FX look | Effects panel > save look | app/src/main/java/com/fadcam/ui/faditor/tools/FxPanel.java:1745 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 24 | Rename drawer item | object drawer > tap its title | app/src/main/java/com/fadcam/ui/faditor/tools/ObjectDrawer.java:838 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 25 | Audio level | audio drawer > tap value | app/src/main/java/com/fadcam/ui/faditor/tools/AudioDrawerTabs.java:1199 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 26 | Audio pan | audio drawer > tap value | app/src/main/java/com/fadcam/ui/faditor/tools/AudioDrawerTabs.java:1225 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 27 | Audio fade seconds | audio drawer > tap fade value | app/src/main/java/com/fadcam/ui/faditor/tools/AudioDrawerTabs.java:1256 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 28 | Type a property value | PiP/object drawer > tap a number | app/src/main/java/com/fadcam/ui/faditor/tools/PipDrawerTabs.java:623 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 29 | Mask angle | mask tab > tap angle | app/src/main/java/com/fadcam/ui/faditor/tools/PipDrawerTabs.java:1490 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 30 | Rename asset | asset browser > item > Rename | app/src/main/java/com/fadcam/ui/faditor/assetbrowser/AssetBrowserPanel.java:769 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 31 | Edit bookmark / region (name, in, out) | marks popup (a PopupWindow) > edit | app/src/main/java/com/fadcam/ui/faditor/markers/TimelineMarksPopup.java:967 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 32 | Image-sequence import (fps, per image, total) | import an image sequence | app/src/main/java/com/fadcam/ui/faditor/sprite/SequenceImportDialog.java:179 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 33 | Sprite palette number (hold, every Nth, ramp) | sprite palette panel actions | app/src/main/java/com/fadcam/ui/faditor/sprite/SpritePalettePanel.java:625 | A kit | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 34 | Transcript version rename (inline in menu title) | long-press version chip > pencil | app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:48789 | A legacy (stock dialog: setCustomTitle) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both | No custom view, so AlertController sets FLAG_ALT_FOCUSABLE_IM here too; box is added later |
| 35 | Slide code editor (multi-line HTML) | double-tap a generated slide | app/src/main/java/com/fadcam/ui/faditor/SlideCodeBottomSheet.java:106 | B | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both | Clears NOT_FOCUSABLE and ALT_FOCUSABLE_IM; ADJUST_RESIZE; expanded |
| 36 | Colour picker: type opacity / H / S / B | colour swatch > picker sheet (a C sheet, :472) > tap a number | studiokit/src/main/java/com/fadcam/ui/faditor/tools/ColorPickerDialog.java:607 | A stock MaterialAlertDialog | Studio, JoyBrush, Avatar export | both | Not routed to the kit; uses setView so the IM flag is not set |
| 37 | Transcript search | transcript panel > magnifier | app/src/main/res/layout/activity_faditor_editor.xml:866 (app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:43247) | F (right side panel, 260dp) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both | Near top of panel |
| 38 | Move drawer: go to time | Move tool | app/src/main/res/layout/activity_faditor_editor.xml:2883 (app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:9658) | F (top drawer) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 39 | Word Sync: edit the word | transcript > word > scrub drawer | app/src/main/res/layout/activity_faditor_editor.xml:2943 (app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java:4350) | F (top drawer) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both |  |
| 40 | Puppet pin name | puppet drawer pin row | app/src/main/java/com/fadcam/ui/faditor/tools/PuppetDrawerTabs.java:340 | F (ObjectDrawer, top-anchored) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both | Could sit low if the drawer is tall |
| 41 | On-picture text editing | add or tap a text layer | app/src/main/java/com/fadcam/ui/faditor/overlay/TextOverlayLayer.java:135 | F (invisible EditText over the preview) | FaditorEditorActivity (adjustNothing; FLAG_FULLSCREEN immersive) | both | RISK: window never resizes or pans; no keyboard-lift code found; text low on the picture may be covered |

## JoyBrush

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 42 | Ask Joybot box | Joybot button > foot of its menu | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt:1529 | F (Popovers view) | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | RISK: nothing lifts for the keyboard |
| 43 | Layer name | layers column > open a layer | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt:2443 | F (Popovers view) | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | RISK: nothing lifts for the keyboard |
| 44 | Board size (W,H) | board menu > size | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:520 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 45 | Board number setting | board menu > number rows | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:549 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 46 | Board name | board menu > title | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:600 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 47 | Cell size (W,H) | sprite board > cell size | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:604 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 48 | Frame hold ticks | board frame menu > hold | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:804 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 49 | Board position / duplicate / move (X,Y) | board menu > move or duplicate | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:860 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 50 | New board (name, cols, rows) | place a new board | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardRuntimeController.kt:974 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 51 | Export frame range (first, last) | board export > range | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/board/BoardExportCoordinator.kt:64 (box BoardPanels.kt:51) | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 52 | Save as new brush (name) | brush drawer > new brush | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/chrome/UnibrushHostController.kt:364 | A kit | JoyBrushActivity (softInput unset; decorFits=false; insets listener ignores keyboard) | both | via JbPopups |
| 53 | Rename drawing | Drawings screen > drawing menu > Rename | joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/library/DrawingsActivity.kt:171 | A kit | DrawingsActivity (unset) | both | via JbPopups |

## Library

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 54 | Library search | Library tab > bottom dock | app/src/main/java/com/fadcam/ui/library/LibraryDock.java:96 | F (bottom dock) | MainActivity (softInput unset; decorFits=false) | both | Handled: LibraryFragment sets ADJUST_RESIZE (:235) and reads the ime inset (:534) |
| 55 | Rename library item | Library > item > Rename | app/src/main/java/com/fadcam/ui/library/LibraryItemSheet.java:142 | C | MainActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; sets ADJUST_RESIZE (:178) |

## Settings (incl. legacy FadCam screens and video player)

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 56 | Settings search | Settings hub > bottom dock | app/src/main/java/com/fadcam/ui/settingshub/SettingsSearchDock.java:69 | F (bottom dock) | MainActivity (softInput unset; decorFits=false) | both | Handled: SettingsKeyboard ADJUST_RESIZE + lift |
| 57 | Debug log search | Settings > Debug log | app/src/main/java/com/fadcam/ui/DebugLogBottomSheetFragment.java:159 | B | MainActivity (softInput unset; decorFits=false) | both | No softInput set |
| 58 | Custom notification title + text | Settings > Notifications > custom style | app/src/main/java/com/fadcam/ui/NotificationSettingsFragment.java:108 (bottomsheet_notification_custom.xml:25,37) | C | MainActivity (softInput unset; decorFits=false) | both | No softInput set |
| 59 | Battery info: two number fields | Remote tab > battery row | app/src/main/java/com/fadcam/ui/bottomsheet/BatteryInfoBottomSheet.java:32 (bottom_sheet_battery_info.xml:220,298) | B | MainActivity (softInput unset; decorFits=false) | both | No softInput set |
| 60 | Rename recording | Records > item > Rename | app/src/main/java/com/fadcam/ui/RecordsAdapter.java:1620 (box InputActionBottomSheetFragment.java:239) | B | MainActivity (softInput unset; decorFits=false) | both | InputAction input mode; no softInput set |
| 61 | Remote access password | Remote tab > security | app/src/main/java/com/fadcam/ui/RemoteFragment.java:971 (box InputActionBottomSheetFragment.java:239) | B | MainActivity (softInput unset; decorFits=false) | both | InputAction input mode; no softInput set |
| 62 | Rename app shortcut | Settings > Shortcuts | app/src/main/java/com/fadcam/ui/ShortcutsSettingsFragment.java:389 (box InputActionBottomSheetFragment.java:239) | B | MainActivity (softInput unset; decorFits=false) | both | InputAction input mode; no softInput set |
| 63 | Custom watermark text | Settings > Watermark > custom text | app/src/main/java/com/fadcam/ui/WatermarkSettingsFragment.java:608 (box InputActionBottomSheetFragment.java:239) | B | MainActivity (softInput unset; decorFits=false) | both | InputAction input mode; no softInput set |
| 64 | Torch timer value | Torch tool > custom timer | app/src/main/java/com/fadcam/ui/miniapps/TorchToolFragment.java:631 (box InputActionBottomSheetFragment.java:239) | B | MainActivity (softInput unset; decorFits=false) | both | InputAction input mode; no softInput set |
| 65 | Rename recording (watch UI) | watch records > Rename | app/src/main/java/com/fadcam/ui/WatchRecordsFragment.java:304 (box InputActionBottomSheetFragment.java:239) | B | WatchMainActivity (unset); watch devices | both | InputAction input mode; no softInput set |
| 66 | Type-to-confirm: delete all recordings | Records > menu > delete all | app/src/main/java/com/fadcam/ui/RecordsFragment.java:4594 (box InputActionBottomSheetFragment.java:388) | B | MainActivity (softInput unset; decorFits=false) | both | Reset mode; no softInput set |
| 67 | Type-to-confirm: delete all (options sheet) | Records options sheet | app/src/main/java/com/fadcam/ui/RecordsOptionsBottomSheet.java:120 (box InputActionBottomSheetFragment.java:388) | B | MainActivity (softInput unset; decorFits=false) | both | Reset mode; no softInput set |
| 68 | Type-to-confirm: delete from trash | Trash > select > delete | app/src/main/java/com/fadcam/ui/TrashFragment.java:1692 (box InputActionBottomSheetFragment.java:388) | B | MainActivity (softInput unset; decorFits=false) | both | Reset mode; no softInput set |
| 69 | Type-to-confirm: empty trash | Trash > empty all | app/src/main/java/com/fadcam/ui/TrashFragment.java:1739 (box InputActionBottomSheetFragment.java:388) | B | MainActivity (softInput unset; decorFits=false) | both | Reset mode; no softInput set |
| 70 | Type-to-confirm: reset settings | Settings > backup > Reset | app/src/main/java/com/fadcam/ui/PrefsBackupBottomSheetFragment.java:207 (box InputActionBottomSheetFragment.java:388) | B | MainActivity (softInput unset; decorFits=false) | both | Reset mode; no softInput set |
| 71 | PiP margin | Dual camera settings | app/src/main/java/com/fadcam/dualcam/ui/DualCameraSettingsFragment.java:457 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 72 | Screen-record bitrate | Screen recording settings | app/src/main/java/com/fadcam/fadrec/ui/ScreenRecordingSettingsFragment.java:337 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 73 | Screen-record split size | Screen recording settings | app/src/main/java/com/fadcam/fadrec/ui/ScreenRecordingSettingsFragment.java:504 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 74 | Audio bitrate | Audio settings > bitrate | app/src/main/java/com/fadcam/ui/AudioSettingsFragment.java:338 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 75 | Motion Lab custom value | Motion Lab > set value | app/src/main/java/com/fadcam/ui/MotionLabSettingsFragment.java:277 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 76 | Video bitrate | Video settings > bitrate > custom | app/src/main/java/com/fadcam/ui/VideoSettingsFragment.java:536 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 77 | Video split size | Video settings > split > custom | app/src/main/java/com/fadcam/ui/VideoSettingsFragment.java:1388 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 78 | Player: hide-controls delay | Player settings > custom | app/src/main/java/com/fadcam/ui/VideoPlayerSettingsFragment.java:383 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 79 | Player: background timer | Player settings > custom | app/src/main/java/com/fadcam/ui/VideoPlayerSettingsFragment.java:813 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 80 | Player: seek amount | Player settings > custom | app/src/main/java/com/fadcam/ui/VideoPlayerSettingsFragment.java:1311 | B | MainActivity (softInput unset; decorFits=false) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 81 | In-player: background timer | player menu > custom | app/src/main/java/com/fadcam/ui/VideoPlayerActivity.java:2190 | B | VideoPlayerActivity (unset) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 82 | In-player: hide-controls delay | player menu > custom | app/src/main/java/com/fadcam/ui/VideoPlayerActivity.java:2404 | B | VideoPlayerActivity (unset) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |
| 83 | In-player: seek amount | player menu > custom | app/src/main/java/com/fadcam/ui/VideoPlayerActivity.java:2567 | B | VideoPlayerActivity (unset) | both | NumberInputBottomSheetFragment (number_input_bottom_sheet.xml:34); no softInput set |

## Lobby / new project

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 84 | Name the new multi-clip project | Lobby > new project > pick 2+ videos | app/src/main/java/com/fadcam/ui/studio/NewProjectFlow.java:199 | A kit | MainActivity (softInput unset; decorFits=false) | both |  |

## TextLab

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 85 | The words box | always on the TextLab screen | app/src/main/java/cc/joycreator/textlab/TextLabActivity.java:312 | F (activity layout, under the stage) | TextLabActivity (adjustResize/stateHidden) | upright only |  |
| 86 | Save look as (name) | TextLab > Save as | app/src/main/java/cc/joycreator/textlab/TlSheet.java:94 (caller TextLabActivity.java:855) | A kit | TextLabActivity (adjustResize/stateHidden) | upright only |  |
| 87 | Rename look | TextLab > look menu > Rename | app/src/main/java/cc/joycreator/textlab/TlSheet.java:94 (caller TextLabActivity.java:939) | A kit | TextLabActivity (adjustResize/stateHidden) | upright only |  |
| 88 | Colour: hex box | TextLab knob > colour | app/src/main/java/cc/joycreator/textlab/TlColourDialog.java:74 | D (new Dialog, NO_TITLE, 320dp, transparent bg) | TextLabActivity (adjustResize/stateHidden) | upright only | No softInput or window flags set |

## VisLab

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 89 | Your own words | knob panel > words > My own | app/src/main/java/com/fadcam/vislab/room/KnobPanel.java:614 (box LookSheets.java:69) | C | VisLabActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; code comment says keyboard covers sheet bottom (button moved to header); no softInput or lift set |
| 90 | Save part (name) | save a part | app/src/main/java/com/fadcam/vislab/room/VisLabActivity.java:699 (box LookSheets.java:69) | C | VisLabActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; code comment says keyboard covers sheet bottom (button moved to header); no softInput or lift set |
| 91 | Duplicate look (name) | look footer > Duplicate | app/src/main/java/com/fadcam/vislab/room/VisLabActivity.java:710 (box LookSheets.java:69) | C | VisLabActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; code comment says keyboard covers sheet bottom (button moved to header); no softInput or lift set |
| 92 | Rename look | look footer > Rename | app/src/main/java/com/fadcam/vislab/room/VisLabActivity.java:718 (box LookSheets.java:69) | C | VisLabActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; code comment says keyboard covers sheet bottom (button moved to header); no softInput or lift set |
| 93 | Words for a TextLab look | words-in-a-look flow | app/src/main/java/com/fadcam/vislab/room/VisLabActivity.java:762 (box LookSheets.java:69) | C | VisLabActivity (softInput unset; decorFits=false) | both | CustomBottomSheetDialogTheme; code comment says keyboard covers sheet bottom (button moved to header); no softInput or lift set |

## Avatar

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 94 | Rename character | character card > Rename | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:611 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 95 | New skin tone name | tones > add | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:1140 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 96 | Rename skin tone | tones > rename | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:1154 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 97 | Name asked by room panels | host askName() | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:1323 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 98 | Rename part | part > Rename | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:1830 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 99 | Stance name | stances > name | app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java:1921 (box :1812) | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 100 | Rename character (from room menu) | room menu (a bottom Dialog) > card > Rename | app/src/main/java/cc/joycreator/avatar/ui/RoomMenu.java:180 | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 101 | Rename scene | scene card > Name it | app/src/main/java/cc/joycreator/avatar/ui/SceneCards.java:288 | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 102 | Shot name (own shots) | scene > shot chip details | app/src/main/java/cc/joycreator/avatar/ui/SceneSheets.java:184 | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 103 | Export character: file name | Avatar > Export | app/src/main/java/cc/joycreator/avatar/studio/RoomExportSheet.java:151 | A kit | AvatarRoomActivity (adjustResize/stateHidden) | both |  |
| 104 | Classic: rig name | top bar | app/src/main/java/com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:945 | F (top bar) | AvatarStudioActivity (adjustPan); classic room, via room menu | both |  |
| 105 | Classic: new part name | Add part > pick sheet | app/src/main/java/com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:556 | A kit | AvatarStudioActivity (adjustPan); classic room, via room menu | both |  |

## SpriteLab

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 106 | Sheet name | top bar | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:660 | F (top bar) | SpriteSheetEditorActivity (adjustPan) | both |  |
| 107 | Cell name | Slice section > Cell group | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:1428 | F (bench panel, lower screen) | SpriteSheetEditorActivity (adjustPan) | both | Relies on adjustPan |
| 108 | New tag | cell group > new tag | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:1488 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 109 | Name many cells | cells > name many | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:1859 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 110 | Name this sequence | sequence group > name | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2665 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 111 | Name this animation | Save clip | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2733 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 112 | Edit clip (name, fps) | clip > edit | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2954 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 113 | Rename sheet | sheet picker > Rename | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3243 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |
| 114 | Type a value | tap a drag-number | app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:4518 | A kit | SpriteSheetEditorActivity (adjustPan) | both |  |

## Joybot chat

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 115 | Chat message box | Joybot button | app/src/main/res/layout/activity_chat_assistant.xml:281 | F (view on the room decor, or its own translucent activity) | ChatAssistantActivity (adjustResize), or inside Studio / Main / Avatar / TextLab / SpriteLab / VisLab | both | In room: ADJUST_NOTHING + KeyboardLift (RoomChat.java:143, ChatArrival.java:196); own screen: CardFrame ime lift |
| 116 | Add own AI app (name, address) | chat > AI apps > add | app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java:742 | A kit | ChatAssistantActivity (adjustResize), or inside Studio / Main / Avatar / TextLab / SpriteLab / VisLab | both |  |
| 117 | Save recipe (name) | result card > save recipe | app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java:2126 | A kit | ChatAssistantActivity (adjustResize), or inside Studio / Main / Avatar / TextLab / SpriteLab / VisLab | both |  |
| 118 | AI settings (key, model, picture model, base URL) | chat > settings gear | app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java:4215,4262,4274,4288 | A kit | ChatAssistantActivity (adjustResize), or inside Studio / Main / Avatar / TextLab / SpriteLab / VisLab | both |  |
| 119 | Model picker: search | chat > pick model | app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ModelPicker.java:66 | A kit | ChatAssistantActivity (adjustResize), or inside Studio / Main / Avatar / TextLab / SpriteLab / VisLab | both |  |

## App shell / other (FadCam screen annotation)

| # | What the user sees | How to open | file:line | type | host activity | upright/sideways | notes |
|---|---|---|---|---|---|---|---|
| 120 | Rename annotation layer / page | floating annotation tools > layer or page > Rename | app/src/main/java/com/fadcam/fadrec/ui/AnnotationService.java:4005 (callers 4094, 4132; dialog_material_rename.xml:23) | G (stock MaterialAlertDialog typed APPLICATION_OVERLAY) | AnnotationService | both | SOFT_INPUT_STATE_VISIBLE only (:4032) |
| 121 | Annotation project name + description | annotation toolbar > current project | app/src/main/java/com/fadcam/fadrec/ui/ProjectNamingDialogActivity.java:62 (dialog_project_name.xml:24,62) | A stock MaterialAlertDialog (typed APPLICATION_OVERLAY) | ProjectNamingDialogActivity (unset; dialog theme) | both | ADJUST_PAN/STATE_VISIBLE (:146) |
| 122 | Annotation text editor | annotation toolbar > text, or tap text | app/src/main/java/com/fadcam/fadrec/ui/overlay/TextEditorActivity.java:106 (overlay_inline_text_editor.xml:61) | F (own transparent activity) | TextEditorActivity (adjustResize) | both | BaseTransparentEditorActivity: decorFits=false, ADJUST_RESIZE |

## Dead / unreachable (excluded from the table)

| what | file:line | why |
|---|---|---|
| TextInputBottomSheetFragment (text_input_bottom_sheet.xml) | ui/picker/TextInputBottomSheetFragment.java | only caller is the debug DialogBenchActivity |
| Edit word dialog (showWordEditDialog) | FaditorEditorActivity.java:21076 | never called |
| onParagraphSpeakerRequested | FaditorEditorActivity.java:43532 | TranscriptPanelView never invokes it |
| SpriteLab first cellNameField (cellPanel) | SpriteSheetEditorActivity.java:637 | cellPanel never added to a screen |
| createInputEditText | AnnotationService.java:4167 | never called |
| TextEditorDialog (dialog_text_editor.xml) | fadrec/ui/annotation/TextEditorDialog.java | never constructed |
| InlineTextEditor overlay | fadrec/ui/overlay/InlineTextEditor.java | constructed (AnnotationService:1916) but never shown |
| RecordsFragment SearchView field | RecordsFragment.java:4939 | never assigned |

InputActionBottomSheetFragment confirm and preview modes have no text box.

## Totals

A kit: 68, A legacy: 1, A stock MaterialAlertDialog: 2, B: 27, C: 7, D: 1, F: 15, G: 1; total 122
