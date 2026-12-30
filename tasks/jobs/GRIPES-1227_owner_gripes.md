# GRIPES-1227: the owner's gripes of 12-27

**Milestone:** ship  ·  **State:** 🔨  ·  **Owner:** orchestrator (each row has its own session)  ·  **Checked:** 2026-12-29 against `62466f2dbc`

## Why it matters (for the user)

The owner used the app on their own phone and wrote down what went wrong. Each line is a person meeting a
fault or a rough spot; none is closed before a test that failed first passes, or before their pick where it
is a matter of look.

## The list, in their words, and who has it

| Row | Their words (12-27) | With |
|---|---|---|
| AVA-g1 | "In Avatar Studio tops is not showing in the character preview and no characters are showing in the open character preview" | rooms-closeout |
| AVA-g2 | "default puppet tops when I move his head his body changes its rotation in the turret" | rooms-closeout |
| AVA-g3 | "in the setup or in the motion I can't select the in between that angles to change them" | rooms-closeout |
| AVA-g4 | "in the motion and arrange I can't move his head or his paws around to play with them or to trial emotion with them they're just stuck" | rooms-closeout |
| AVA-g5 | In Perform: grabs his head to steer his look, "instead his whole body comes and his head doesn't rotate" | rooms-closeout |
| BOT-g1 | "clicking joybot badge doesn't bring up Joybot it brings up a list of things with a talk to Joybot button at the bottom; that is not integration! That's slapping a menu with the front door. Any option that come up from clicking that Joy bought button into the menu should be integrated in in line since I bought conversation" | joybot-closeout, once the room is known. **Landed 12-29.** Wrong were Avatar Studio (a sheet of tips with Talk to Joybot at its foot) and JoyBrush (the menu panel with an ask box at its foot); every other room's badge already opened the chat. Now both open it: the tips are buttons in it, JoyBrush's eight groups unfold in it and settings change there. Only JoyBrush over the lock screen keeps a small panel (the chat shows earlier talks). Portal takes the same piece (`RoomCard`). Owed: a look on a phone |
| PLAY-g1 | A clip paused half-way, echo removed by Joybot: "the rest sounded better but then it could only play from halfway and if I rewound it it would still jump forward to the part I first paused" | player-toolkit |
| PLAY-g2 | "scrubbing a short clip couldn't get a specific frame" | player-toolkit |
| PLAY-g3 | "one of my videos was off by three seconds in audio to transcribing ... it said a previous version did this and offered to put it back which I took but I do not think it did it well" | player-toolkit |
| PLAY-g4 | Same film in four players: "ours was the ugliest ... It starts the video with play in the middle of the screen"; 12-29: "it's in the way immediately. Everyone else's are out of the way. Cleaner, they have options along the top and the bottom" | player-toolkit: options page, then their picks |
| STU-g1 | "I cropped a video in studio to 16:9 and now I don't know what my projects dimensions are in pixels ... needs clarity whether I am cropping to a new size or just re ratioing" | studio-bugs: DONE 12-29, built as drawn after the owner's pick (`model/FilmSize`, Film shape sheet, crop bar, export sizes); emulator proof, phone try owed |
| FILES-1 | "searching for a video to import relies on Androids default file browser ... the wrst possible ... perhaps we should ha e our own premium file browsing experience and make it default" | file-explorer (back end), Portal designer (look) |
| JB-g1 | "when I tried to move the toolbar from the left hand side to the right hand side ... it wouldn't snap to the edge and then when I manually place it at the edge it popped about a centimeter away" | jb-tools |
| JB-g2 | "the direction for rolling your phone so that paint bleeds should only appear when you have a watercolor pen that actually uses that and also I'm not seeing the water droplet" | jb-tools |

The player's present look was built to the owner's picks of 12-10 (D1: one big round play in the middle; Joybot
lower left). PLAY-g4 revises both; Joybot is upper right in every room since 12-26. Their six screenshots are
kept outside the repository.

**JB-g1, fixed 12-29 (jb-tools).** The strip kept a layer column's width (60 dp, about a centimetre) free on the right for its
whole height whenever the layers were open, though the column is only as tall as its layers. It now stands at the edge under
the column, and steps aside only when it does not fit there. Not an inset: with the layers shut the old app was right.

**JB-g2, fixed 12-29 (jb-tools).** The pad showed for every brush once switched on; it now shows only while the brush in hand
lays paint that runs. The water drop was never missing from the app: it is tied to watercolour brushes, on the old app too, so
with any other brush the pad stood there without it.

39 of 39 suites green (run 52603357961; android 1249 tests); four of the new tests fail on the old app (52598026712). On an emulator with the Note 20's screen shape the fixed app passes 19 of 19 (52603310860), the old one shows both faults (52587625827).

## Done means

Each row: a test that fails on the old build and passes on the new, landed; or, for PLAY-g4 and STU-g1, the
owner's pick and then the same. The older entries of the same note (12-03 to 12-13) were taken up in earlier
jobs; any still open is checked against the code before it is listed again.

## AVA-g1 to g5: what was found (12-29)

One root for g2, g4 and g5. On the design page every finger takes what it lands on: a hand, a foot, the head (it turns the
way it is dragged), else the body; in Motion as well as Perform. The phone only knew hands and the walking body, in Perform,
one finger. So a finger on Topps's head took his body: he walked after it, and pulled down he went onto all fours (the "body
changes its rotation": 107 degrees on the old build). In Motion nothing could be taken.

