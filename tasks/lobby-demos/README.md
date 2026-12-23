# The lobby's demo clips

When a room has nothing of the person's own yet, its box in the lobby plays that room's short clip on a loop. The moment
they make something there, their own work takes its place. A room without a clip keeps the box it has today.

## What each clip should be

| | |
|---|---|
| Size and shape | 1280 x 720, lying down (16:9) |
| Length | 6 to 8 seconds is best (4 to 10 is allowed) |
| Sound | none |
| Weight | at most 1.5 MB each, 8 MB for all of them together |
| Kind of file | MP4 (H.264), 30 pictures a second |
| The loop | the end flows into the beginning |
| Where the action goes | off the middle: the room's one line of words sits there on a soft dark band. The box is cropped a little differently on every phone and tablet, so keep anything important away from the edges |

What each clip should show is planned in [REEL_PER_ROOM](../show/REEL_PER_ROOM.md). Any film works as a start, also a tall one from a phone: the tool below cuts, crops and shrinks it and melts the loop.

## One file per room

| Room | File | Until the clip is there |
|---|---|---|
| Studio | `studio.mp4` | today's box |
| Capture | `capture.mp4` (shows until something has been filmed) | today's box |
| JoyBrush | `joybrush.mp4` | today's box |
| Avatar | `avatar.mp4` | today's box |
| Sprite Lab | `spritelab.mp4` | today's box, or its live example |
| MusicScape | `musicscape.mp4` | today's box, or its live example |
| TitleScreen | `titlescreen.mp4` | today's box, or its live example |

## Putting one in (for whoever builds the app)

    python tools/lobby-demos/make_clip.py studio "the film.mp4" --start 3 --seconds 8

- `--start` is where the piece begins; `--focus 0` to `1` says which part of a tall film to keep (0 top, 1 bottom).
- It writes `app/src/main/assets/lobby_demos/studio.mp4`. That is all: no code changes.
- `python -B tools/check_lobby_demos.py` (part of the UI gate) refuses a clip that breaks the table above.
- To try one on a phone with a debug build, without building: put it in `Android/data/<app>/files/lobby_demos/` and
  open the app again.

## How it behaves

Silent. It starts from its own first picture. It stops when the lobby is covered or the app is away, and it rests on that
first picture when the phone's animations are off, battery saver is on, or "Lobby pictures" is set to still.
It never shows before the person's own work has been looked for, nor while their Joy Creator folder can't be reached.
Rules: `HeroDemo.java`. Tests: `tools/jvm-harness/run-heroclips.sh`; walk: `lobby_demo.sh`.
