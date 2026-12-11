# DLG-a: explicit dialog kinds (2026-12-10)

Every `StudioDialog.builder/danger/dangerNeutral` call in `app/src/main/java` now names its kind with `.kind(DialogKind.X)` in the builder chain, chosen by what the pop-up says and does. Line numbers are the lines in `origin/joy-creator` before the change (the import line shifts files down by one).

- Calls tagged now: 226 (others already had a kind before this job).
- Differ from the old guess: 141. Same as the guess: 85.
- The old-guess column is approximate: it applies `DialogKind.guess` to the buttons seen in the chain (typing is taken from the chosen kind being NAME, NUMBER or WORDS), so dialogs whose buttons are added elsewhere may be misjudged.

## Count per kind

| Kind | Calls |
|---|---|
| PICK | 42 |
| DELETE | 36 |
| NAME | 28 |
| YES_NO | 24 |
| PICKER_GRID | 15 |
| MENU | 15 |
| NUMBER | 15 |
| FORK | 13 |
| SETTING_LIST | 6 |
| WORDS | 5 |
| RESULT | 4 |
| HELP | 3 |
| RESET | 3 |
| ERROR_FILE | 2 |
| WORKING | 2 |
| OVERWRITE | 2 |
| WARN_MISSING | 2 |
| ERROR_EXPORT | 2 |
| TRACKING | 2 |
| ERROR | 1 |
| WARN_PHONE | 1 |
| WARN | 1 |
| UNLOCK | 1 |
| PERMISSION | 1 |

## Not tagged (helper factories, kind belongs to the callers)

- `com/fadcam/ui/AboutFragment.java:534`, `com/fadcam/ui/RecordsAdapter.java:3257`, `com/fadcam/ui/TrashFragment.java:1321`, `com/fadcam/ui/VideoPlayerActivity.java:3445`: `return StudioDialog.builder(context)` helpers that hand a builder to many callers; each caller should set its own kind (follow-up).
- `com/fadcam/ui/dialogkit/JoyBrushPopups.java:61`: the JoyBrush bridge already sets the kind on the next line from the ask (`b.kind(dialogKind(ask.getKind()))`).

## Uses of NOTICE

None. Custom-view tool sheets with no Joybot (settings and edit sheets, frame, joystick, viewers) were given PICKER_GRID, the no-Joybot sheet kind from the pose table (tool sheets, picker grids).

## Calls

