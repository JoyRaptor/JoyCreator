# Phone tests that no sweep runs

Written 2026-12-31 from joy-creator `c55abd5bb2`, by reading only: nothing was started, built, moved or changed for it.

**None of the 301 classes below is in any sweep today.** The sweep ("all" in `.github/workflows/avatar-emulator.yml`, every six hours) takes only the folder
`cc/joycreator/avatar/emu`. 46 of them do start by themselves, but only when somebody changes the code they guard (column "where", "own list");
the other 255 run only when a person or a helper names them.

## The counts

| What | Classes |
|---|---|
| In the sweep | 241 |
| Not in it: outside its folder | 293 |
| Not in it: inside its folder, left out by name (`Store...`, the shop's pictures) | 8 |
| **Not in any sweep, together** | **301** |
| of these: can run on an emulator (a few only in part) | 258 |
| of these: need a real phone, or were written for one and never tried elsewhere | 30 |
| of these: need the owner's own clips | 1 |
| of these: dead: one-off repairs of 12-25, done or moot | 2 |
| of these: make shop pictures on an emulator, check nothing (8 in the folder, 1 outside) | 9 |
| of these: a switch for other classes, checks nothing | 1 |
| **Never seen to run, on anything** | **26** |

**How it was counted:** a script read every `.java` file under `app/src/androidTest` (there is no Kotlin there), took comments and quoted words out, and
counted a class when it is not abstract and has a `@Test` of its own or inherits them (one does: `FanPanelsTest`). That gives 293 outside the folder, not the 289 an
earlier count told; why it differs is not known (classes are added every day). 33 helper files outside the folder were left out. No true double was found.

JoyBrush's state walks are not in this list because they are in the sweep already (`JoyBrushWalk...`, `JoyBrushDaily...`). So are the sound walks (`SoundWalk...`).

## How to read the table

- **Last run** comes from the job logs of GitHub's emulator runs (all kept since 11-27; read up to 12-31, 21:33 UTC), and from `tasks/` for phones. Where a result is given it was read
  from the log for that very class; a run's title alone was never taken as a result. Runs with a planted fault, cancelled runs and runs still going are left out.
- **(branch)**: the commit it ran on is not in joy-creator's history, so what landed may differ. A red there can be a red on purpose (the test on the old code).
- **Minutes** are measured on the cloud emulator for the class alone. An empty field: not known.
- A class has 15 minutes there, then it is stopped ("out of time"). Until 12-30 a class whose methods left themselves out could still read as green.
- "own list": it also runs when its code changes, by `take-tests.yml`, `hover-widget.yml`, `hover-widget-fan.yml` or `stu7-motion-emulator.yml`.


## New names in the sweep, to read old logs (12-31)

These are in the sweep. Logs up to 12-31 and older notes have the old name. The new one says which room it opens: by that name the cloud run waits for a slow
picture. All in `cc.joycreator.avatar.emu`; the sweep has 242 classes with the split.

- `ShareInterruptedTest` = `MusicScapeShareInterruptedTest`
- `MusicShareTest` = `MusicScapeShareTest`
- `JoybotTitleMusicTest` = `JoybotTitleScreenMusicTest`
- `FirstWordsAndSongTest` = `TitleScreenFirstWordsAndSongTest`
- `EveryMusicRoomTest` = `EveryMusicScapeRoomTest` and `EveryMusicScapeRoomOthersTest` (split: every second look each, 22 and 21 of the 43)

## Studio, state walks (64)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.looks.StateWalkCaptionTest` | Studio | Captions: a bold word and another style, in preview and film | emulator | 12-31, run 52953494272: green | 5.8 |
| `com.fadcam.looks.StateWalkCaseDoubleTest` | Studio | Changing a title's letter case never shows it twice | emulator | 12-31, run 53035282327: green | 3.5 |
| `com.fadcam.looks.StateWalkClipEffectTest` | Studio | Effects on a clip: seen at once, one Undo each, the same in the film | emulator | 12-31, run 52953494272: green | 5.3 |
| `com.fadcam.looks.StateWalkCropTest` | Studio | Crop: only what the frame kept shows, in preview and film | emulator | 12-31, run 52903858809: green | 4.5 |
| `com.fadcam.looks.StateWalkCutFramesTest` | Studio | A cut keeps every frame up to it | emulator | 12-31, run 52903393186: known fault, still there | 7.1 |
| `com.fadcam.looks.StateWalkCutTapTest` | Studio | A tap exactly on a cut shows the later clip | emulator | 12-31, run 52903393186: green | 5.1 |
| `com.fadcam.looks.StateWalkCutsTest` | Studio | Split, trim and reorder by finger: every picture is the right frame | emulator | 12-31, run 52956667576: green | 8.1 |
| `com.fadcam.looks.StateWalkExportKilledPillTest` | Studio | The Library says so when Android kills an export | emulator | 12-31, run 52968535987: green | 2.2 |
| `com.fadcam.looks.StateWalkExportKilledTest` | Studio | Studio says so when Android kills an export | emulator | 12-31, run 52968535987: green | 1.1 |
| `com.fadcam.looks.StateWalkFastTapTest` | Studio | A tap on a sped-up clip goes where the finger was | emulator | 12-31, run 52885018982: green | 8.5 |
| `com.fadcam.looks.StateWalkFilmCutTest` | Studio | The finished film misses no picture at a cut | emulator | 12-31, run 53005225484 (branch): green | 5.5 |
| `com.fadcam.looks.StateWalkFilterAgainTest` | Studio | The Filter sheet still works after leaving and coming back | emulator | 12-31, run 53008923560: green | 5.8 |
| `com.fadcam.looks.StateWalkFilterReopenTest` | Studio | A filter is still in the film after leaving and coming back | emulator | 12-31, run 53008923560: green | 5.3 |
| `com.fadcam.looks.StateWalkFilterTest` | Studio | Filters: a look on its clip only, copied to all, the same in the film | emulator | 12-31, run 53035282327: green | 7.5 |
| `com.fadcam.looks.StateWalkFlipCropTest` | Studio | Flip on a cropped clip | emulator | 12-31, run 52903858809: green | 6.9 |
| `com.fadcam.looks.StateWalkFrameTest` | Studio | The frame you pause on is the frame that "Export single frame" saves | emulator | 12-31, run 53033355713 (branch): green | 10.0 |
| `com.fadcam.looks.StateWalkKeysTest` | Studio | Keys and their curves, set by hand | emulator | 12-31, run 52956667576: green | 12.8 |
| `com.fadcam.looks.StateWalkLookTablesTest` | Studio | Every look's colours are the same in the preview and the film | emulator | 12-31, run 53035788290 (branch): green, 1 of today's 4 methods | 7.6 |
| `com.fadcam.looks.StateWalkLoopTest` | Studio | The Loop tool: a clip that goes round, at two speeds | emulator | 12-31, run 52905054343: green | 5.7 |
| `com.fadcam.looks.StateWalkMaskAidsTest` | Studio | A new mask shows only its inside; its rim is drawn while editing | emulator | 12-31, run 52999131634: green | 4.3 |
| `com.fadcam.looks.StateWalkMaskCutTest` | Studio | A masked picture survives cuts, a thrown-away start, Undo and leaving | emulator | 12-30, run 52788727201: green | 3.8 |
| `com.fadcam.looks.StateWalkMaskEffectBlendTest` | Studio | A masked effect layer under a picture mixed in with Multiply | emulator | 12-30, run 52835709163: green | 5.7 |
| `com.fadcam.looks.StateWalkMaskEffectTest` | Studio | An effect layer with a mask works only inside it | emulator | 12-31, run 52938766121 (branch): green | 8.0 |
| `com.fadcam.looks.StateWalkMaskMainTest` | Studio | A mask on a clip of the main track: black outside it | emulator | 12-31, run 53015594306: green | 1.4 |
| `com.fadcam.looks.StateWalkMaskMoveTest` | Studio | A mask moves with its picture when told to, and alone when not | emulator | 12-31, run 52976938734: green | 6.5 |
| `com.fadcam.looks.StateWalkMaskPictureTest` | Studio | A mask on a picture, from its own drawer | emulator | 12-31, run 53008362445 (branch): green | 5.7 |
| `com.fadcam.looks.StateWalkMaskStackTest` | Studio | A masked picture in the middle of a stack changes nothing else | emulator | 12-31, run 52941236467 (branch): green | 2.5 |
| `com.fadcam.looks.StateWalkMaskTitleTest` | Studio | A mask on a title | emulator | 12-31, run 52999131634: green | 11.9 |
| `com.fadcam.looks.StateWalkMaskUnderEffectTest` | Studio | A masked picture under an effect layer | emulator | 12-30, run 52835709163: green | 2.8 |
| `com.fadcam.looks.StateWalkMaskVideoTest` | Studio | A mask on a video over the film | emulator | 12-31, run 52935832337 (branch): green | 2.2 |
| `com.fadcam.looks.StateWalkMotionsTest` | Studio | The other title motions and key curves | emulator | 12-31, run 53021616761: green | 9.6 |
| `com.fadcam.looks.StateWalkMovedLineTest` | Studio | After a clip's length changes: how many layers went along, and "Leave them" | emulator | 12-31, run 52897126131: green | 3.9 |
| `com.fadcam.looks.StateWalkNewOnTopTest` | Studio | What is new lies on top | emulator | 12-31, run 52912189660: green | 2.1 |
| `com.fadcam.looks.StateWalkOrderBendTest` | Studio | A bent picture under and over an effect layer | emulator | 12-30, run 52826001914: green | 0.7 |
| `com.fadcam.looks.StateWalkOrderBlendTest` | Studio | Six ways of mixing, under and over effect layers | emulator | 12-30, run 52830478328: green | 2.3 |
| `com.fadcam.looks.StateWalkOrderKeyTest` | Studio | A picture with its green keyed out, under and over effect layers | emulator | 12-30, run 52826001914: green | 0.7 |
| `com.fadcam.looks.StateWalkOverlaySeenTest` | Studio | A film put over the film is seen at once and stays seen | emulator | 12-31, run 53020263009: green | 2.3 |
| `com.fadcam.looks.StateWalkOwnChooserTest` | Studio | The app's own chooser for a film on top | emulator | 12-31, run 52964479329: green | 1.5 |
| `com.fadcam.looks.StateWalkOwnPictureTest` | Studio | A picture from the person's own Library | emulator | 12-31, run 52932462739: green | 1.5 |
| `com.fadcam.looks.StateWalkPauseTest` | Studio | Pausing shows the right frame: mid-clip, at the end, past a transition | emulator | 12-31, run 53035282327: green | 4.7 |
| `com.fadcam.looks.StateWalkPingPongTest` | Studio | Loop there and back again | emulator | 12-31, run 52905054343: green | 5.9 |
| `com.fadcam.looks.StateWalkPipTest` | Studio | A video over the film: moved, sized and turned by finger | emulator | 12-31, run 53020263009: green | 4.8 |
| `com.fadcam.looks.StateWalkPreviewAfterEditTest` | Studio | The paused preview is right after a trim or new speed | emulator | 12-31, run 52917787050: green | 2.1 |
| `com.fadcam.looks.StateWalkRangeTest` | Studio | Exporting only a part of the film | emulator: in part: our FFmpeg is an ARM library and does not run translated | 12-31, run 53008752790: green, a part left out | 5.5 |
| `com.fadcam.looks.StateWalkRegionTest` | Studio | Regions: made by hand, looped, exported | emulator | 12-31, run 53025194596: green, but counted red: its line in the list of known faults was still there (taken out since) | 3.2 |
| `com.fadcam.looks.StateWalkReorderOpenTest` | Studio | The Reorder window follows changes while it is open | emulator | 12-31, run 52950296994: green | 2.7 |
| `com.fadcam.looks.StateWalkSmallCapsTest` | Studio | Small caps, in every font | emulator | 12-31, run 53037097829: green | 3.8 |
| `com.fadcam.looks.StateWalkSmallSixTest` | Studio | The timeline's own time label; no sound cleaning offered on a silent clip | emulator | 12-31, run 53025194596: green | 1.5 |
| `com.fadcam.looks.StateWalkSmallTapTest` | Studio | One tap chooses a title or picture, two open it, also a small one | emulator | 12-31, run 53008923560: green | 2.9 |
| `com.fadcam.looks.StateWalkSpeedCutTest` | Studio | Splits and saved trims keep a fast clip's length | emulator | 12-31, run 52875878073: red; last green 12-31, run 52875758167. The green ran on the branch named for this mend (stu-shortfilm), the red on another branch beside it; both have landed since | 8.5 |
| `com.fadcam.looks.StateWalkSpeedTest` | Studio | The Speed tool: twice and half as fast, in preview and film | emulator | 12-30, run 52858095245: green | 4.3 |
| `com.fadcam.looks.StateWalkSplitLayersTest` | Studio | The scissors cut what is chosen, just after a cut | emulator | 12-31, run 52956667576: green | 1.4 |
| `com.fadcam.looks.StateWalkStillFirstTest` | Studio | A Still before the clip, while playing | emulator | 12-31, run 52934443814: green | 3.4 |
| `com.fadcam.looks.StateWalkStillKeyTest` | Studio | A still picture on a layer: green keyed out, motion blur, right way up | emulator | 12-31, run 52964479329: green | 2.0 |
| `com.fadcam.looks.StateWalkStillPauseTest` | Studio | Pausing inside a Still | emulator | 12-31, run 52934443814: green | 1.1 |
| `com.fadcam.looks.StateWalkStillPlayTest` | Studio | Playing through a Still at the right pace | emulator | 12-31, run 52934443814: green | 1.0 |
| `com.fadcam.looks.StateWalkStillTest` | Studio | A Still holds its frame, the layers move on | emulator | 12-31, run 52934443814: green | 5.2 |
| `com.fadcam.looks.StateWalkTimeBoxesTest` | Studio | The three boxes where a time is typed | emulator | 12-31, run 53038385087: green | 4.9 |
| `com.fadcam.looks.StateWalkTimerTest` | Studio | Counters and timers on a title | emulator | 12-31, run 53021616761: known fault, still there | 6.0 |
| `com.fadcam.looks.StateWalkTitleFitTest` | Studio | A title's letter case and fit to width | emulator | 12-31, run 53037097829: green | 9.8 |
| `com.fadcam.looks.StateWalkTitleMotionTest` | Studio | Titles that rise word by word or are typed letter by letter | emulator | 12-31, run 53020263009: green | 10.1 |
| `com.fadcam.looks.StateWalkTransitionEffectTest` | Studio | The effect transitions (Heart Reveal) | emulator | 12-31, run 52928294327: green | 6.6 |
| `com.fadcam.looks.StateWalkTransitionTest` | Studio | Transitions put in and changed by hand | emulator | 12-31, run 52928294327: green | 10.2 |
| `com.fadcam.looks.StateWalkTurnTest` | Studio | Flip and rotate | emulator | 12-31, run 52903858809: green | 6.7 |

## Capture, state walks (6)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.fadrec.ui.StateWalkCameraTakeTest` | Capture | A camera take from the lobby to its film in the Library, paused and left on the way | emulator: one method for each recorder, a run films with one of them | 12-31, run 53038450557 (branch): red; last green 12-31, run 53033621521. The red says: two new films where one was expected | 4.3 |
| `com.fadcam.fadrec.ui.StateWalkFullTakeTest` | Capture | A full-screen take with everything on: teleprompter, zoom, photo, other camera | emulator: one method for each recorder, a run films with one of them | 12-31, run 53038450557 (branch): green, a part left out | 3.5 |
| `com.fadcam.fadrec.ui.StateWalkSavedNoticeTest` | Capture | The "Saved" notice covers no button of the Library | emulator | 12-31, run 53006858006: green | 1.9 |
| `com.fadcam.fadrec.ui.StateWalkScreenTakeTest` | Capture | A take of the screen, muted, paused and left, to its film in the Library | emulator | 12-31, run 53033621521: green | 2.8 |
| `com.fadcam.fadrec.ui.StateWalkTakeSettingsTest` | Capture | Shape and quality changed before and during a take | emulator: one method for each recorder, a run films with one of them | 12-31, run 53033621521: green, a part left out | 4.5 |
| `com.fadcam.fadrec.ui.StateWalkVoiceTakeTest` | Capture | A take of the voice: bookmark, pause, more recorded onto its end | emulator | 12-31, run 52964550218: green | 3.0 |

## Studio (106)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| **NEVER SEEN TO RUN** `cc.joycreator.ffmpegplan.AacHangTest` | Studio | FFmpeg's sound encoder finishes on a phone (a PC version hung) | phone: our FFmpeg is ARM code, the emulator dies on it | never asked for in the cloud, none told |  |
| `cc.joycreator.ffmpegplan.AndroidRouteTest` | Studio | The hard film jobs done by Android itself, without FFmpeg | emulator | 12-25, run 51756750690 (branch): green | 0.4 |
| `com.fadcam.ui.faditor.motion.emu.ClipLastFramesTest` | Studio | A film whose frames are stored out of order (B-frames: iPhones, downloaded films) keeps the last frames before a cut | emulator | 12-25, run 51782048260 (branch): green | 5.0 |
| `com.fadcam.ui.faditor.audio.emu.DfnOnPhoneTest` | Studio | "Remove background noise" loads its engine and cleans a sound | phone: the voice engine is ARM code | never asked for in the cloud; Note 9, queue 1242: green (POINTS) |  |
| `com.fadcam.doc.emu.DocDrawerTest` | Studio | A document scrolls the same on screen and in the film | emulator | 12-19, run 50426959032 (branch): green | 0.2 |
| `com.fadcam.doc.emu.DocVisBackTest` | Studio | A document's MusicScape background shows in the film | emulator | 12-11, run 48730238911: green | 0.3 |
| `com.fadcam.ui.faditor.motion.emu.ExportSnapshotFailTest` | Studio | An export that cannot read its project says so and offers Retry | emulator | 12-25, run 51798628086 (branch): green | 0.8 |
| `com.fadcam.ui.library.FilmSheetTest` | Studio | Studio's film chooser takes the film that was tapped | emulator | 12-31, run 52888435902: green | 0.8 |
| `com.fadcam.ui.faditor.motion.emu.FilmstripStepsAsideTest` | Studio | The filmstrip lets its reader go while a film on screen waits for the video chip, and still gets every picture | emulator | 12-25, run 51782169196 (branch): green | 0.5 |
| `com.fadcam.ui.faditor.export.FirstSoundReaderTest` | Studio | The first moments of sound in a film are there | emulator | 12-24, run 51553179428 (branch): green | 0.1 |
| `com.fadcam.ui.faditor.motion.emu.KeyframesFilmTest` | Studio | Keyframes in the whole exported FILM look as they do in the paused preview | emulator | 12-24, run 51555611284 (branch): green | 2.2 |
| `com.fadcam.ui.faditor.audio.LiveMp3PlacesTest` | Studio | A lane that begins in the middle of a long MP3 finds its place at once, and it is the very same place | emulator | 12-25, run 51798525463 (branch): green | 0.1 |
| `com.fadcam.ui.faditor.export.emu.MaskFallbackGlTest` | Studio | Four masks still work on a small graphics chip | emulator | 11-28, run 46145244229 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.motion.emu.MotionBlindClipTest` | Studio | Pictures for the blind motion-blur review: cuts, speed, loops | phone: asks for an ARM phone (backward film) | never asked for in the cloud; Note 9, 12-11, entry 360: made its pictures (job STU-7) |  |
| `com.fadcam.ui.faditor.motion.emu.MotionBlindCorpusTest` | Studio | Pictures for the blind motion-blur review: 20 drawn shots | phone: pictures for a person to judge; nothing in it forbids an emulator, not tried | never asked for in the cloud; Note 9, 12-11, entry 390: made its pictures (job STU-7) |  |
| `com.fadcam.ui.faditor.motion.emu.MotionBlindFootageTest` | Studio | Pictures for the blind motion-blur review: real footage | owner's media: private clips, pushed by hand | 12-31, run 53008286946 (branch): left itself out; Note 9, 12-11, entry 320: made its pictures (job STU-7) |  |
| `com.fadcam.ui.faditor.motion.emu.MotionCardScreenshotTest` | Studio | The Motion Blur card, driven by finger | emulator; own list | 12-31, run 52921218137: green | 0.1 |
| `com.fadcam.ui.faditor.motion.emu.MotionCharacterBlurTest` | Studio | An Avatar Studio character in Studio, moving fast across the frame while it acts (head turned, mouth open) | emulator; own list | 12-31, run 52921218137: green | 0.1 |
| `com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest` | Studio | Video trails: a long trail on filmed video, from its real earlier frames | emulator: in part: reverse bakes need an arm64 device; own list | 12-31, run 53022237445: green, a part left out | 11.3 |
| `com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest` | Studio | Filmed video with Motion Blur in a project WITH a transition | emulator; own list | 12-31, run 52921218137: red; last green 12-30, run 52743319464 (branch) | 3.1 |
| `com.fadcam.ui.faditor.motion.emu.MotionGalleryTest` | Studio | A look book of the motion blur, for the owner | emulator; own list | 12-31, run 52921218137: green | 0.8 |
| `com.fadcam.ui.faditor.motion.emu.MotionLayerBlurTest` | Studio | Motion Blur on an effect layer, through the real export | emulator; own list | 12-31, run 52921218137: green | 4.8 |
| `com.fadcam.ui.faditor.motion.emu.MotionOrderLayersTest` | Studio | Layer order, preview against film: videos and MusicScape | emulator; own list | 12-31, run 52921218137: green | 12.0 |
| `com.fadcam.ui.faditor.motion.emu.MotionOrderLoopsTest` | Studio | Layer order, preview against film: loops and captions | emulator: in part: reverse bakes need an arm64 device; own list | 12-31, run 52921218137: green, a part left out | 9.2 |
| `com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest` | Studio | Layer order: the preview draws what the film gets | emulator; own list | 12-31, run 53015594306: red; last green 12-31, run 52995776687 | 9.6 |
| `com.fadcam.ui.faditor.motion.emu.MotionOrderTitlesTest` | Studio | Layer order, preview against film: titles and sprites | emulator; own list | 12-31, run 52921218137: green | 10.1 |
| `com.fadcam.ui.faditor.motion.emu.MotionOrderTransitionsTest` | Studio | Layer order, preview against film: transitions | emulator; own list | 12-31, run 52921218137: green | 11.7 |
| `com.fadcam.ui.faditor.motion.emu.MotionPlayingTimingTest` | Studio | How long a playing blurred clip takes per frame on a phone | phone: a phone's graphics chip | 12-31, run 53000373316 (branch): left itself out; Note 9, 12-11, entry 220: median 3.65 ms (POINTS) |  |
| `com.fadcam.ui.faditor.motion.emu.MotionTimingTest` | Studio | How long motion blur takes on a phone's graphics chip | phone: only the times count, and an emulator's say nothing; there it takes 15 to 30 minutes; own list | 12-31, run 53000373316 (branch): red: out of time, 0 of today's 1 methods; last green 12-31, run 52921218137; Note 9, 12-09: timed (STATE) | 30.0 |
| `com.fadcam.ui.faditor.motion.emu.MotionTrailGlTest` | Studio | The motion trail draws as its look says | emulator; own list | 12-31, run 52921218137: green | 0.1 |
| `androidx.media3.transformer.MuxerKeepsGoingTest` | Studio | An export never stops half way because sound and picture wait for each other | emulator | 12-25, run 51726494639 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.oldfilm.OldRecordingDoorsTest` | Studio | How an old recording comes in, without the editor | emulator | 12-24, run 51611630675 (branch): green | 0.1 |
| `com.fadcam.ui.faditor.oldfilm.OldRecordingTest` | Studio | An old screen recording is put right with one button | phone: our FFmpeg is ARM code, the emulator dies on it | 12-24, run 51580419699 (branch): died; Note 9, queue 1377: green (STATE) |  |
| **NEVER SEEN TO RUN** `com.fadcam.looks.OnlineLibraryPhoneTest` | Studio | "My online library" step by step on a real phone | phone: written for a phone; needs the internet | never asked for in the cloud, none told |  |
| `com.fadcam.ui.faditor.motion.emu.PictureShadeTest` | Studio | A picture clip (a photo) exports in its own shade, the shade the preview draws | emulator | 12-16, run 49862809720 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.export.PipBendExportLatchTest` | Studio | A bent video over the film is bent in the film too | emulator | 12-10, run 48602538644 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.export.PipBendGlTest` | Studio | A bent video looks the same in preview and film | emulator | 12-10, run 48606071722 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.export.PipPuppetGlTest` | Studio | A pinned (puppet) video looks the same in preview and film | emulator | 12-10, run 48500226914 (branch): green | under 0.1 |
| `com.fadcam.ui.faditor.motion.emu.PreviewSurfaceTest` | Studio | The effects preview's surface is taken away while the engine is still starting | emulator | 12-25, run 51748780140 (branch): green | 0.2 |
| **NEVER SEEN TO RUN** `com.fadcam.ui.faditor.audio.emu.RainVoiceEmuTest` | Studio | Voice clean-up on a voice in the rain | phone: the voice engine is ARM code: the emulator dies before the test begins | 12-18, run 50221518880 (branch): died; the same check runs on phones by the debug door, not by this class |  |
| **NEVER SEEN TO RUN** `com.fadcam.looks.ReturningCopyTest` | Studio | One-off repair of one project on one phone, 12-25 | dead: one-off repair of 12-25, its work is done or moot | never asked for in the cloud, none told |  |
| **NEVER SEEN TO RUN** `com.fadcam.looks.ReturningRestoreTest` | Studio | One-off repair of one project on one phone, 12-25 | dead: one-off repair of 12-25, its work is done or moot | never asked for in the cloud; not told; the later repair's own notes speak of it as done |  |
| `com.fadcam.ui.faditor.motion.emu.SlideCodeButtonsTest` | Studio | The three buttons under the Slide code sheet's box, Copy all, Paste replace and Apply | emulator | 12-30, run 52681928183: green | 1.5 |
| `com.fadcam.ui.faditor.motion.emu.SlideFilmSurvivesTest` | Studio | A web card that crashes while filmed does not end the app | emulator | 12-25, run 51788551971 (branch): green | 0.6 |
| `com.fadcam.ui.faditor.motion.emu.SlideViewSurvivesTest` | Studio | A web card that crashes on show does not end the app | emulator | 12-29, run 52578170413 (branch): green | 3.2 |
| `com.fadcam.looks.SoundDrawerRoomTest` | Studio | The sound drawer never lies over other controls | emulator | 12-30, run 52845853966: green | 1.9 |
| `com.fadcam.ui.faditor.motion.emu.SoundSpeedExportTest` | Studio | A sound clip's own speed, in Studio's real exporter | emulator | 12-25, run 51798525463 (branch): green | 0.2 |
| `com.fadcam.ui.faditor.motion.emu.SpeedFrameTimingTest` | Studio | A one-frame export of a sped-up clip is the film frame the preview shows | emulator | 12-24, run 51549309939 (branch): green | 2.4 |
| `com.fadcam.looks.StateRowsLooksTest` | Studio | Four small promises of the feature list that were never looked at | emulator | 12-24, run 51598692668 (branch): green | 3.9 |
| `com.fadcam.ui.faditor.motion.emu.StillHoldShadeTest` | Studio | A clip that holds its last frame (still loop) holds it in the clip's own shade | emulator | 12-31, run 52897126131: green | 0.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioBendMainTest` | Studio | Bend on a clip of the main track, by hand | emulator | 12-31, run 52900130365 (branch): green | 1.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioBusyTapTest` | Studio | A quick tap is a tap however busy the app is, and drawing a card's own film does not keep it busy for long | emulator | 12-31, run 53007507251: green | 2.8 |
| `com.fadcam.ui.faditor.motion.emu.StudioCaptionsTest` | Studio | Captions under hard use (12-24): what the editor's preview draws is what the film gets | emulator | 12-25, run 51735582334 (branch): green | 5.6 |
| `com.fadcam.ui.faditor.motion.emu.StudioCardOnTopTest` | Studio | A card that lies on top of the video, changed by hand: a tap selects it, two open its drawer, one change is one Undo | emulator | 12-31, run 53007507251: green | 1.0 |
| **NEVER SEEN TO RUN** `com.fadcam.ui.faditor.motion.emu.StudioChipFullTest` | Studio | A film refused by a full video chip plays once there is room | phone: needs a real video chip that fills up | never asked for in the cloud, none told |  |
| `com.fadcam.ui.faditor.motion.emu.StudioClipInFrontTest` | Studio | Another clip takes the place of the selected one: put in front of it, moved there, or left there by a delete | emulator | 12-31, run 52895080996: green | 7.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioCompDrawerUndoTest` | Studio | Mask, Chroma and Blend edits of a video are one Undo each | emulator | 12-25, run 51752974814 (branch): green | 0.6 |
| `com.fadcam.ui.faditor.motion.emu.StudioCropAndTakeSoundTest` | Studio | Crop, and taking the sound out of a film, in the real editor by its own buttons: what Done, Cancel, Reset | emulator | 12-31, run 52904906242: green | 1.3 |
| `com.fadcam.ui.faditor.motion.emu.StudioCutShortTest` | Studio | The phone rings, or turns, while a finger is still dragging something on the timeline | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-30 to 12-30: 8 of 8 green. Asked for whole: 12-31, run 52894349504: red: out of time, 5 of today's 8 methods | 23.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioDrawerToggleUndoTest` | Studio | Mute and Lock in the sound drawer are one Undo each | emulator | 12-11, run 48809192703 (branch): red; last green 12-11, run 48809128193 (branch) | 0.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioEditBracketTest` | Studio | Every edit is one step, and layers move with their clip | emulator | 12-25, run 51782169196 (branch): green | 1.0 |
| `com.fadcam.ui.faditor.motion.emu.StudioEveryEffectTest` | Studio | Every effect, blend, mask, transition and key Studio has: the paused preview against the film's own frame | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-30 to 12-31: 59 of 62 green; known fault, still there: effectsOnAClip2, effectsOnAStill2; no result found: tidyFilmsLeftOnThePhone | 544.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioFlickTest` | Studio | A flick that begins on a clip's end does not trim it | emulator | 12-25, run 51798628086 (branch): red; last green 12-24, run 51559741182 (branch). Red in every run of 12-25 that gave a result, all on side branches; not run since | 8.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioFrameZoomTest` | Studio | Frames by deep zoom, in the real editor: a TEST film whose block moves every frame, the timeline zoomed all the way in | emulator | 12-25, run 51782048260 (branch): green | 1.3 |
| `com.fadcam.ui.faditor.motion.emu.StudioFullFilmTest` | Studio | An hour of film in 300 clips under 20 full lanes, every clip with its words as captions | emulator | 12-29, run 52630059898 (branch): green | 4.0 |
| `com.fadcam.ui.faditor.motion.emu.StudioHoldsTogetherTest` | Studio | Hold and sweep to pick things, on the timeline and in a sound | emulator | 12-24, run 51506300049 (branch): green | 7.8 |
| `com.fadcam.ui.faditor.motion.emu.StudioHtmlFileTest` | Studio | "Open an HTML file" in the Slide code sheet, and Import .html file, in the real editor | emulator | 12-29, run 52571812553 (branch): green | 4.2 |
| `com.fadcam.ui.faditor.motion.emu.StudioInAHurryTest` | Studio | Every drawer, used by someone who does not wait: a slider is pulled half way and, the finger still down, Undo is pressed | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-25 to 12-31: 17 of 17 green. Asked for whole: 12-31, run 52891178805: red, 4 of today's 17 methods | 34.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioLinkMenuTest` | Studio | The project menu (tap the film's name, More) has "Link selected" and "Unlink selected" | emulator | 12-30, run 52791257250 (branch): red; last green 12-30, run 52791159539 (branch) | 0.9 |
| `com.fadcam.ui.faditor.motion.emu.StudioManyLooksTest` | Studio | Looks under hard use (12-24): twenty on one film; a sprite sheet, a title, captions and a lyric look at one moment | emulator | 12-25, run 51719050359 (branch): green | 11.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioMarksChipTest` | Studio | The "3 marks" stepper over the preview steps aside while a drawer lies where it is, and comes back with the drawer closed | emulator | 12-24, run 51667289795 (branch): green | 0.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioMaskNoteTest` | Studio | The Mask tab no longer says a mask shows only in the film | emulator | 12-30, run 52846252110 (branch): green | 0.3 |
| `com.fadcam.looks.StudioMenusLooksTest` | Studio | Studio's menus opened by finger and photographed | emulator: its verdicts stand in the log only, green says no more than that it ran through | 12-24, run 51645634121 (branch): green | 3.9 |
| `com.fadcam.ui.faditor.motion.emu.StudioMessyExportTest` | Studio | The messy film, untouched, comes out of the exporter: whole, and with one kind of thing left out at a time | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-25 to 12-25: 16 of 16 green. Asked for whole: 12-25, run 51796989659 (branch): red: out of time | 27.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioMessyFilmTest` | Studio | A long, messy film, edited the way an impatient person does: cuts, deletes, copies, trims, transitions | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-29 to 12-29: 5 of 6 green; red: messFourOverlapping. Asked for whole: 12-31, run 52903614195: red: out of time, 1 of today's 6 methods. The red one is row STU-playhead in POINTS | 33.6 |
| `com.fadcam.ui.faditor.motion.emu.StudioMissingReportTest` | Studio | A project whose clips are missing opens the Media Catalog by itself | emulator | 12-11, run 48847180686 (branch): green | 0.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioNamesTest` | Studio | Link asks what to follow and offers a list of names; a pin is named from that list; "Hat follows Bob | emulator | 12-24, run 51512552438 (branch): green | 1.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioNewFromPictureTest` | Studio | "Start new project" from pictures alone, as someone holding only a photo would: its sheet | emulator | 12-25, run 51798955489 (branch): green | 0.6 |
| `com.fadcam.ui.faditor.motion.emu.StudioOnlineLibraryTest` | Studio | "My online library" in the real editor: the address typed once, a style, a picture and a font picked | emulator | 12-25, run 51801618077 (branch): green | 6.9 |
| `com.fadcam.ui.faditor.motion.emu.StudioPausedPictureTest` | Studio | Paused, a small picture shows the playhead's own moment where there is no film under it: in a project of sounds | emulator | 12-31, run 53025974366: green | 1.7 |
| `com.fadcam.ui.faditor.motion.emu.StudioReaderTest` | Studio | Studio's timeline worked by a screen reader | emulator | 12-24, run 51677741929 (branch): green | 3.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioRelinkTest` | Studio | Files another app moved, deleted or cut short, in the real editor | emulator | 12-25, run 51782048260 (branch): green | 1.9 |
| `com.fadcam.ui.faditor.motion.emu.StudioSaveAndCopyTest` | Studio | A full phone, Copy with anything selected, and going back to the original files: nothing is lost and one Undo is one Undo | emulator | 12-31, run 52912189660: green | 1.8 |
| `com.fadcam.ui.faditor.motion.emu.StudioSheetUndoTest` | Studio | Speed and Flip in the real editor: whatever a visit to the sheet did, one Undo puts back, and one Redo does again | emulator | 12-30, run 52708857897 (branch): green | 0.7 |
| **NEVER SEEN TO RUN** `com.fadcam.looks.StudioSheetsLookTest` | Studio | Pivot, puppet and Audio tab opened and photographed | phone: pictures for a person to look at, on a Note 9; not tried on an emulator | never asked for in the cloud, none told |  |
| `com.fadcam.fadrec.ui.StudioSheetsTest` | Studio | Studio's small sheets by finger: canvas, flip, speed, add | emulator | 12-30, run 52708857897 (branch): green | 3.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioShortAnimTest` | Studio | A four-frame JoyBrush animation (a third of a second) sent to Studio as a new project, through JoyBrush's own door | emulator | 12-25, run 51748867149 (branch): green | 0.8 |
| `com.fadcam.ui.faditor.motion.emu.StudioSoundDeskTest` | Studio | Editing sound in the real editor with a finger's own events: the Sound door, the close-up | emulator: in part:  | 12-29, run 52630059898 (branch): green, a part left out | 4.7 |
| `com.fadcam.ui.faditor.motion.emu.StudioSoundLongTest` | Studio | Sound edits on a 20 minute talk stay quick | emulator: too long for one go of 15 minutes: by its methods | method by method, 12-29 to 12-29: 2 of 3 green; no result found: tidying | 8.3 |
| `com.fadcam.looks.StudioSoundLooksTest` | Studio | Studio's sound cards, Before / After, Bleep, volume keys | emulator: its verdicts stand in the log only, green says no more than that it ran through | 12-24, run 51648982141 (branch): green | 2.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest` | Studio | Projects of sounds only, in the real editor | emulator | 12-25, run 51798525463 (branch): green | 2.4 |
| `com.fadcam.ui.faditor.motion.emu.StudioSpeedTest` | Studio | A clip's speed changed with the Speed sheet, dragged past every speed on the way as a finger does | emulator | 12-25, run 51782169196 (branch): green | 3.7 |
| `com.fadcam.ui.faditor.motion.emu.StudioTransitionTapTest` | Studio | A transition answers a finger as every other object does; a linked clip asks in gap mode too; an editor left alone rests | emulator | 12-31, run 52874269801 (branch): green | 1.9 |
| `com.fadcam.ui.faditor.motion.emu.StudioTwoTapsTest` | Studio | Two quick taps on a sound nobody had picked open its drawer | emulator | 12-31, run 52890627804 (branch): green | 2.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioUndoPreviewTest` | Studio | Undo and Redo keep the preview right | emulator | 12-25, run 51752974814 (branch): green | 1.1 |
| `com.fadcam.ui.faditor.motion.emu.StudioVizSliderUndoTest` | Studio | One drag on a MusicScape slider is one Undo | emulator | 12-25, run 51752974814 (branch): green | 0.5 |
| `com.fadcam.ui.faditor.motion.emu.StudioVoiceTakeTest` | Studio | Recording a voice over a film in the real editor, used hard | emulator | 12-25, run 51770977125 (branch): green | 4.2 |
| `com.fadcam.ui.faditor.motion.emu.StudioWebCardsTest` | Studio | Cards that use the web, in the real editor: a pasted card asks once; the person's own never does; a copy is offered | emulator | 12-29, run 52574441794 (branch): green | 1.7 |
| `com.fadcam.ui.faditor.motion.emu.TextEntranceParityTest` | Studio | A flickering title is the same in the preview and the film | emulator | 12-09, run 48403020288 (branch): green | 6.6 |
| **NEVER SEEN TO RUN** `cc.joycreator.ffmpegplan.ToolkitCopiesTest` | Studio | FFmpeg's copies and joins, as the app asks for them | phone: our FFmpeg is ARM code, the emulator dies on it | 12-25, run 51753375640 (branch): died |  |
| **NEVER SEEN TO RUN** `cc.joycreator.ffmpegplan.ToolkitReverseTest` | Studio | FFmpeg's backward copy of a clip | phone: our FFmpeg is ARM code, the emulator dies on it | 12-25, run 51753375640 (branch): died |  |
| **NEVER SEEN TO RUN** `cc.joycreator.ffmpegplan.ToolkitStartsTest` | Studio | FFmpeg's version, licence and encoders | phone: our FFmpeg is ARM code, the emulator dies on it | 12-25, run 51753375640 (branch): died |  |
| **NEVER SEEN TO RUN** `cc.joycreator.ffmpegplan.ToolkitX264Test` | Studio | FFmpeg really makes an H.264 film | phone: our FFmpeg is ARM code, the emulator dies on it | 12-25, run 51753375640 (branch): died |  |
| **NEVER SEEN TO RUN** `com.fadcam.ui.faditor.audio.VoiceAwkwardPhoneTest` | Studio | Voice clean-up on awkward sound, with the phone's FFmpeg | phone: our FFmpeg is ARM code, the emulator dies on it | 12-24, run 51611630675 (branch): left itself out; queued for the Note 9 as 1502; no result told |  |
| **NEVER SEEN TO RUN** `com.fadcam.ui.faditor.motion.emu.VoiceCleanShortTrackTest` | Studio | "Remove noise" on a clip whose sound stops before the clip ends | phone: our FFmpeg is ARM code, the emulator dies on it | never asked for in the cloud; queued for a phone as 1243 and 1244; no result told |  |
| `cc.joycreator.wiki.WikiCardDrawTest` | Studio | The Wikipedia card: long titles in many languages fit | emulator | 12-31, run 52967260277: green | 0.3 |

## JoyBrush (7)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.looks.JbLongLooksTest` | JoyBrush | A long lecture and a big collage in JoyBrush: nothing is lost on leaving | emulator: its verdicts stand in the log only, green says no more than that it ran through | 12-29, run 52626735851 (branch): green | 9.5 |
| **NEVER SEEN TO RUN** `com.fadcam.looks.JbOpenTimesLooksTest` | JoyBrush | How long heavy drawings take to open | phone: written for a phone's times; not tried on an emulator | never asked for in the cloud, none told |  |
| **NEVER SEEN TO RUN** `com.fadcam.looks.JbTodayLooksTest` | JoyBrush | JoyBrush boards: side buttons, short window, painting on them | phone: written for a phone; nothing in it forbids an emulator, not tried | never asked for in the cloud; result not told; a commit of 12-25 says its pen left no stroke on the Note 9 |  |
| `com.fadcam.looks.JbWideColourTest` | JoyBrush | A wide-colour photo keeps its colour in JoyBrush | emulator | 12-29, run 52635199148: green | 0.1 |
| **NEVER SEEN TO RUN** `com.fadcam.looks.ReturningDrawingLooksTest` | JoyBrush | A drawing with a photo, painted on, animated and sent to Studio | phone: written for a phone; nothing in it forbids an emulator, not tried | never asked for in the cloud, none told |  |
| `cc.joycreator.rooms.RoomBrushTest` | JoyBrush | JoyBrush opens by its own icon | emulator | 12-30, run 52670852149 (branch): green | 0.4 |
| `com.fadcam.fadrec.ui.ScreenDrawingInJoyBrushTest` | JoyBrush | A drawing made with the floating recorder opens the same in JoyBrush | emulator | 12-30, run 52754833685: green | 1.8 |

## Capture and the floating recorder (55)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.services.AskOnceTest` | Capture and the floating recorder | Android's "start recording?" is asked once, not every take | emulator; own list | 12-30, run 52769838192: green | 2.4 |
| `com.fadcam.fadrec.ui.BothCamerasTest` | Capture and the floating recorder | Two cameras at once in Capture, by touch: chosen in the lens row, the small picture's place and size, and a whole take | emulator | 12-30, run 52755616191: green | 2.3 |
| `com.fadcam.fadrec.ui.CameraPageTest` | Capture and the floating recorder | The camera page: by touch, every choice changes the picture on it, and the film made next is that picture | emulator | 12-30, run 52748780158: green | 10.8 |
| `com.fadcam.services.CameraWontOpenTest` | Capture and the floating recorder | Android refuses the camera (a work phone, another app, a Deny): the app must not go on saying "Recording" | emulator; own list | 12-30, run 52769838192: green | 0.3 |
| `com.fadcam.services.EmptyTakeTest` | Capture and the floating recorder | Only a file with no film at all is ever taken away; a file with any film, or one that makes no sense, stays | emulator; own list | 12-30, run 52769838192: green | under 0.1 |
| `com.fadcam.fadrec.ui.FanDrawTest` | Capture and the floating recorder | Everything about drawing on the screen, from the fan | emulator; own list | 12-31, run 53028812767: green | 14.4 |
| `com.fadcam.fadrec.ui.FanFilmTest` | Capture and the floating recorder | A real take made with the fan: what the film itself catches of it | emulator; own list | 12-31, run 53028812767: green | 1.9 |
| `com.fadcam.fadrec.ui.FanMenuTest` | Capture and the floating recorder | The fan answers the same contract as the classic menu, and what only the fan does | emulator; own list | 12-31, run 53028812767: green | 11.4 |
| `com.fadcam.fadrec.ui.FanOnPhoneTest` | Capture and the floating recorder | Two real takes with the fan, one right after the other | emulator: the emulator allows itself; a phone only when asked | 12-30, run 52754832987: green | 2.8 |
| `com.fadcam.fadrec.ui.FanPanelsTest` | Capture and the floating recorder | Layers, pages and projects from the fan (the Hover panels' ten tests, on the fan) | emulator; own list | 12-31, run 53028812767: green | 10.0 |
| `com.fadcam.fadrec.ui.FillFitTest` | Capture and the floating recorder | Fill and Fit in the film itself: every spot of the film is the right place of the screen | emulator | 12-30, run 52754832987: green | 3.0 |
| `com.fadcam.media.FilmFileTest` | Capture and the floating recorder | Our film file is byte for byte the one it replaced | emulator; own list | 12-30, run 52769838192: green | 0.3 |
| `com.fadcam.fadrec.ui.FilmTruthTest` | Capture and the floating recorder | What is shown is what is saved: every shape and size, upright and sideways | emulator | 12-30, run 52754381244: green | 12.0 |
| `com.fadcam.services.FilmlessTakeTest` | Capture and the floating recorder | A take whose pictures never reach the file: it says so and starts again by itself; when that fails too, it stops and says so | emulator; own list | 12-30, run 52769838192: green | 4.2 |
| **NEVER SEEN TO RUN** `com.fadcam.fadrec.ui.FilmsOnPhoneTest` | Capture and the floating recorder | Every shape and quality of this phone's camera, filmed for real | phone: a real camera; only when asked with phoneTakes | 12-30, run 52754832987: left itself out |  |
| `com.fadcam.services.FirstPictureTest` | Capture and the floating recorder | How long a camera take waits for its first picture, ours and the old recorder's by turns, the same number of times | emulator; own list | 12-30, run 52769838192: green | 8.0 |
| `com.fadcam.fadrec.ui.FullCameraTest` | Capture and the floating recorder | Capture's picture filling the screen, by touch: in and out, a whole take, every tool, and lying on its side | emulator | 12-30, run 52754381244: green | 3.4 |
| `com.fadcam.fadrec.ui.HoverBubbleTest` | Capture and the floating recorder | The hover widget's contract: the webcam bubble and the floating visualiser | emulator; own list | 12-31, run 53028812759: green | 3.9 |
| `com.fadcam.fadrec.ui.HoverDrawTest` | Capture and the floating recorder | The hover widget's contract: drawing on the screen, text, shapes, picking and moving things | emulator; own list | 12-31, run 53028812759: green | 12.7 |
| `com.fadcam.fadrec.ui.HoverMenuTest` | Capture and the floating recorder | The hover widget's contract: start and stop, the tab, the menu, the compact bar, recording | emulator; own list | 12-31, run 53028812759: green | 5.6 |
| `com.fadcam.fadrec.ui.HoverPanelsTest` | Capture and the floating recorder | The hover widget's contract: layers, pages and projects | emulator; own list | 12-31, run 53028812759: green | 7.6 |
| `com.fadcam.ui.faditor.motion.emu.KeyboardSheetsTest` | Capture and the floating recorder | Two number sheets stay above the keyboard | emulator | 12-31, run 53027744660 (branch): green | 0.8 |
| `com.fadcam.services.LateEngineTest` | Capture and the floating recorder | The picture engine starts late: the take still films; one that never can leaves no empty file and is not called saved | emulator; own list | 12-30, run 52769838192: green | 1.7 |
| **NEVER SEEN TO RUN** `com.fadcam.services.LectureOnPhoneTest` | Capture and the floating recorder | A real lecture of 22 minutes on a real phone | phone: a real camera for 22 minutes; only with phoneTakes | never asked for in the cloud, none told |  |
| `com.fadcam.fadrec.ui.LivePagesTest` | Capture and the floating recorder | The sound page and the stamp page: what they show is what a take keeps | emulator | 12-30, run 52747595063: green | 4.4 |
| `com.fadcam.fadrec.ui.LivePillPlaceTest` | Capture and the floating recorder | The small recording clock covers no title, arrow or tab | emulator | 12-30, run 52747595063: green | 5.1 |
| `com.fadcam.services.LongTakeTest` | Capture and the floating recorder | A lecture: a long take in many files | emulator; own list | 12-30, run 52769838192: green | 11.2 |
| `com.fadcam.services.NoFilmTest` | Capture and the floating recorder | The phone fills up in a take's first seconds: no film got in, so no file stays and nothing is called saved | emulator; own list | 12-30, run 52769838192: green | 0.9 |
| `com.fadcam.services.OldRecorderDefaultTest` | Capture and the floating recorder | Somebody who never touched the tick "The old recorder" films with the old recorder, until ours has filmed on real phones | emulator; own list | 12-30, run 52769838192: green | 0.9 |
| `com.fadcam.services.OldRecorderTakesTest` | Capture and the floating recorder | The old recorder still films when its tick is on | emulator | 12-30, run 52743584966: green | 1.9 |
| `com.fadcam.services.OurCameraWorkTest` | Capture and the floating recorder | Our camera service: whole takes, several files, pauses, a lost camera | emulator | 12-30, run 52743584966: green | 5.2 |
| `com.fadcam.services.OursForUiTakesTest` | Capture and the floating recorder | Not a test: tells the emulator which recorder the next classes film with | emulator: a switch for other classes, checks nothing | 12-31: did its work | 0.1 |
| `com.fadcam.fadrec.ui.OverPictureTest` | Capture and the floating recorder | "Over the picture": its page, and the way to it from the camera picture, before a take and during one | emulator; own list | 12-30, run 52769838192: green | 5.9 |
| `com.fadcam.opengl.PainterTwinTest` | Capture and the floating recorder | Our painter of a take draws what the old one drew, pixel by pixel | emulator; own list | 12-30, run 52769838192: green | 0.2 |
| `com.fadcam.services.PhoneInTroubleTest` | Capture and the floating recorder | The phone gets hot, runs out of battery or fills up in the middle of a take | emulator; own list | 12-30, run 52769838192: green | 3.6 |
| `com.fadcam.services.QuickThumbTest` | Capture and the floating recorder | Start, Stop and Start again within two seconds | emulator; own list | 12-30, run 52769838192: green | 2.8 |
| `com.fadcam.fadrec.ui.RecordStateTest` | Capture and the floating recorder | Nobody has to guess what mode they are in: recording is red and swells, paused is yellow and blinks | emulator; own list | 12-31, run 53028812767: green | 0.5 |
| `com.fadcam.services.ResumeUnseenTest` | Capture and the floating recorder | A camera take paused and resumed out of sight goes on filming | emulator; own list | 12-30, run 52769838192: green | 0.9 |
| `com.fadcam.fadrec.ui.ScanPageTest` | Capture and the floating recorder | The scanner's page, by what a person touches | emulator | 12-30, run 52743587810: green | 2.5 |
| `com.fadcam.fadrec.ui.ScanTakeTest` | Capture and the floating recorder | The scanner leaves the camera to a take, with the real recorders, and no scan is lost without a word | emulator | 12-30, run 52743587810: green | 2.2 |
| `com.fadcam.fadrec.ui.ScreenPageTest` | Capture and the floating recorder | The screen recorder's page shows the size and turn the next recording has | emulator | 12-30, run 52755616191: green | 3.2 |
| `com.fadcam.fadrec.ui.ScreenPaintOnPhoneTest` | Capture and the floating recorder | How smooth JoyBrush's canvas is over a screen recording | emulator: in part: only when phonePaint is long | 12-30, run 52754833317: green, a part left out | 5.3 |
| `com.fadcam.services.ScreenTakesTest` | Capture and the floating recorder | What a take of the screen promises besides its film: nothing pressed is lost, muted stays muted, the time goes on | emulator; own list | 12-31, run 53038450557 (branch): green | 2.1 |
| `com.fadcam.ui.faditor.motion.emu.ScreenTurnRecordingTest` | Capture and the floating recorder | A screen recording that is turned is not shrunk between black bars | emulator | 12-30, run 52743587810: green | 0.5 |
| `com.fadcam.services.SilentMicTest` | Capture and the floating recorder | A microphone that gives nothing: the film is kept from its first second, the microphone is opened again, the person is told | emulator; own list | 12-30, run 52769838192: green | 4.7 |
| `com.fadcam.services.SlowCardTest` | Capture and the floating recorder | The storage takes six seconds to give each next file of a take: the picture does not stand still for it | emulator; own list | 12-30, run 52769838192: green | 4.2 |
| `com.fadcam.services.SlowPicturesTest` | Capture and the floating recorder | A phone that is so busy that it draws only four pictures a second: the film is less smooth, and every word is in it | emulator; own list | 12-30, run 52769838192: green | 1.5 |
| `com.fadcam.services.StallTest` | Capture and the floating recorder | The pictures stop reaching the file later in a take: what was filmed is kept, the take goes on in a new file | emulator; own list | 12-30, run 52769838192: green | 3.5 |
| `cc.joycreator.stamp.StampTest` | Capture and the floating recorder | What is stamped on a film is true: the right square of the map, the right street and weather, and "--" for the unknown | emulator | 12-25, run 51765514244 (branch): green | 0.1 |
| `com.fadcam.services.StillScreenTest` | Capture and the floating recorder | A recording of a still screen: sound and picture stay as long as each other | emulator; own list | 12-30, run 52769838192: green | 1.0 |
| `com.fadcam.services.StopAtTheCutTest` | Capture and the floating recorder | Stop is pressed while the take's next file is still being opened by a slow card | emulator; own list | 12-30, run 52769838192: green | 2.4 |
| `com.fadcam.services.TakenAwayTest` | Capture and the floating recorder | The camera or the microphone is taken in the middle of a take and given back: the take goes on | emulator; own list | 12-30, run 52769838192: green | 3.8 |
| `com.fadcam.fadrec.ui.TorchPageTest` | Capture and the floating recorder | The torch on a phone, with a pretend lamp: an emulator has none | emulator | 12-30, run 52743587810: green | 5.2 |
| **NEVER SEEN TO RUN** `com.fadcam.looks.TorchRealTest` | Capture and the floating recorder | The phone's real lamp, as Android itself reports it: it lights, and goes out by itself | phone: needs a real lamp | never asked for in the cloud, none told |  |
| `com.fadcam.services.TwoCamerasInTroubleTest` | Capture and the floating recorder | Filming with both cameras when one of them goes, or when no picture comes | emulator; own list | 12-30, run 52769838192: green | 3.8 |

## Joybot (5)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.ui.faditor.motion.emu.JoybotLongDayTest` | Joybot | Joybot over a long day: "undo that" never takes the person's own work | emulator | 12-24, run 51550082828 (branch): green | 2.7 |
| `com.fadcam.ui.faditor.motion.emu.JoybotReachTest` | Joybot | Joybot's Studio tools, each undone to the letter | emulator | 12-29, run 52602821541 (branch): green | 5.3 |
| `com.fadcam.ui.faditor.motion.emu.JoybotUndoNamesTest` | Joybot | Joybot's Undo says what it takes back | emulator | 12-25, run 51798628086 (branch): red: out of time; last green 12-24, run 51618515106 (branch). Red in every run of 12-25 that gave a result, all on side branches; not run since | 4.0 |
| **NEVER SEEN TO RUN** `com.fadcam.ui.faditor.ai.joybot.PeopleFinderPhoneTest` | Joybot | Joybot finds three people in a photo and cuts one out | phone: the body finder is ARM code | never asked for in the cloud, none told |  |
| `cc.joycreator.rooms.RoomJoybotTest` | Joybot | Joybot can put a room's icon on the home screen | emulator | 12-30, run 52670852149 (branch): green | 0.6 |

## Avatar room (2)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.looks.AvatarStateRowsLooksTest` | Avatar room | Avatar room: name a part, pin it again; characters listed under Avatars | emulator | 12-24, run 51598692668 (branch): green | 1.4 |
| `cc.joycreator.mash.MashAvatarTest` | Avatar room | Random taps for minutes in the Avatar room: no crash, no freeze | emulator | 12-22, run 51113894689 (branch): red | 4.3 |

## MusicScape, TitleScreen, SpriteLab (8)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `cc.joycreator.mash.MashMusicScapeTest` | MusicScape, TitleScreen, SpriteLab | Random taps for minutes in MusicScape | emulator | 12-22, run 51113976527 (branch): red | 8.5 |
| `cc.joycreator.mash.MashSpriteLabTest` | MusicScape, TitleScreen, SpriteLab | Random taps for minutes in SpriteLab | emulator | 12-22, run 51105994533 (branch): green | 12.2 |
| `cc.joycreator.mash.MashTitleScreenTest` | MusicScape, TitleScreen, SpriteLab | Random taps for minutes in TitleScreen | emulator | 12-22, run 51114048194 (branch): red | 0.5 |
| `cc.joycreator.rooms.RoomTextLabTest` | MusicScape, TitleScreen, SpriteLab | TitleScreen (Text Lab) opens by its own icon | emulator | 12-30, run 52670852149 (branch): green | 1.2 |
| `cc.joycreator.rooms.RoomVizTest` | MusicScape, TitleScreen, SpriteLab | MusicScape opens by its own icon | emulator | 12-30, run 52670920569 (branch): green | 4.0 |
| `com.fadcam.looks.SpriteStateRowsLooksTest` | MusicScape, TitleScreen, SpriteLab | SpriteLab: zoom and Fit, the colour picker, names from clips | emulator | 12-24, run 51598692668 (branch): green | 0.7 |
| `com.fadcam.ui.faditor.export.VisLookParityTest` | MusicScape, TitleScreen, SpriteLab | MusicScape looks: the fast way draws what the old way drew | emulator | 12-23, run 51456666288 (branch): green | 1.0 |
| `com.fadcam.ui.faditor.motion.emu.VisLookSizeTest` | MusicScape, TitleScreen, SpriteLab | A look keeps its glow, scanlines and trails at any picture size: a small preview | emulator | 12-25, run 51726239533 (branch): red; last green 12-25, run 51726239204 (branch) | 6.0 |

## Smart Detection and the face finder (5)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| **NEVER SEEN TO RUN** `com.fadcam.motion.emu.DetectorEmuTest` | Smart Detection and the face finder | Smart Detection names a drawn stop sign | phone: the app crashed on the emulator both times; its log is gone, so ARM code is likely, not proven | 12-05, run 47550506345 (branch): died |  |
| `com.fadcam.ui.player.edit.NoUsageReportsTest` | Smart Detection and the face finder | The face finder sends no usage report | phone: the face finder is ARM code; the camera must be allowed | 12-25, run 51791159944 (branch): died; Note 9, 12-25: green (DATA_SENT_CHECK) |  |
| **NEVER SEEN TO RUN** `cc.joycreator.watch.OldNewPhoneTest` | Smart Detection and the face finder | Smart Detection: the old watcher beside ours, on the same pictures | phone: marked EMU-ARM-ONLY: OpenCV and the old finders; uses films given to it, or the phone's own camera films | never asked for in the cloud, none told |  |
| `com.fadcam.ui.player.edit.ReportCarrierTest` | Smart Detection and the face finder | The face finder's reporter keeps and sends nothing | emulator | 12-25, run 51804753701 (branch): green | 1.1 |
| `com.fadcam.fadrec.ui.ScenePagesTest` | Smart Detection and the face finder | Motion Lab and Smart Detection: the page says and shows what a take would do, and what is set is saved | emulator | 12-30, run 52754833317: green | 2.3 |

## Story Board (1)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| **NEVER SEEN TO RUN** `com.fadcam.looks.StoryBoardPhoneTest` | Story Board | The Story Board with 300 cards: scroll, send, turn, Undo | phone: needs a chosen Joy Creator folder; the emulator has a script of its own (storyboard_hunt) | never asked for in the cloud, none told |  |

## Library and player (6)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `cc.joycreator.playing.EditedFilmPlaysTest` | Library and player | A recording whose voice was cleaned (its echo taken off) is heard cleaned and never as it was | emulator | 12-30, run 52662388675 (branch): green | 0.5 |
| `com.fadcam.fadrec.ui.PictureViewerTest` | Library and player | The picture viewer, by what a person sees and touches | emulator | 12-30, run 52754833685: green | 4.2 |
| `cc.joycreator.playing.PlayOnTest` | Library and player | A sound of our own making plays on when its player is left | emulator | 12-30, run 52662388675 (branch): green | 0.4 |
| **NEVER SEEN TO RUN** `cc.joycreator.film.RawFilmPhoneTest` | Library and player | A recording in pieces plays, jumps to any place, and its flat copy has the same frames | phone: our FFmpeg is ARM code, the emulator dies on it | 12-29, run 52591216557 (branch): left itself out |  |
| **NEVER SEEN TO RUN** `com.fadcam.looks.ReturningUserLooksTest` | Library and player | A film from the Library through Studio to sharing | phone: written for a phone; not tried on an emulator | never asked for in the cloud; result not told; three mends on 12-25 read like answers to phone runs |  |
| `cc.joycreator.sound.SoundBarTest` | Library and player | The player's bar has the shape of the whole film's sound | emulator | 12-29, run 52591216557 (branch): green | 2.9 |

## Lobby, settings, home screen (27)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `com.fadcam.fadrec.ui.AboutLibrariesOnPhoneTest` | Lobby, settings, home screen | About names FFmpeg and the libraries with it, and shows their licences | emulator | 12-30, run 52754833490: green | 2.5 |
| `com.fadcam.ui.settingshub.AskSheetsTest` | Lobby, settings, home screen | The sheets that ask one thing: a number, one of a few, on or off | emulator | 12-31, run 53005739724 (branch): green | 1.1 |
| `com.fadcam.fadrec.ui.BitsOnPhoneTest` | Lobby, settings, home screen | The small things: classic About, the tips, the black screen, and the helpers the rest of the app leans on | emulator | 12-30, run 52748780158: green | 2.8 |
| `cc.joycreator.clock.ClockFaceTest` | Lobby, settings, home screen | The home-screen clock shows everything whole at every size, on the longest day of the year, and old ones carry on | emulator | 12-25, run 51765514244 (branch): green | 0.4 |
| `com.fadcam.ui.faditor.motion.emu.CrashCardTest` | Lobby, settings, home screen | The crash card's buttons answer a finger everywhere | emulator | 12-24, run 51546258231 (branch): green | 2.9 |
| `cc.joycreator.rooms.FirstStepsTest` | Lobby, settings, home screen | The app's own icon, the first time and after: the intro once, the folder step once, then the lobby | emulator | 12-30, run 52670852149 (branch): green | 1.1 |
| `com.fadcam.fadrec.ui.HomeLeanTest` | Lobby, settings, home screen | What only the old camera Home did, done where it belongs now | emulator | 12-30, run 52754381244: green | 2.2 |
| `com.fadcam.fadrec.ui.HomePageTest` | Lobby, settings, home screen | "Shortcuts": the home screen on the page is what the phone gets, name, picture and clock | emulator | 12-30, run 52754381244: green | 1.4 |
| `cc.joycreator.intro.IntroTest` | Lobby, settings, home screen | The first two pages: forth, back with the phone's own Back, the AI card put away, and in, never to be asked again | emulator | 12-25, run 51712625259 (branch): green | 0.4 |
| `com.fadcam.looks.LobbyLooksTest` | Lobby, settings, home screen | Looks from the lobby: icons, palette, JoyBrush's earlier versions, a slide as a film | emulator: its verdicts stand in the log only, green says no more than that it ran through | 12-24, run 51642275317: green | 1.3 |
| `com.fadcam.fadrec.ui.LobbySwitchTest` | Lobby, settings, home screen | The floating recorder goes on and off from the lobby's first screen, whatever room is showing: one touch each way | emulator | 12-30, run 52754833317: green | 0.8 |
| `com.fadcam.ui.settingshub.LocationRowTest` | Lobby, settings, home screen | Settings' "Location in video files" lands on our Camera page with that very row in sight | emulator | 12-29, run 52614168366 (branch): green | 0.3 |
| `cc.joycreator.log.LogBookTest` | Lobby, settings, home screen | The debug log's file: short, cleaned when old, never in the way | emulator | 12-29, run 52574440857 (branch): green | 0.2 |
| `com.fadcam.fadrec.ui.LogOnPhoneTest` | Lobby, settings, home screen | The debug log as a person meets it: the switch on its page, what is then written, and looking through it | emulator | 12-30, run 52754833685: green | 4.4 |
| `com.fadcam.fadrec.ui.LookPageTest` | Lobby, settings, home screen | "Appearance": theme, icon and language are set where they are seen, and the app comes back to the page | emulator | 12-30, run 52754833685: green | 1.8 |
| `cc.joycreator.quiet.OldReportsOnPhoneTest` | Lobby, settings, home screen | Usage reports kept by an older version are deleted at the start | emulator | 12-25, run 51804753701 (branch): green | under 0.1 |
| `com.fadcam.joyfolder.studio.OtherAppsDoorsTest` | Lobby, settings, home screen | A hostile app gets no private file and cannot pose as the recorder | emulator | 12-23, run 51441172582 (branch): green | 0.7 |
| `com.fadcam.ui.faditor.motion.emu.OutsideWorldTest` | Lobby, settings, home screen | Cards and Joybot send nothing out unasked | emulator | 12-25, run 51788551971 (branch): green | 1.4 |
| `com.fadcam.looks.QuickDoorsPhoneTest` | Lobby, settings, home screen | The home-screen buttons, without camera or microphone | emulator | 12-30, run 52754833490: green | 0.1 |
| `com.fadcam.fadrec.ui.QuickDoorsTest` | Lobby, settings, home screen | The buttons on the home screen: one tap films, ends the film or takes a photo, and the person stays where they were | emulator | 12-30, run 52754833685: green | 0.8 |
| `cc.joycreator.rooms.RoomHoldTest` | Lobby, settings, home screen | A finger held on a room's name in the lobby offers its icon, and the phone asks | emulator | 12-30, run 52670852149 (branch): green | 0.5 |
| `cc.joycreator.rooms.RoomIconsTest` | Lobby, settings, home screen | A room's own icon on the home screen: into the room and out again, never through the lobby, never two of one editor | emulator | 12-30, run 52671007240 (branch): red; last green 12-30, run 52670920569 (branch). The red ran on a branch named room-icons-before, on purpose by its name | 6.6 |
| **NEVER SEEN TO RUN** `cc.joycreator.ScreenSizeTest` | Lobby, settings, home screen | The tests' own guard: no screen-size command ever reaches a real phone | emulator: should: it touches nothing (not tried) | never asked for in the cloud, none told |  |
| `com.fadcam.fadrec.ui.SettingsFileTest` | Lobby, settings, home screen | Settings backup: what is in the file and what never is, the older files, and the way back | emulator | 12-30, run 52754833490: green | 0.8 |
| `com.fadcam.fadrec.ui.SettingsPagesTest` | Lobby, settings, home screen | The video player, lock and notification pages: each shows what is set, and what is set is obeyed | emulator | 12-30, run 52754833317: green | 5.3 |
| `com.fadcam.SettingsStoreTest` | Lobby, settings, home screen | Saved settings carry over exactly | emulator | 12-25, run 51733331124 (branch): red; last green 12-25, run 51727954974 (branch) | 0.1 |
| `com.fadcam.fadrec.ui.UpdateDailyTest` | Lobby, settings, home screen | "Auto Update Check" does what its words say: looks when the app is opened, tells of a version once, and off is off | emulator | 12-30, run 52754833490: green | 0.7 |

## Shop pictures (9)

| Class | Room | Guards | Where | Last run | Min |
|---|---|---|---|---|---|
| `cc.joycreator.avatar.emu.StoreAvatarTest` | Shop pictures | Makes the shop's pictures of Topps | emulator; makes pictures, checks nothing | 12-24, run 51647383239 (branch): green | 3.6 |
| `cc.joycreator.avatar.emu.StoreCameraTest` | Shop pictures | Makes the shop's pictures of the camera | emulator; makes pictures, checks nothing | 12-24, run 51561820855 (branch): green | 1.8 |
| `com.fadcam.fadrec.ui.StoreFanTest` | Shop pictures | Makes the shop's picture of the floating recorder's fan | emulator; makes pictures, checks nothing | 12-30, run 52743587810: green | 4.4 |
| `cc.joycreator.avatar.emu.StoreMusicScapeTest` | Shop pictures | Makes the shop's pictures of MusicScape | emulator; makes pictures, checks nothing | 12-24, run 51561820855 (branch): green | 9.6 |
| `cc.joycreator.avatar.emu.StoreTitleScreenTest` | Shop pictures | Makes the shop's pictures of TitleScreen | emulator; makes pictures, checks nothing | 12-24, run 51570138704 (branch): green | 14.8 |
| `cc.joycreator.avatar.emu.StoreWideAvatarTest` | Shop pictures | The same on a tablet: Topps | emulator; makes pictures, checks nothing | 12-24, run 51642735754 (branch): green | 2.2 |
| `cc.joycreator.avatar.emu.StoreWideCameraTest` | Shop pictures | The same on a tablet: the camera | emulator; makes pictures, checks nothing | 12-24, run 51561897036 (branch): green | 2.0 |
| `cc.joycreator.avatar.emu.StoreWideMusicScapeTest` | Shop pictures | The same on a tablet: MusicScape | emulator; makes pictures, checks nothing | 12-24, run 51561897036 (branch): green | 7.9 |
| `cc.joycreator.avatar.emu.StoreWideTitleScreenTest` | Shop pictures | The same on a tablet: TitleScreen | emulator; makes pictures, checks nothing | 12-24, run 51570267183 (branch): green | 14.3 |

## Proposal: how to get them seen

Measured minutes, tests only. Every run by name also builds the app and starts an emulator first: about 9 minutes (the middle of 184 logs).

| Group | Classes | Minutes | Runs by name |
|---|---|---|---|
| Studio's state walks | 64 | 316 | 13 |
| Capture's state walks | 6 | 20 | 2 |
| All others an emulator can run, without a list of their own | 137 | 330 | 28 |
| Those with a list of their own | 45 | 211 | none needed: they run when their code changes |
| Six that are too long for one go (below) | 6 | 671 | by their methods |
| **Together** | **258** | **1548** | |

One night does not hold them. The sweep itself is about 488 minutes in eight parts, about 61 a part of its 65 (by `class-minutes.txt`; classes not in it counted as average).

- **Night 1, after the sweep:** Studio's walks, 13 runs, then Capture's, 2 runs. The longest list is 34 minutes, so all stay well inside 65.
- **Night 2:** the others, 28 runs.
- **Night 3, or by day:** the six long ones.
- `ScreenSizeTest` goes with night 2: it was never run and has no minutes yet. `JoybotUndoNamesTest` is counted with its 4 green minutes; if it hangs again it takes 15.

### Night 1: Studio's walks, longest unseen first

Start each with `tools\cloud-build.ps1 avatar-emu joy-creator "<list>"`. "Unseen since" is the oldest last result in the list, UTC.

1. 13 min, unseen since 12-30 16:11

   ```
   com.fadcam.looks.StateWalkMaskCutTest,com.fadcam.looks.StateWalkOrderBendTest,com.fadcam.looks.StateWalkOrderKeyTest,com.fadcam.looks.StateWalkOrderBlendTest,com.fadcam.looks.StateWalkMaskEffectBlendTest
   ```
2. 28 min, unseen since 12-30 20:40

   ```
   com.fadcam.looks.StateWalkMaskUnderEffectTest,com.fadcam.looks.StateWalkSpeedTest,com.fadcam.looks.StateWalkSpeedCutTest,com.fadcam.looks.StateWalkFastTapTest,com.fadcam.looks.StateWalkMovedLineTest
   ```
3. 30 min, unseen since 12-31 04:44

   ```
   com.fadcam.looks.StateWalkCutFramesTest,com.fadcam.looks.StateWalkCutTapTest,com.fadcam.looks.StateWalkCropTest,com.fadcam.looks.StateWalkFlipCropTest,com.fadcam.looks.StateWalkTurnTest
   ```
4. 22 min, unseen since 12-31 04:58

   ```
   com.fadcam.looks.StateWalkLoopTest,com.fadcam.looks.StateWalkPingPongTest,com.fadcam.looks.StateWalkNewOnTopTest,com.fadcam.looks.StateWalkPreviewAfterEditTest,com.fadcam.looks.StateWalkTransitionEffectTest
   ```
5. 17 min, unseen since 12-31 08:04

   ```
   com.fadcam.looks.StateWalkTransitionTest,com.fadcam.looks.StateWalkOwnPictureTest,com.fadcam.looks.StateWalkStillFirstTest,com.fadcam.looks.StateWalkStillPauseTest,com.fadcam.looks.StateWalkStillPlayTest
   ```
6. 21 min, unseen since 12-31 08:50

   ```
   com.fadcam.looks.StateWalkStillTest,com.fadcam.looks.StateWalkMaskVideoTest,com.fadcam.looks.StateWalkMaskEffectTest,com.fadcam.looks.StateWalkMaskStackTest,com.fadcam.looks.StateWalkReorderOpenTest
   ```
7. 33 min, unseen since 12-31 11:07

   ```
   com.fadcam.looks.StateWalkCaptionTest,com.fadcam.looks.StateWalkClipEffectTest,com.fadcam.looks.StateWalkCutsTest,com.fadcam.looks.StateWalkKeysTest,com.fadcam.looks.StateWalkSplitLayersTest
   ```
8. 13 min, unseen since 12-31 12:27

   ```
   com.fadcam.looks.StateWalkOwnChooserTest,com.fadcam.looks.StateWalkStillKeyTest,com.fadcam.looks.StateWalkExportKilledPillTest,com.fadcam.looks.StateWalkExportKilledTest,com.fadcam.looks.StateWalkMaskMoveTest
   ```
9. 33 min, unseen since 12-31 16:24

   ```
   com.fadcam.looks.StateWalkMaskAidsTest,com.fadcam.looks.StateWalkMaskTitleTest,com.fadcam.looks.StateWalkFilmCutTest,com.fadcam.looks.StateWalkMaskPictureTest,com.fadcam.looks.StateWalkRangeTest
   ```
10. 18 min, unseen since 12-31 17:31

   ```
   com.fadcam.looks.StateWalkFilterAgainTest,com.fadcam.looks.StateWalkFilterReopenTest,com.fadcam.looks.StateWalkSmallTapTest,com.fadcam.looks.StateWalkMaskMainTest,com.fadcam.looks.StateWalkOverlaySeenTest
   ```
11. 34 min, unseen since 12-31 18:51

   ```
   com.fadcam.looks.StateWalkPipTest,com.fadcam.looks.StateWalkTitleMotionTest,com.fadcam.looks.StateWalkMotionsTest,com.fadcam.looks.StateWalkTimerTest,com.fadcam.looks.StateWalkRegionTest
   ```
12. 27 min, unseen since 12-31 19:26

   ```
   com.fadcam.looks.StateWalkSmallSixTest,com.fadcam.looks.StateWalkFrameTest,com.fadcam.looks.StateWalkCaseDoubleTest,com.fadcam.looks.StateWalkFilterTest,com.fadcam.looks.StateWalkPauseTest
   ```
13. 26 min, unseen since 12-31 20:46

   ```
   com.fadcam.looks.StateWalkLookTablesTest,com.fadcam.looks.StateWalkSmallCapsTest,com.fadcam.looks.StateWalkTitleFitTest,com.fadcam.looks.StateWalkTimeBoxesTest
   ```

### Night 1: Capture's walks

The first name is the switch to our recorder; without it they film with the old one, whose faults are known (`tools/cloud/known-red.txt`).

1. 15 min, unseen since 12-31 20:30

   ```
   com.fadcam.services.OursForUiTakesTest#ours,com.fadcam.fadrec.ui.StateWalkCameraTakeTest,com.fadcam.fadrec.ui.StateWalkScreenTakeTest,com.fadcam.fadrec.ui.StateWalkTakeSettingsTest,com.fadcam.fadrec.ui.StateWalkFullTakeTest
   ```
2. 5 min, unseen since 12-31 12:27

   ```
   com.fadcam.services.OursForUiTakesTest#ours,com.fadcam.fadrec.ui.StateWalkSavedNoticeTest,com.fadcam.fadrec.ui.StateWalkVoiceTakeTest
   ```

### Night 2: the others

1. 7 min, unseen since 11-28 12:33

   ```
   cc.joycreator.ScreenSizeTest,com.fadcam.ui.faditor.export.emu.MaskFallbackGlTest,com.fadcam.ui.faditor.motion.emu.TextEntranceParityTest,com.fadcam.ui.faditor.export.PipPuppetGlTest,com.fadcam.ui.faditor.export.PipBendExportLatchTest
   ```
2. 1 min, unseen since 12-10 17:35

   ```
   com.fadcam.ui.faditor.export.PipBendGlTest,com.fadcam.doc.emu.DocVisBackTest,com.fadcam.ui.faditor.motion.emu.StudioDrawerToggleUndoTest,com.fadcam.ui.faditor.motion.emu.StudioMissingReportTest,com.fadcam.ui.faditor.motion.emu.PictureShadeTest
   ```
3. 26 min, unseen since 12-19 01:42

   ```
   com.fadcam.doc.emu.DocDrawerTest,cc.joycreator.mash.MashSpriteLabTest,cc.joycreator.mash.MashAvatarTest,cc.joycreator.mash.MashMusicScapeTest,cc.joycreator.mash.MashTitleScreenTest
   ```
4. 14 min, unseen since 12-23 21:22

   ```
   com.fadcam.joyfolder.studio.OtherAppsDoorsTest,com.fadcam.ui.faditor.export.VisLookParityTest,com.fadcam.ui.faditor.motion.emu.StudioHoldsTogetherTest,com.fadcam.ui.faditor.motion.emu.StudioNamesTest,com.fadcam.ui.faditor.motion.emu.CrashCardTest
   ```
5. 9 min, unseen since 12-24 08:50

   ```
   com.fadcam.ui.faditor.motion.emu.SpeedFrameTimingTest,com.fadcam.ui.faditor.motion.emu.JoybotLongDayTest,com.fadcam.ui.faditor.export.FirstSoundReaderTest,com.fadcam.ui.faditor.motion.emu.KeyframesFilmTest,com.fadcam.looks.AvatarStateRowsLooksTest
   ```
6. 10 min, unseen since 12-24 13:52

   ```
   com.fadcam.looks.SpriteStateRowsLooksTest,com.fadcam.looks.StateRowsLooksTest,com.fadcam.ui.faditor.oldfilm.OldRecordingDoorsTest,com.fadcam.looks.LobbyLooksTest,com.fadcam.looks.StudioMenusLooksTest
   ```
7. 18 min, unseen since 12-24 19:01

   ```
   com.fadcam.looks.StudioSoundLooksTest,com.fadcam.ui.faditor.motion.emu.StudioMarksChipTest,com.fadcam.ui.faditor.motion.emu.StudioReaderTest,cc.joycreator.intro.IntroTest,com.fadcam.ui.faditor.motion.emu.StudioManyLooksTest
   ```
8. 12 min, unseen since 12-25 04:41

   ```
   com.fadcam.ui.faditor.motion.emu.VisLookSizeTest,androidx.media3.transformer.MuxerKeepsGoingTest,com.fadcam.SettingsStoreTest,com.fadcam.ui.faditor.motion.emu.StudioCaptionsTest,com.fadcam.ui.faditor.motion.emu.PreviewSurfaceTest
   ```
9. 3 min, unseen since 12-25 07:38

   ```
   com.fadcam.ui.faditor.motion.emu.StudioShortAnimTest,com.fadcam.ui.faditor.motion.emu.StudioCompDrawerUndoTest,com.fadcam.ui.faditor.motion.emu.StudioUndoPreviewTest,com.fadcam.ui.faditor.motion.emu.StudioVizSliderUndoTest,cc.joycreator.ffmpegplan.AndroidRouteTest
   ```
10. 11 min, unseen since 12-25 09:47

   ```
   cc.joycreator.clock.ClockFaceTest,cc.joycreator.stamp.StampTest,com.fadcam.ui.faditor.motion.emu.StudioVoiceTakeTest,com.fadcam.ui.faditor.motion.emu.ClipLastFramesTest,com.fadcam.ui.faditor.motion.emu.StudioFrameZoomTest
   ```
11. 9 min, unseen since 12-25 12:03

   ```
   com.fadcam.ui.faditor.motion.emu.StudioRelinkTest,com.fadcam.ui.faditor.motion.emu.FilmstripStepsAsideTest,com.fadcam.ui.faditor.motion.emu.StudioEditBracketTest,com.fadcam.ui.faditor.motion.emu.StudioSpeedTest,com.fadcam.ui.faditor.motion.emu.OutsideWorldTest
   ```
12. 4 min, unseen since 12-25 12:57

   ```
   com.fadcam.ui.faditor.motion.emu.SlideFilmSurvivesTest,com.fadcam.ui.faditor.audio.LiveMp3PlacesTest,com.fadcam.ui.faditor.motion.emu.SoundSpeedExportTest,com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest,com.fadcam.ui.faditor.motion.emu.ExportSnapshotFailTest
   ```
13. 20 min, unseen since 12-25 14:19

   ```
   com.fadcam.ui.faditor.motion.emu.JoybotUndoNamesTest,com.fadcam.ui.faditor.motion.emu.StudioFlickTest,com.fadcam.ui.faditor.motion.emu.StudioNewFromPictureTest,com.fadcam.ui.faditor.motion.emu.StudioOnlineLibraryTest,cc.joycreator.quiet.OldReportsOnPhoneTest
   ```
14. 10 min, unseen since 12-25 15:09

   ```
   com.fadcam.ui.player.edit.ReportCarrierTest,com.fadcam.ui.faditor.motion.emu.StudioHtmlFileTest,cc.joycreator.log.LogBookTest,com.fadcam.ui.faditor.motion.emu.StudioWebCardsTest,com.fadcam.ui.faditor.motion.emu.SlideViewSurvivesTest
   ```
15. 22 min, unseen since 12-29 18:58

   ```
   cc.joycreator.sound.SoundBarTest,com.fadcam.ui.faditor.motion.emu.JoybotReachTest,com.fadcam.ui.settingshub.LocationRowTest,com.fadcam.looks.JbLongLooksTest,com.fadcam.ui.faditor.motion.emu.StudioFullFilmTest
   ```
16. 7 min, unseen since 12-29 22:44

   ```
   com.fadcam.ui.faditor.motion.emu.StudioSoundDeskTest,com.fadcam.looks.JbWideColourTest,cc.joycreator.playing.EditedFilmPlaysTest,cc.joycreator.playing.PlayOnTest,cc.joycreator.rooms.FirstStepsTest
   ```
17. 7 min, unseen since 12-30 03:25

   ```
   cc.joycreator.rooms.RoomBrushTest,cc.joycreator.rooms.RoomHoldTest,cc.joycreator.rooms.RoomJoybotTest,cc.joycreator.rooms.RoomTextLabTest,cc.joycreator.rooms.RoomVizTest
   ```
18. 14 min, unseen since 12-30 03:27

   ```
   cc.joycreator.rooms.RoomIconsTest,com.fadcam.ui.faditor.motion.emu.SlideCodeButtonsTest,com.fadcam.fadrec.ui.StudioSheetsTest,com.fadcam.ui.faditor.motion.emu.StudioSheetUndoTest,com.fadcam.services.OldRecorderTakesTest
   ```
19. 16 min, unseen since 12-30 11:47

   ```
   com.fadcam.services.OurCameraWorkTest,com.fadcam.fadrec.ui.ScanPageTest,com.fadcam.fadrec.ui.ScanTakeTest,com.fadcam.fadrec.ui.TorchPageTest,com.fadcam.ui.faditor.motion.emu.ScreenTurnRecordingTest
   ```
20. 35 min, unseen since 12-30 12:13

   ```
   com.fadcam.fadrec.ui.LivePagesTest,com.fadcam.fadrec.ui.LivePillPlaceTest,com.fadcam.fadrec.ui.BitsOnPhoneTest,com.fadcam.fadrec.ui.CameraPageTest,com.fadcam.fadrec.ui.FilmTruthTest
   ```
21. 12 min, unseen since 12-30 12:55

   ```
   com.fadcam.fadrec.ui.FullCameraTest,com.fadcam.fadrec.ui.HomeLeanTest,com.fadcam.fadrec.ui.HomePageTest,com.fadcam.fadrec.ui.AboutLibrariesOnPhoneTest,com.fadcam.fadrec.ui.FanOnPhoneTest
   ```
22. 12 min, unseen since 12-30 12:58

   ```
   com.fadcam.fadrec.ui.FillFitTest,com.fadcam.fadrec.ui.LobbySwitchTest,com.fadcam.fadrec.ui.ScenePagesTest,com.fadcam.fadrec.ui.ScreenPaintOnPhoneTest,com.fadcam.fadrec.ui.SettingsFileTest
   ```
23. 12 min, unseen since 12-30 12:58

   ```
   com.fadcam.fadrec.ui.SettingsPagesTest,com.fadcam.fadrec.ui.UpdateDailyTest,com.fadcam.looks.QuickDoorsPhoneTest,com.fadcam.fadrec.ui.LogOnPhoneTest,com.fadcam.fadrec.ui.LookPageTest
   ```
24. 12 min, unseen since 12-30 12:58

   ```
   com.fadcam.fadrec.ui.PictureViewerTest,com.fadcam.fadrec.ui.QuickDoorsTest,com.fadcam.fadrec.ui.ScreenDrawingInJoyBrushTest,com.fadcam.fadrec.ui.BothCamerasTest,com.fadcam.fadrec.ui.ScreenPageTest
   ```
25. 6 min, unseen since 12-30 16:25

   ```
   com.fadcam.ui.faditor.motion.emu.StudioLinkMenuTest,com.fadcam.looks.SoundDrawerRoomTest,com.fadcam.ui.faditor.motion.emu.StudioMaskNoteTest,com.fadcam.ui.faditor.motion.emu.StudioTransitionTapTest,com.fadcam.ui.library.FilmSheetTest
   ```
26. 12 min, unseen since 12-31 03:01

   ```
   com.fadcam.ui.faditor.motion.emu.StudioTwoTapsTest,com.fadcam.ui.faditor.motion.emu.StudioClipInFrontTest,com.fadcam.ui.faditor.motion.emu.StillHoldShadeTest,com.fadcam.ui.faditor.motion.emu.StudioBendMainTest,com.fadcam.ui.faditor.motion.emu.StudioCropAndTakeSoundTest
   ```
27. 7 min, unseen since 12-31 05:57

   ```
   com.fadcam.ui.faditor.motion.emu.StudioSaveAndCopyTest,cc.joycreator.wiki.WikiCardDrawTest,com.fadcam.ui.settingshub.AskSheetsTest,com.fadcam.ui.faditor.motion.emu.StudioBusyTapTest,com.fadcam.ui.faditor.motion.emu.StudioCardOnTopTest
   ```
28. 2 min, unseen since 12-31 19:32

   ```
   com.fadcam.ui.faditor.motion.emu.StudioPausedPictureTest,com.fadcam.ui.faditor.motion.emu.KeyboardSheetsTest
   ```

### The six long ones

Asked for whole they run out of their 15 minutes, or come so close that they sometimes do.

| Class | Methods | Minutes together |
|---|---|---|
| `StudioEveryEffectTest` | 62 | 544 |
| `StudioInAHurryTest` | 17 | 34 |
| `StudioMessyFilmTest` | 6 | 34 |
| `StudioMessyExportTest` | 16 | 28 |
| `StudioCutShortTest` | 8 | 24 |
| `StudioSoundLongTest` | 3 | 8 |

`StudioEveryEffectTest` alone is nine hours, but nearly every one of its methods was read on 12-30 or 12-31, so it can wait. The limit of five names and 300 letters makes a run by name
clumsy for these (three or four methods a run). `stu7-motion-emulator.yml` has short words for them (`every-<method>`, `messy`, `speedexport`, `hurry1` to `hurry6`, `cutshort`, `soundlong`) and
gives one run up to 115 minutes.

## Not known

- What the phones of the Samsung's queue did, except where `tasks/` tells it: the queue's results are not on the Surface.
- Why the older reds were red (the artifacts are kept 3 days; the logs name the class, not always the reason).
- Whether the phone classes marked "not tried" would run on an emulator.
