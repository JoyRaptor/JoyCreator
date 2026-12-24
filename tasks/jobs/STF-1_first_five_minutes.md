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

## 12-23: a two-minute film from nothing, by one thumb, every moment of doubt written down

Ten clips, a voice, a song, two titles, on a fresh emulator, scripted touches at Note 9 size (`stfirst_twomin`), not a person's hand.
Made, exported and shared: 63 touches from the lobby, 11 checks passed, none failed (run 51440545778,
[picture](../screens/studio-joint-20261223/film_done.png)). The new clip rule was not put to the test here (all ten clips came in at
once, in the order tapped); the song's note did what it says.

| Step | Moment of doubt | Now |
|---|---|---|
| Ten clips | Android's file picker sometimes opens on an empty Recent page, and shows no numbers: clips come in the order they are tapped, which nothing says | Android's own screen; left |
| First title | "One good day" is wider than an upright picture and runs off both sides | **the owner's choice** (his Auto width rule of 09-29) |
| Voice | Nothing said a recording was running but a white Stop; past the end of the film even that went back to Play, and it recorded on unseen, over three minutes in one walk | **fixed**: a red Stop and the running length, also past the end ([picture](../screens/studio-joint-20261223/voice_recording.png)) |
| Song after a voice | The playhead stays where the voice stopped, so a song added now starts there | **the owner's choice** |
| Song | Its note says how far it runs past the film and offers to end it with the film, for a few seconds only. Missed, the film keeps black at its end (30 s here) | **the owner's choice** |
| Song under the voice | Nothing in sight makes the song quieter while someone speaks. "Duck under..." is only in the sound lane's own menu | **settled** by W1-P014 the same day: music steps back by itself (not walked again here) |
| Second title | With a sound picked, Text is two swipes along the tool row | open |
| To the middle | A quick flick along the film started on a clip's cyan end and trimmed 4 seconds off it, unasked, while the song was picked. Nothing said so | **fixed** (STF-b, a213555208) |
| Move a clip | With a clip picked, Move is one to three swipes along the tool row | open |

Suggested: a new title shrinks to fit the picture until its size is touched; Stop puts the playhead back where the voice began;
the song's note stays up until it is answered or the film is touched.

## 12-23: a flick never trims (STF-b), landed a213555208

- The end of a clip, title, sound, transition or slide's rest is only taken hold of by a touch that rests on it for a moment (under
  a tenth of a second) or that sets off no faster than a drag. A touch that is off at once looks along the film, and the film
  follows the finger from where it came down. A flick that gathers speed late is seen as it lets go: the end goes back, no Undo step.
  The rule is `pick/EndGrab` (90 ms, 36 dp); its test plays hands of every speed at four screen rates (`run-endgrab.sh`, 110 checks).
- While an end is dragged, and for a moment after, the ruler shows the new length and the difference
  ([picture](../screens/studio-flick-20261223/trim_length.png)). One Undo puts it back.
- Tried by finger and pen at five speeds of looking and three of trimming, on ends that lie close together (a 0.7 s clip, titles 50 ms
  apart), with the song picked and not (`StudioFlickTest`, motion-emu `flick`): the old code let every flick trim, the new one
  passes 328 of 328 on the emulator; Note 9: 328 of 328 (queue 1443).
- Found on the way and fixed: a tap that wavered on an end trimmed it a little; a transition's end sprang back when it was let go. From
  reading the code, not seen happen: a trim right after a gentle scrub along the lanes could have left no Undo step.
- Not changed: fade knobs, keyframes and a puppet's tape still take hold at once. They change no length; a flick from one can move it.

## 12-23: the rule for a new clip, in steps the size of a hand's

Walk `stfirst_steps`, 16 of 16 (run 51461102228, [every step](../screens/studio-flick-20261223/clip_rule_steps.png)): add one, play it
to its end, add: last. A nudge back over the join, add: into the join. Add again, untouched: right after that one. Tap late in the
first clip, add: after it. Two Undos by hand, add: beside the playhead, where the tap left it.

One doubt, from the rule itself (read in `JustAdded`, not walked): playing counts as moving the playhead. Who adds a clip, plays only
its first second and adds the next gets that one *before* the clip just added. The note then says where it went and offers Move it to the end.
