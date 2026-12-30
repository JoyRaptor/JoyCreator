# Known reds on the cloud emulator: a proposal (12-30)

Nothing here is built. It says which reds of the push-started "Avatar emulator tests" run could be listed as known, how a list
would be read, and which reds must be mended instead. Read from run 52680989812 (on 9f7397758d, six parts); "red before" means the
class was also FAIL in run 52668745166 (on 388ab320b8), whose class lines only were read, not its messages.

A list alone does not make the run green. Of 24 red classes, 9 never ran (the emulator had died under them), 2 show one app fault,
and several are slow, not broken: they may pass one day and fail the next. So: mend the app fault, put the heavy MusicScape
classes by themselves, and list only what fails every time for the emulator's own reasons.

## Must not be listed: mend these

| Class | Why | Likely owner |
|---|---|---|
| AvatarPartRoundTripTest, AvatarOddArtTest (red before, both) | App fault. JoyBrush refuses to write its picture back: "the file that is there could not be kept safe first ... part.png: open failed: ENOENT". There is no old file; `ExportWrite.keepAside` takes "nothing there" for "cannot be kept". Came with bb0b22ccb0 (12-25). By the code, Send to Studio and Share picture write to a new file the same way and are refused too (read, not seen in a run). | JoyBrush |
| TitleScreenLettersTest (red before) | The test is out of date. It expects 2 letters missed in the neon look; since a9307f014d (12-24) that look draws such words in the plain font, so 0 is right. | TitleScreen |
| MusicScapeImpatientTest (red before) | Not known. Three films came out with the look's grey backdrop and thin dark lines, but none of its colour. It may be the app: try it on a real phone first. | MusicScape |
| SmallButtonsTest (emulator died before) | Copy beside Joybot's words shows just under 47 dp of its 48. A near miss still copies. The app is about 1 dp short, or the test is too strict. | Joybot's chat |
| JoybotUndoRoomsTest, storyBoard (red before) | Not known. "I already have one" was tapped, and the phone's folder picker never opened. The other four methods passed. | Joybot / the test's folder step |

AvatarOddArtTest also needs its own mend: its `finally` waits on the main thread, and that error hides the real one.

## Could be listed: red both times, for the emulator's reasons

| Class#method | Words to expect | Reason | What would mend it |
|---|---|---|---|
| MusicShareTest#share | Input dispatching timed out, VisLabActivity | drawn in software: the main thread waited up to 36 s for the drawing | a run with a real graphics card, or a phone |
| ShareInterruptedTest#interrupted | Input dispatching timed out, VisLabActivity | the same, up to 21 s | the same |
| MusicScapeFilmTest#aFilmFromMusicScape | FAIL  1: Joybot asks which project | the same, up to 246 s; its first try died of ARM code (SIGILL) | the same |
| FirstWordsAndSongTest#firstWordsAndSong | Input dispatching timed out, TextLabActivity | the same, 5 s: only just over the limit, so perhaps unsteady | the same |

Before listing one, read its words in a second run: only the class names of the earlier run are known to agree.

## Better mended or moved than listed: slow, so unsteady

| Class | What happened | Cheapest mend |
|---|---|---|
| AvatarIjsDeviceLookTest (red before) | the chips' pictures came after 20.6 s; the limit is 20 s | wait 60 s |
| JoybotBadgeMusicScapeTest | the chat began to open 2 ms after the 15 s limit | wait 60 s |
| LobbyPicksTest | the phone's keyboard was still starting after 20 s (likely, not proven) | wake the keyboard before the class |
| EveryMusicRoomTest, TitlePicksTest (emulator died before) | Input dispatching timed out, in software drawing | with the heavy classes, below |

## The emulator died: never a known fault

PicksAwkward, SlideFilmLeftOut, StudioSoundHeard, ToastOnTop, RoomLeftovers, SpriteLabImpatient, TitleScreenEdge, SpriteLabSafe and
TitleScreenImpatient (each ...Test) did not run. All three deaths came straight after a MusicScape class (MusicScapeFilm, MusicShare,
ShareInterrupted) whose process had just been killed. One is proven: a fault in the emulator's own graphics driver (`goldfish_sync`).
The other two left no cause in the logs. Listing these would hide tests that prove nothing. Instead run the heavy MusicScape classes
last, or in a part of their own, so that a death takes nobody along; or start the emulator again and run the rest.

## How the list would be read

A file `tools/cloud/known-red.txt`, one line each: `class#method | words of the failure | reason | what would mend it`.
`tools/cloud/class_result.py one` and `each` take it as an option; without it nothing changes, so phone runs are not touched.

- It fails with those words: `KNOWN FAULT, still there: <class>#<method>: <reason>`. Counted by itself; does not turn the run red.
- It fails with other words, or another method of the class fails: FAIL, as now.
- It passes: FAIL, "mended: turn this check round". Whoever sees it takes the line out.
- It was left out, or the emulator died: as now. A listed line never excuses a death.
- `total` counts known faults apart ("61 passed, 4 known faults"), and a run with nothing but known faults is still red.

What it takes: about 40 lines in `class_result.py`, cases in `tools/cloud/test_class_result.py`, and one patch to
`avatar-emulator.yml` (fetch the list beside the script, pass it on, write the known lines in the summary). Two cares:

- A time-out ends the process, so the words must be looked for in the whole output, not only in the method's own message.
- Tests that put their whole log into the assertion show 200 letters of it, often not the failing line. The reader should pick the
  lines that begin with "FAIL"; the list can only match words that it can see.

A listed fault that passes now and then would turn the run red on a good day. Such a class belongs in the third table, not on the list.

## Order

1. JoyBrush's picture back (two classes, and the app is broken for people today).
2. The heavy MusicScape classes apart or last (9 classes run again).
3. The longer waits and the TitleScreen test.
4. The list, for whatever is still red every time.
