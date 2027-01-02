# STATE walk: Capture and recording (12-30)

The owner: "Whatever state says we have, the user should be able to do and have that feature work perfectly without interfering
with any other features." This page lists what [STATE](../STATE.md) claims of Capture and of recording, so each can be walked by finger
on the cloud emulator: from its button to the film found in the Library and played. Read from joy-creator `6a9af3d7a2`.

## How to read a line

- **STATE**: line number in `tasks/STATE.md` at that commit.
- **Way in**: the buttons. `Lobby` is the chip Recording in the lobby's New row; `Capture` the screen it leads to.
- **Works**: what a person must see.
- **Stacked with**: beside the **usual stack**, which every take gets: paused and carried on, the lobby and the phone's Home button during
  the take and back, stopped, found in the Library, opened, paused in the player and played to its end.
- **Test**: an emulator test that does the whole task through the UI, from the button to the result played. "none (near: X)" names the
  closest: it starts by an intent, or never opens what was filmed.
- **Recorders**: takes of the camera and the screen are walked with our recorder and with the old one (`OursForUiTakesTest#ours`, `#old`
  around the classes). Audio has one recorder of its own.

## The first five

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 206, 1085 | A take with the camera | Lobby, Camera, record | the clock on the picture goes on wherever the person is; the film lasts as long | picture hidden and shown, a second take right after | StateWalkCameraTakeTest |
| 208, 121 | A take of the screen | Capture, Screen, record | the same, under Screen in the Library | muted and heard again | StateWalkScreenTakeTest |
| 1085, 138 | A take of the voice | Capture, Audio, Record | nothing added while paused; it plays at once; Library leads to its card | bookmark, Record more | StateWalkVoiceTakeTest |
| 113 | The film's settings, before and during a take | Settings, Camera and video | the running film keeps its shape, the next has the new one, the choices stay | shape, way up, detail | StateWalkTakeSettingsTest |
| 111, 218 | A take on the whole screen | Capture, double-tap the picture | every button works without leaving | teleprompter, zoom, photo, other camera, hidden picture | StateWalkFullTakeTest |

### What the walk of the first five found (12-31)

With our recorder all five go through to the end. With the old one the screen and the full-screen take do; the camera take and the
settings take sometimes stop at the first finding. Nothing was mended.

1. **Old recorder: most of the sound can be missing.** In nine of twelve camera films made by it, the sound held 0.1 to 29 s of films
   of 10 to 45 s; its log says "The sound encoder takes nothing: 8192 bytes lost". Every film of our recorder had its whole sound on the
   same emulator, and so had the old one's films of the screen. The emulator is slow, so a phone may not lose any. **The walks
   are red for this** since 12-31: a film's sound may be at most 1.5 s shorter than its picture (the worst of ours was 0.5 s). The camera's
   walks have a method for each recorder; the old one's (`...OldRecorder`) stand in `tools/cloud/known-red.txt` by the row CAP-oldsound.
   **Ours fell short once**: 43.4 s of sound in a full-screen take of 49.6 s, on a slow machine (run 52979270627). The repeat on a fast one
   had it whole (52993513933). Ours is not on the list, so its walk is red when that comes again. The sound's feed is shared by both
   recorders and fills a hole with silence only up to 5 s; that this hole was longer is likely, not proved.
2. **Old recorder: the player can say too short a length** (four of ten films played): 0:29 for a film of 44 s, 0:33 for 40, 0:33 for 39, 0:34
   for 39. Its time runs on past that number. With our recorder the player was never more than 4 s off. Cause not known.
3. **Old recorder: a second take right after the first held 5 to 12 pictures in 10 to 12 s** (four such takes), where ours held 17 or more. The walk goes red at 5.
4. **The "Saved" notice lay on the Library's row of kinds** (mended 12-31, CAP-savednotice). After a take of the screen (a camera take
   raises no notice) a tap on Screen in the Library pressed the notice's "Show in Library", with both recorders, at Android's own time
   (8 s) as with 30 s: run 53003873286. The notice now stands above the Library's rows. StateWalkSavedNoticeTest walks both times.

