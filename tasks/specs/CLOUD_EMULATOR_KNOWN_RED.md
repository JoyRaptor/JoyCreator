# Known reds on the cloud emulator (12-30)

Built and on joy-creator since `5e6c5446b4`: the list `tools/cloud/known-red.txt` and its reader in `tools/cloud/class_result.py`, the heavy
classes last (`tools/cloud/shard_classes.py`), and both in `avatar-emulator.yml`. This note says which reds of the push-started "Avatar emulator tests" run are listed as known, how the list
is read, and which reds must be mended instead. Read from run 52680989812 (on 9f7397758d, six parts); "red before" means the
class was also FAIL in run 52668745166 (on 388ab320b8), whose class lines only were read, not its messages.

A list alone did not make that run green. Of 24 red classes, 9 never ran (the emulator had died under them), 2 show one app fault,
and several are slow, not broken: they may pass one day and fail the next. So: mend the app fault, put the heavy MusicScape
classes by themselves, and list only what fails every time for the emulator's own reasons.

## Not listed: mended, or to be mended

| Class | Why | State |
|---|---|---|
| AvatarPartRoundTripTest, AvatarOddArtTest | App fault: JoyBrush took "no file there yet" for "the old file cannot be kept safe" and refused to write. Send to Studio, Share picture and the export into the Joy Creator folder were refused too. Came with bb0b22ccb0 (12-25). | mended, both green (run 52703962578) |
| TitleScreenLettersTest | The test was out of date: since a9307f014d (12-24) the neon look draws words it has no letters for in the plain font. | mended, green (run 52705127832) |
| MusicScapeImpatientTest | The test, not the app and not a phone matter: its 440 Hz note fell between the eight bars of its look, so they stayed flat and the film had no colour. | mended, green (run 52705127832) |
| AvatarIjsDeviceLookTest | The test: it counted colours in the empty strip above the chips. Their pictures were there; no wait was too short. | mended, green (run 52709126941) |
| SmallButtonsTest | Copy beside Joybot's words shows just under the 47 dp the test asks for. A near miss still copies. The app is about 1 dp short, or the test is too strict. | open, Joybot's chat |
| JoybotUndoRoomsTest, storyBoard | The test: it compared the number the board's next card gets, which Undo leaves on purpose. | mended, green by itself (run 52753739600). After the class's four other rooms the phone's folder picker can stop responding (run 52750682199): the emulator, not the app |
| AvatarImpatientTest | App fault: Studio cuts a character off at the edge of its own drawing (`CharacterItemPuppet`, `clipRect`), the room's stage does not. What the foot holds loses its lowest part in the film. The test's allowance hides it on most days (off by 0.053, 0.063; allowed 0.06). | open, Avatar and Studio |

## Listed: the same words in two runs (52680989812, 52705429773)

| Class#method | Words | Reason |
|---|---|---|
| TitleScreenFirstWordsAndSongTest#firstWordsAndSong | TextLabActivity (server) is not responding | drawn in software: the screen is held for more than 5 seconds |
| MusicScapeShareTest#share | VisLabActivity (server) is not responding | the same |

A graphics card in the emulator, or a phone, would mend both.

Looked at and not listed, because they fail differently from run to run: MusicScapeFilmTest (Joybot's question not found; another time it
died of ARM code, SIGILL) and MusicScapeShareInterruptedTest (not responding, three times; another time only the words about a song that is gone came
after the test's ten seconds; it waits sixty now, not yet proven).

## Better mended or moved than listed: slow, so unsteady

| Class | What happened | State |
|---|---|---|
| JoybotBadgeMusicScapeTest | the chat began to open 2 ms after the 15 s limit | waits 60 s, green (run 52705127832) |
| LobbyPicksTest | the phone's keyboard was still starting after 20 s (likely, not proven) | waits 60 s, green (run 52709126941) |
| EveryMusicScapeRoomTest (since 12-31 two classes, with EveryMusicScapeRoomOthersTest), TitlePicksTest | Input dispatching timed out, in software drawing | open; EveryMusicScapeRoomTest goes last, TitlePicksTest in its turn |

## The emulator died: never a known fault

PicksAwkward, SlideFilmLeftOut, StudioSoundHeard, ToastOnTop, RoomLeftovers, SpriteLabImpatient, TitleScreenEdge, SpriteLabSafe and
TitleScreenImpatient (each ...Test) did not run. All three deaths came straight after a MusicScape class (MusicScapeFilm, MusicShare,
ShareInterrupted) whose process had just been killed. One is proven: a fault in the emulator's own graphics driver (`goldfish_sync`).
The other two left no cause in the logs. Listing these would hide tests that prove nothing. Instead five classes now run
last, each in a part of its own, so that a death takes nobody along: those three, EveryMusicScapeRoomTest, and JoybotBadgeMusicScapeTest, after
which it died in run 52705127832. A part that runs out of its 65 minutes loses that last class.
`tools/cloud/shard_classes.py` deals by the minutes in `tools/cloud/class-minutes.txt`; eight parts are a patch
(`tasks/patches/emulator-deal-by-minutes.md`).

The first full run with all this, 52718991636 on `5e6c5446b4`: the emulator died in no part, and both listed faults were read as known. Parts
3 and 4 ran out of time, so five classes were not finished or never began, MusicScapeFilmTest and JoybotBadgeMusicScapeTest among them.

## How the list is read

`tools/cloud/known-red.txt`, one line each: `class#method | words of the failure | reason | what would mend it`; more than one failing line:
their words with ` ;; ` between them. The workflow gives it to `tools/cloud/class_result.py` with `--known`, from the tested commit; phone
runs do not use it.

- It fails with those words: `KNOWN FAULT, still there: <class>#<method>: <reason>`. Counted by itself; does not turn the run red.
- Other words, another failure beside it, or a crash that kept other methods from running: FAIL.
- It passes: FAIL, "mended: turn this check round". Whoever sees it takes the line out.
- It was left out, or the emulator died: as without the list. A listed line never excuses a death.
- `total` counts known faults apart, and a run with nothing but known faults is still red.

A time-out ends the process, so its words are looked for in the whole output. A fault that passes now and then would turn the run red on a
good day: it does not belong on the list. Read the words in two runs before you add a line.
