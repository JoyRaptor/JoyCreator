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
| BOT-g1 | "clicking joybot badge doesn't bring up Joybot it brings up a list of things with a talk to Joybot button at the bottom; that is not integration! That's slapping a menu with the front door. Any option that come up from clicking that Joy bought button into the menu should be integrated in in line since I bought conversation" | joybot-closeout, once the room is known |
| PLAY-g1 | A clip paused half-way, echo removed by Joybot: "the rest sounded better but then it could only play from halfway and if I rewound it it would still jump forward to the part I first paused" | player-toolkit |
| PLAY-g2 | "scrubbing a short clip couldn't get a specific frame" | player-toolkit |
| PLAY-g3 | "one of my videos was off by three seconds in audio to transcribing ... it said a previous version did this and offered to put it back which I took but I do not think it did it well" | player-toolkit |
| PLAY-g4 | Same film in four players: "ours was the ugliest ... It starts the video with play in the middle of the screen"; 12-29: "it's in the way immediately. Everyone else's are out of the way. Cleaner, they have options along the top and the bottom" | player-toolkit: options page, then their picks |
| STU-g1 | "I cropped a video in studio to 16:9 and now I don't know what my projects dimensions are in pixels ... needs clarity whether I am cropping to a new size or just re ratioing" | studio-bugs: proposal first |
| FILES-1 | "searching for a video to import relies on Androids default file browser ... the wrst possible ... perhaps we should ha e our own premium file browsing experience and make it default" | file-explorer (back end), Portal designer (look) |
| JB-g1 | "when I tried to move the toolbar from the left hand side to the right hand side ... it wouldn't snap to the edge and then when I manually place it at the edge it popped about a centimeter away" | jb-tools |
| JB-g2 | "the direction for rolling your phone so that paint bleeds should only appear when you have a watercolor pen that actually uses that and also I'm not seeing the water droplet" | jb-tools |

The player's present look was built to the owner's picks of 12-10 (D1: one big round play in the middle; Joybot
lower left). PLAY-g4 revises both; Joybot is upper right in every room since 12-26. Their six screenshots are
kept outside the repository.

## Done means

Each row: a test that fails on the old build and passes on the new, landed; or, for PLAY-g4 and STU-g1, the
owner's pick and then the same. The older entries of the same note (12-03 to 12-13) were taken up in earlier
jobs; any still open is checked against the code before it is listed again.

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
