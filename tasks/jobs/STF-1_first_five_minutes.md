# STF-1: Studio's first five minutes

An impatient beginner and a pro from another editor, each on a fresh install, make a first film: bring in two clips,
trim, add a title and music, export, share. Every touch is counted and every moment of doubt written down
(`tools/cloud/emulator/stfirst.py`, scripts `stfirst_beginner` and `stfirst_pro`).

## Counts (from the lobby to Android's share sheet)
| Step | Beginner before | after | Pro before | after |
|---|---|---|---|---|
| Start a film (beginner 1 clip, pro 2) | 5 | 5 | 8 | 8 |
| Bring in the second clip | 6 | 4 | - | - |
| Trim, or cut and drop the offcut | 1 | 1 | 4 | 3 |
| Title | 5 | 4 | 5 | 4 |
| Music | 4 | 3 | 5 | 3 |
| Export | 2 | 2 | 2 | 2 |
| Share | 4 | 1 | 4 | 1 |
| **Total** | **27** | **20** | **28** | **21** |

Two touches of the first step are the emulator's file picker opening on an empty Recent page. Before the lobby there
are 8 more touches on both sides, 6 of them the folder step (not changed). Runs: before 51263132388, after 51264160396,
final code 51271256708.

## Fixed (landed caaa58a6f)
- [x] The bottom row opens on Add, Split, Text, Delete. It opened on 1x, Volume, Opacity, Rotate, and Add, Text and
  Delete were off the edge. Tools a person already used or pinned keep their places.
- [x] Add > Video clip goes straight to the phone's videos when no folder is pinned (it was an empty window), and
  several can be picked at once.
- [x] "Audio" in the Add sheet is called "Music or sound".
- [x] The finished screen has Watch, Share and Show in Library for as long as it is up. No notice pops up over it.
- [x] Those three buttons come however late the news of the film is (landed 40e1e0c47). The screen looked for 2 seconds
  and then gave up for good, so on a slow device they never came. It now looks for as long as it is up, and searches the
  folder itself when the news is lost. Without the fix they were missing on the phone and tablet emulators 70 and 95
  seconds after the end, with the news held back 8 s (run 51291388721); with it, news late, lost and usual all pass,
  upright and turned, on both (run 51295956969). The delay was forced: no tablet was caught being that slow by itself.
  [Tablet before and after](../screens/export-buttons-20261223/tablet_before_after.png).
- [x] The waveform question is gone. The choice stays in settings.
- [x] The transcript question's button says "Not now" while nothing is ticked (it said OK).
- [x] The picture shows the clip that was just added (it stayed on the old film).
- [x] A typed title is saved by itself (it was saved only at the next edit).
- [x] A film whose first clip was copied in is called Untitled, not a 64-letter code.
- [x] The first title or song starts at 0, not a tenth of a second late.

Pictures side by side: [before and after](../screens/studio-first-five-20261222/before_after.png).

## The owner's picks (12-23, B and B), landed e64e757305
- [x] **A song longer than the film** stays whole and the film grows, as before. The note says how far it runs past the film
  and has **End it with the film**: a short fade, the rest only hidden, one Undo.
- [x] **Where a new clip goes.** Just added something and the playhead not moved since: right after it, anywhere in the film, so
  four adds give A B C D. Playhead moved (scrubbed, tapped, played): the cut nearest to it. A new project counts as just
  added. When it does not land last, the note offers **Move it to the end**, and the next one follows the moved clip. Undo
  puts the spot back. One rule for every way in: `faditor/model/JustAdded` (files, asset browser, pictures, black clips,
  characters, slides, Joybot, several files at once in the order picked).
- Proof: `run-justadded.sh` 28 of 28 (22 fail with the old rule alone: four adds gave D C B A); Studio suite 424 passed, 0 failed;
  emulator walks `stfirst_spot` and `stfirst_picks`, pictures looked at (run 51391725865).

## Open
- [ ] The Library opens on Projects after an export, where the finished film is not. Share and Show in Library on the
  finished screen go round it.
- Two films with the same name in different project folders: the buttons could open the wrong one (not seen happen).
- Not seen on a phone yet; timings on the emulator say nothing about a phone.