| file:line | title | kind chosen | old guess |
|---|---|---|---|
| cc/joycreator/avatar/AvatarRoomActivity.java:2042 | from code: title | NAME | NAME |
| cc/joycreator/avatar/AvatarRoomActivity.java:2105 | Remove %1$s? | DELETE | DELETE |
| cc/joycreator/avatar/AvatarRoomActivity.java:2132 | A new stance | PICK | NOTICE | changed
| cc/joycreator/avatar/AvatarRoomActivity.java:3652 | Throw this take away? | DELETE | DELETE |
| cc/joycreator/avatar/face/FaceKit.java:147 | from code: title).setView(name | NAME | NAME |
| cc/joycreator/avatar/studio/ActFromVideoSheet.java:160 | Act from a video | FORK | FORK |
| cc/joycreator/avatar/studio/RoomExportSheet.java:156 | Export the character | FORK | NOTICE | changed
| cc/joycreator/avatar/studio/RoomExportSheet.java:207 | Send to which project? | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/ArrangeSections.java:319 | from code: title | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/FollowSections.java:95 | How does it move? | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/FollowSections.java:98 | What does it follow? | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/LipCalibrationSheet.java:107 | Match the mouth to your voice | PICKER_GRID | NOTICE | changed
| cc/joycreator/avatar/ui/LooksShelf.java:204 | from code: name).setItems(acts, (dl, which) -> { | MENU | NOTICE | changed
| cc/joycreator/avatar/ui/LooksShelf.java:212 | Rename | NAME | NAME |
| cc/joycreator/avatar/ui/PartsView.java:452 | What is \u201c%1$s\u201d? | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/RoomMenu.java:202 | from code: e.name).setItems(acts, (dl, which) -> { | MENU | NOTICE | changed
| cc/joycreator/avatar/ui/RoomMenu.java:213 | Name this character | NAME | NAME |
| cc/joycreator/avatar/ui/RoomMenu.java:219 | Remove %1$s? | DELETE | DELETE |
| cc/joycreator/avatar/ui/SceneCards.java:159 | Delete “%1$s”? | DELETE | DELETE |
| cc/joycreator/avatar/ui/SceneCards.java:292 | Rename | NAME | NAME |
| cc/joycreator/avatar/ui/SceneExportSheet.java:123 | Export this scene | FORK | NOTICE | changed
| cc/joycreator/avatar/ui/ScenePickers.java:189 | A new scene | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/ScenePickers.java:260 | Add a character | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/ScenePickers.java:295 | Scenes | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/SceneSheets.java:111 | The frame | PICKER_GRID | NOTICE | changed
| cc/joycreator/avatar/ui/SceneSheets.java:193 | from code: title).setView(body); | PICKER_GRID | FORK | changed
| cc/joycreator/avatar/ui/SceneUi.java:502 | Remove the shot “%1$s”? | DELETE | DELETE |
| cc/joycreator/avatar/ui/ShapeSections.java:153 | What blends this shape in | PICK | NOTICE | changed
| cc/joycreator/avatar/ui/StickSheet.java:48 | Joystick gestures | PICKER_GRID | NOTICE | changed
| cc/joycreator/textlab/PackOpenActivity.java:195 | (no title) | ERROR_FILE | NOTICE | changed
| cc/joycreator/textlab/TlSheet.java:68 | from code: title); | YES_NO | FORK | changed
| cc/joycreator/textlab/TlSheet.java:68 | from code: title); | DELETE | DELETE |
| cc/joycreator/textlab/TlSheet.java:82 | from code: title); | YES_NO | YES_NO |
| com/fadcam/joyfolder/studio/BringInDialog.java:55 | 1 file is outside your folder | FORK | YES_NO | changed
| com/fadcam/joyfolder/studio/SpaceActivity.java:315 | Move “%1$s” to Trash? | DELETE | NOTICE | changed
| com/fadcam/joyfolder/studio/SpaceActivity.java:349 | Files no project uses | DELETE | NOTICE | changed
| com/fadcam/ui/AboutFragment.java:256 | (no title) | WORKING | NOTICE | changed
| com/fadcam/ui/DebugLogBottomSheetFragment.java:224 | Delete Debug Log | DELETE | DELETE |
| com/fadcam/ui/FaditorMiniFragment.java:486 | Delete projects? | DELETE | DELETE |
| com/fadcam/ui/HomeFragment.java:2450 | Recording Failed | ERROR | NOTICE | changed
| com/fadcam/ui/HomeFragment.java:5607 | H.265 Codec Not Supported for Live Streaming | WARN_PHONE | NOTICE | changed
| com/fadcam/ui/HomeFragment.java:10766 | Recording in Progress | YES_NO | YES_NO |
| com/fadcam/ui/WatchRecordsFragment.java:336 | Move to Trash? | DELETE | DELETE |
| com/fadcam/ui/WatchTrashFragment.java:235 | Permanently Delete? | DELETE | DELETE |
| com/fadcam/ui/WatchTrashFragment.java:245 | Delete All? | DELETE | DELETE |
| com/fadcam/ui/capture/voice/VoiceLookPicker.java:27 | Visualizer look | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/capture/voice/VoiceNameDialog.java:22 | Name this bookmark | NAME | NAME |
| com/fadcam/ui/faditor/CanvasPickerBottomSheet.java:269 | Custom resolution (W×H) | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:5532 | Relink complete | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:5712 | Confirm replacement | OVERWRITE | FORK | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:6803 | Loud moments | RESULT | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:7183 | Rename project | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:7503 | Make project self-contained? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:7545 | Consolidate | RESULT | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:7621 | 1 file is missing | WARN_MISSING | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:7963 | Objects on this clip | FORK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:10840 | Custom ratio (W:H) | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:11663 | Analyze audio waveforms | FORK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:12683 | Export failed | ERROR_EXPORT | FORK | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:12698 | Export error details | ERROR_EXPORT | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:15941 | Export Video | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:16891 | Close Editor? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18426 | %1$d objects selected | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18443 | Fade %1$d selected objects | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18449 | from code: sides[w] | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18465 | Trim %1$d selected objects | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18475 | from code: edges[w] | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18630 | Delete %1$d selected objects? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18746 | Link objects | PICK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:18940 | Unlink %1$s | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:19468 | Duck under which lane? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:19570 | React to which band? | PICK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:19590 | Drive which property? | PICK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:19609 | Drive which clip? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:19888 | Delete lane | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21405 | Remove this slide? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21439 | Remove audio clip? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21468 | Remove video overlay? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21491 | Remove visualizer? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21646 | Edit word | WORDS | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:21728 | Exact start time | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:23361 | Project | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:23435 | Gather “%1$s” into one folder | FORK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:23483 | Consolidate project | FORK | FORK |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:23533 | Consolidate | RESULT | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:23566 | Not consolidated | FORK | FORK |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25680 | Wire caption track | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25802 | Import format | HELP | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25814 | Caption track | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25821 | Delete track? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25839 | Caption track | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25846 | Delete track? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25864 | Choose transcript for new track | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:25897 | Choose transcript for new track | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:26340 | Words per caption | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:26417 | Max lines (0 = unlimited) | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:27077 | Caption box | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:27234 | Save caption style | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:27260 | Delete \"%1$s\"? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:27291 | Import caption style | WORDS | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:29059 | Record which parts? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:29272 | Tracking face in video… | TRACKING | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:29600 | Read-only project | WARN | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:29641 | Some parts couldn\'t be loaded | WARN_MISSING | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:29825 | Image | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:33253 | Remove sprite? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:33274 | Remove adjustment layer? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:36198 | Sound delay on this phone | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:38624 | Start over? | RESET | DELETE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:40408 | Replace animation? | OVERWRITE | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:41738 | from code: getResources().getQuantityString(R.plurals.link_de | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:42743 | Font | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:43782 | Shadow angle | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:44752 | . Rename paragraph — becomes a chapter | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:44787 | Speaker for paragraph %1$d | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:44882 | Speaker for paragraph %1$d | NAME | NAME |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:45383 | Hide captions on all clips? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:45525 | Apply style to all clips? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:46913 | Transition duration | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:46947 | Transition type | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:46993 | Direction | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47025 | Choose GL effect | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47372 | Sprite sheets | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47418 | Sprite sheets in your other projects | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47474 |   ·   | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47693 | Only one image | FORK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:47741 | %1$d of %2$d files left out | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:48325 | Avatars | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:48466 | Add a character | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:48705 | Reading the video | TRACKING | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:49197 | Select a transcript | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:49247 | Add a transcript source | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:50036 | (no title) | MENU | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:50166 | Import timestamped text | WORDS | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:50386 | from code: title | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:50804 | Detect silence | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:50897 | Detect silence | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:51219 | Beats — %1$s | YES_NO | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:51290 | Align clips by clap | YES_NO | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:51587 | Remove silence | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:51726 | Jump to time | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:51793 | from code: titleRes | NUMBER | NAME | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:52547 | Linked recording detected | FORK | FORK |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:53273 | (no title) | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:53489 | (no title) | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:54422 | Transcribe this video? | YES_NO | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:54659 | Heal gap around playhead? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:54726 | Heal gap around playhead? | YES_NO | NOTICE | changed
| com/fadcam/ui/faditor/FaditorEditorActivity.java:55124 | Delete linked pair? | DELETE | DELETE |
| com/fadcam/ui/faditor/FaditorEditorActivity.java:55334 | Locked object | UNLOCK | YES_NO | changed
| com/fadcam/ui/faditor/FaditorSettingsBottomSheet.java:258 | Layers after a length change | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/faditor/FaditorSettingsBottomSheet.java:293 | Objects on a deleted clip | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/faditor/FilterBottomSheet.java:332 | Look (LUT) | PICK | NOTICE | changed
| com/fadcam/ui/faditor/FilterBottomSheet.java:365 | Save as preset… | NAME | NAME |
| com/fadcam/ui/faditor/FilterBottomSheet.java:478 | from code: String.format( | DELETE | YES_NO | changed
| com/fadcam/ui/faditor/ObjectMenuSheet.java:647 | Jump to time (m:ss.mmm) | NUMBER | NAME | changed
| com/fadcam/ui/faditor/ObjectMenuSheet.java:795 | (no title) | HELP | NOTICE | changed
| com/fadcam/ui/faditor/TimeMovePanel.java:95 | Jump to time (m:ss.mmm) | NUMBER | NAME | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:725 | AI apps | MENU | NOTICE | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:778 | Add an AI app | WORDS | NAME | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:799 | Remove which button? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:818 | Show the assistant… | MENU | NOTICE | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:2266 | Name this recipe | NAME | NAME |
| com/fadcam/ui/faditor/ai/ChatPane.java:2379 | Delete “%1$s”? | DELETE | DELETE |
| com/fadcam/ui/faditor/ai/ChatPane.java:2660 | Undo from here? | RESET | YES_NO | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:4633 | AI Assistant Settings | PICKER_GRID | DELETE | changed
| com/fadcam/ui/faditor/ai/ChatPane.java:4641 | (no title) | DELETE | DELETE |
| com/fadcam/ui/faditor/ai/ChatPane.java:4826 | Report this reply? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/ai/ChatPane.java:5498 | Talk to… | MENU | NOTICE | changed
| com/fadcam/ui/faditor/ai/bridge/BridgePlugBadge.java:160 | Connected: %1$s | FORK | FORK |
| com/fadcam/ui/faditor/ai/joybot/ModelPicker.java:90 | Choose a model | PICK | NOTICE | changed
| com/fadcam/ui/faditor/ai/joybot/StepModelsDialog.java:37 | Models for each step | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/assetbrowser/AssetBrowserPanel.java:812 | Files no project uses | DELETE | NOTICE | changed
| com/fadcam/ui/faditor/assetbrowser/AssetBrowserPanel.java:849 | Rename file | NAME | NAME |
| com/fadcam/ui/faditor/assetbrowser/AssetBrowserPanel.java:869 | Remove from history? | DELETE | DELETE |
| com/fadcam/ui/faditor/audio/VoiceoverFromTextDialog.java:62 | Voiceover from text | WORDS | NAME | changed
| com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:201 | Avatar Studio — library | PICK | NOTICE | changed
| com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:544 | Sprite sheet for the new part | PICK | NOTICE | changed
| com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:559 | + Part | NAME | NAME |
| com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:584 | from code: part.id | MENU | NOTICE | changed
| com/fadcam/ui/faditor/avatar/AvatarStudioActivity.java:600 | Parent for %1$s | PICK | NOTICE | changed
| com/fadcam/ui/faditor/avatar/face/FaceBenchActivity.java:364 |  lane | MENU | NOTICE | changed
| com/fadcam/ui/faditor/markers/TimelineMarksPopup.java:558 | Edit region | NAME | NAME |
| com/fadcam/ui/faditor/motion/MotionFrameInspector.java:25 | Inspect Frame | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/roomsend/RoomSend.java:103 | Which project should I take it to? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/sprite/JoyBrushBoardImportActivity.java:85 | Where should I take it? | PICK | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SequenceImportDialog.java:168 | Import image sequence | NUMBER | NAME | changed
| com/fadcam/ui/faditor/sprite/SpritePalettePanel.java:637 | from code: title | NUMBER | NAME | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:559 | Could not save this sheet | ERROR_FILE | YES_NO | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:1614 | New tag | NAME | NAME |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:1771 | Copy these names to… | PICK | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2011 | Name the cells | NAME | NAME |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2131 | Preview background | SETTING_LIST | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2271 | Past ghosts | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2611 | Drift | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2809 | Name this sequence | NAME | NAME |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:2877 | Name this animation | NAME | NAME |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3092 | Delete \u201c | DELETE | DELETE |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3143 | Edit clip | PICKER_GRID | YES_NO | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3409 | Rename sheet | NAME | NAME |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3427 | Remove \u201c | DELETE | DELETE |
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3756 | Baked | RESULT | YES_NO | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:3782 | (no title) | WORKING | NOTICE | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:4679 | Value | NUMBER | NAME | changed
| com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java:5049 | Alignment travels as numbers | FORK | FORK |
| com/fadcam/ui/faditor/sprite/VideoSheetDialog.java:74 | Sprite sheet from a video | YES_NO | YES_NO |
| com/fadcam/ui/faditor/tools/AudioDrawerTabs.java:1386 | from code: title | YES_NO | YES_NO |
| com/fadcam/ui/faditor/tools/FxPanel.java:1081 | from code: param.label | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/tools/FxPanel.java:1828 | Save look | NAME | NAME |
| com/fadcam/ui/faditor/tools/FxPanel.java:1866 | Load \'%1$s\'? | YES_NO | YES_NO |
| com/fadcam/ui/faditor/tools/FxPanel.java:1877 | Delete \'%1$s\'? | DELETE | DELETE |
| com/fadcam/ui/faditor/tools/FxPanel.java:2018 | from code: ctx.getString( | HELP | NOTICE | changed
| com/fadcam/ui/faditor/tools/ObjectDrawer.java:869 | Name this item | NAME | NAME |
| com/fadcam/ui/faditor/tools/PinPickerDialog.java:54 | (no title) | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/faditor/tools/PipDrawerTabs.java:655 | from code: prop.label( | NUMBER | NAME | changed
| com/fadcam/ui/faditor/tools/PipDrawerTabs.java:1500 | Rotation | NUMBER | NAME | changed
| com/fadcam/ui/faditor/tools/PresetRow.java:69 | Delete the look “%1$s”? | DELETE | DELETE |
| com/fadcam/ui/faditor/tools/PresetRow.java:93 | ＋ Save look | NAME | NAME |
| com/fadcam/ui/faditor/tools/sound/SoundGroupSection.java:234 | Rename group | NAME | NAME |
| com/fadcam/ui/faditor/waveform/WaveformVisualizerSettingsSheet.java:492 |  color | PICKER_GRID | NOTICE | changed
| com/fadcam/ui/library/EarlierVersionsSheet.java:53 | Earlier versions of %1$s | PICK | NOTICE | changed
| com/fadcam/ui/library/EarlierVersionsSheet.java:65 | Bring back the version from %1$s? | YES_NO | YES_NO |
| com/fadcam/ui/library/KeptCopiesSheet.java:65 | Earlier copies of %1$s | PICK | NOTICE | changed
| com/fadcam/ui/library/KeptCopiesSheet.java:77 | Bring this copy back? | RESET | YES_NO | changed
| com/fadcam/ui/remote/RemoteCardFragment.java:332 | Allow location? | PERMISSION | YES_NO | changed
| com/fadcam/ui/studio/NewProjectFlow.java:216 | Name your project (%1$d clips) | NAME | NAME |