- **Fix:** `avatar/ui/LiveGrab` (plain Java, the design page's liveGrab) behind `StageView`'s new `StageFingers`; the head's and
  the character's outline from `SolverStage`; feet through `Inputs.holdFoot`. Set up and Arrange are untouched. A character that
  does not walk leans when pulled by its body, and its held foot stays where it was put.
- **Proof:** `AvatarLiveFingersTest` on the cloud emulator, built-in Topps and a hand-edited copy (walking off, head renamed):
  old build 52586811640 fails 15 checks, new 52610794217 passes; pictures looked at. `tools/jvm-harness/run-avatar-livegrab.sh` 26.
  Older Avatar tests on the new build: 52600568245.
- **g3:** the angle pad drew a small diamond between two dots and a tap on it did nothing; it now opens the landmarks on those
  two drawings (`AvatarAngleBetweenTest`, same runs). The quarter dots did select on the old build. Still open: the hint says
  "Drag in the pad to turn it" and the phone's pad has no drag; and which of these the owner meant.
- **g1:** not reproduced. In the Menu all seven cards get their pictures on the emulator, a folder character too. Asked the
  owner which screen, and whether names showed with empty pictures or nothing at all.
- **Limits:** a held foot is not yet written into a take; Studio's performing pop-up still takes hands and the body only.

## AVA-g1 to g3, second round (12-29, after the owner's answers)

- **g3, "all of these ... at least parity with" the design page:** the pad had dots and diamonds but no drag. A finger dragged
  across it now turns the head with it (`AnglePad.turning/turned` to the room's `turnPad`: the stage is drawn with the pad's
  turn, part-way between drawings); when it lifts the nearest drawing stays, as on the design page. `AvatarAngleBetweenTest`:
  old build 52621672803 fails (the head does not move while the finger drags), new 52621756554 passes; pictures looked at.
  In Motion the Perform panel's head pad was already there.
- **g2, "also on the left controller underneath":** not reproduced. `AvatarHeadPadTest` puts a real finger on Perform's head pad,
  to each side and corner: the head goes there, and the body, a leg and the tail keep their turn and place (run 52620993075).
  The earlier and today's built-in Topps do not differ in anything that could do it. Open: which build was on the phone.
- **g1, the Menu's row of cards:** a fault that fits. Each card's picture is drawn by reading the whole character, one at a
  time, and only sixteen were remembered, none after the app closed. With twelve characters of one's own, the next visit
  after a restart showed 8 of 18 pictures after 4 s (52628888617). `CardPictureFiles` keeps each picture as a small PNG in the
  app's cache under the file's name and date; a later visit shows all at once, a changed character is drawn again
  (`AvatarMenuCardsTest`, 52630217219; the screenshot's own pixels are checked). Also: the built-in characters stand after the
  person's own, so Topps can be off the right edge. Whether this was the owner's case is theirs to say.
- Older Avatar tests on the final build: 52630217219 and 52630219956.

## What was found and done: the player (12-29)

- **PLAY-g1, g2, one cause.** The shared player jumped to the nearest key frame. In a film with key frames far apart, "back a
  little" from the middle landed in the middle again, and most frames could not be reached. `PlayerSeek` now sends every jump
  exact; `FineScrub` slows the film as the finger is lifted off the bar, down to a frame for every 8 dp. A quick finger still gets
  key frames where they are close together. `PlayerSeekTest` reads the frame number off the picture: old player 9 checks failed
  (back to 7 s landed at 10.4 s, run 52584203921), new one passes (run 52596378820). Not checked on the owner's own film.
- **PLAY-g3.** "Put it back" is Studio's offer for films an old build cut short; it restores a clip's end and touches no transcript.
  A film in pieces whose own clock starts at 3 s (cut out of a longer one, or a stream) was played 3 s late, while its words are
  counted from its beginning; and its length read 3 s too long, so the offer could put back time that never was. The index now
  counts from the film's first moment (`FilmPieces.clockUs`, in the reader that is ours since 12-29). `run-latefilm.sh`; `OLD=8958896e4f` fails 4 checks.
  The owner's own film was not looked at: if it is still 3 s off after this build, that film is needed.
- **PLAY-g4.** Options page made 12-29 (four directions, every part to swap, a tick list, a copy line). The owner's picks, same day:
  "mixed · P2 B3 W1 T1 A1 F1 S2 G2 · on screen: loop, speed, save frame, turn, fill, captions, small window". So: the slanted set at the
  foot, the sound as the bar with the time over it, icons beside play and over the bar, back + name + Joybot on top, share/edit/delete
  only with Joybot, only the film in the first second, the neighbouring frames while a finger goes frame by frame, graffiti round the film.
  And with Joybot: ambient light (optional), black instead of graffiti, slanted or round buttons, the old sound wave (the Studio's
  four-colour wave is the default). Being built on `claude/player-look`.
- **Seen, not done:** with the screen off, an edited film goes on as the original (its echo back): `PlayerVideo.handOffToScreenOff`
  hands over the file, not the version that plays.
- **PLAY-g4, built 12-29.** To the picks above. The look it had stays a choice: Joybot, Player look…, The earlier look; or Settings, Video player,
  As it was before, "Play in the middle of the video". On gives play in the middle, black around it and the old wave, each still
  changeable on its own; off gives back what was set before. `PlayerLookTest`, `SettingsPagesTest`. Open: PLAY-wave, PLAY-g4-phone.