**How long a film may be** (12-31, CAP-clocklong). The walks went red with "the film lasts about 4 s longer than the clock said". The films
were right: within 0.7 s of the app's own count in 22 films. The walk had read the clock before it looked for the button, so its number was
1 to 4 s old when Stop arrived. It now reads the clock as the finger comes down (the film may differ by 3 s: the pill shows whole seconds, is redrawn once a second, the finger takes about half a second to become Stop and
the clock starts about half a second late; five films gave 1.0 to 2.3 s, run 53010763411), and takes the app's own count as Stop
reaches it (1 s; the same films gave 0.0 to 0.3 s). The app's count is the real guard. Both are told at the end of the walk, beside the sound.

**A finger on Stop that did not stop** (12-31, seen once, not mended). In the screen walk of run 53010763411 the take went on: "LOST: stopped".
The phone buzzed at that moment, the only buzz in the run, and the record button has a long-press label (`RecordButton.java:108`) that
swallows the click, so the touch most likely became a long press. The walk sends the same down, 50 ms, up as the shared tap; chance is
likely, not proved. If it comes again: send both touches in one go, as `HoverRig.quickTap` does.

## Still to be walked

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 112, 214, 217 | Both cameras, one film or two files | Capture, Both | both seen, both in the film or in two files | small picture moved, swapped in the take | none (near: BothCamerasTest, CameraPageTest) |
| 211 | When to record: on motion, on sound | Capture, the Always pill | waits, films, waits again | paused by hand | none (near: capture_motion) |
| 206 | The lens row | Capture, a lens | that lens films | zoom | none (near: capture_gadgets) |
| 218 | A photo between takes | Capture, photo | in the Library under Photos, opens | watermark | none (near: capture_rebuild) |
| 114 | Fill or Fit, and the size | Settings, Screen recording, Size | the film has that shape, no bars | turned phone | none (near: FillFitTest) |
| 122, 225 | The sound drawn on the film | Settings, Screen recording, Show the sound | the wave is in the film | muted part | none (near: HomeLeanTest) |
| 209, 210, 216 | The webcam over a screen take, or in its own file | Settings, Screen recording | bubble in the film, or two linked files | Studio opens both | none (near: ScreenPageTest) |
| 109 | Stay ready to record | Settings, Screen recording | asked once | app left between takes | none (near: AskOnceTest) |
| 113 | The microphone | Settings, Audio | the level moves; the film has that sound | a silent take | none (near: LivePagesTest) |
| 222 | Watermark | Settings, Watermark | the words are in the film as on the page | way up, both cameras | none (near: LivePagesTest, FilmTruthTest) |
| 223 | Gadgets on the picture | Capture, hold a gadget | in the film where they stood | full screen | none (near: OverPictureTest) |
| 1087 | A new file every so many MB | Settings, Camera and video | the parts follow on, none lost | paused in between | none (near: CameraPageTest) |
| 1096 | The place in the film | Settings, Camera and video, Place | the film's details say where | refused | none |
| 124 | Pause, carry on, stop from the notification | the notification | the film has all of it | app out of sight | none (near: ResumeUnseenTest, by intent) |
| 117 | Buttons on the home screen | Settings, Shortcuts | one tap films | a take already running | none (near: HomePageTest) |
| 115, 116, 226, 227 | Motion Lab and Detect | Settings | what a take saw is found afterwards | on motion | none (near: ScenePagesTest) |

## What the emulator's camera can and cannot prove

It is a drawn room with a square that moves, about one to ten pictures a second. It proves that buttons, clocks, files, shapes, lengths
and the way to the film are right. It cannot prove the following, and each test says so in its log.

- SKIPPED: how the picture looks: there is no lens, no focus, no light and no hand that shakes.
- SKIPPED: what is heard: the microphone is silent and there is no loudspeaker, so only the sound's length counts.
- SKIPPED: the light: there is no lamp.
- SKIPPED: how much detail the bitrate gives: the drawn picture needs less.
- SKIPPED: the Library's own measuring of a film's length: FFprobe is an ARM library and does not run on the emulator. The test measures the
  film with Android's reader and tells the Library, so a card's running time proves nothing.
- SKIPPED: Android's question before a take of the screen: allowed beforehand, never answered by a script.
- SKIPPED: hours of filming, heat, a full phone, and what the maker of a phone stops in the background.

## Left out, and why

The hover widget and its fan (110, 209 where it starts there): another session's, by order. Remote and several phones (219 to 221): they need a
second device. Engine rows with nothing to press: 108, 207, 212, 213, 215, 224. Clock, QR scanner and small tools (228, 229): not takes.