# Timeline hunt, 2026-12-25 (UX-GRP builder)

Found by reading the code; nothing here had been reported. The fixed ones landed 2026-12-29.

## Faults, in the order they are being taken
| # | What a person does | What goes wrong | State |
|---|---|---|---|
| 1 | Slow clip (under 0.5x), playhead just inside it, Add a video, Undo | Undo removes the NEXT clip | fixed; emulator test failed before, passes after (two-fingers) |
| 2 | Pinch while trimming the film (also fades, transition length, freeze) | the trim sticks with no Undo; the next touch trims again | fixed; emulator test failed before, passes after (two-fingers) |
| 3 | Pinch while carrying a film clip | the next tap drops it somewhere | fixed; emulator test failed before, passes after (two-fingers) |
| 4 | Delete tapped while a trim is held | the next clip gets the deleted one's trim | fixed; emulator test failed before, passes after (two-fingers) |
| 5 | First of two fingers lifts first during a trim | the end jumps to the other finger | fixed; emulator test failed before, passes after (two-fingers) |
| 6 | Full phone: every save fails | nothing is said; an hour's work can be lost | fixed; emulator tests written, runs going (save-and-duplicate); PC test 'workloss' |
| 7 | Transcription running or just finished, then Undo | the words are dropped or taken along | passed on to studio-voice |
| 8 | "Copy look to all" | no Undo at all; Undo takes back something else | fixed, by reading only |
| 9 | Heal after a split | loses a transition, struck words or a half's own settings; titles lose their clip | fixed; PC test 'cutandheal' failed before, passes after (length-edits) |
| 10 | Split a looped or Still-extended clip | both halves keep the extension: the film gets longer | fixed; PC test 'cutandheal' failed before, passes after (length-edits) |
| 11 | Split close to a blend | the blend shrinks, all later clips move, layers stay | fixed; PC test 'cutandheal' failed before, passes after (length-edits) |
| 12 | Carry one clip elsewhere in the film | a transition ends up on another pair of clips | fixed; PC test 'cutandheal' failed before, passes after (length-edits) |
| 13 | Remembered answer for stranded titles, then delete a linked pair or cut silence | the titles go into the step BEFORE: two Undos, and the wrong edit reverts too | fixed, by reading and the random-edit run |
| 14 | Cut silence (gap mode, looped clip) with transitions after it | transitions sit at the wrong cuts | fixed; PC test 'cutandheal' failed before, passes after (length-edits) |
| 15 | Consolidate, Revert, Undo | Undo says it did something and did not; unsaved edits lost | fixed; emulator tests written, runs going (save-and-duplicate) |
| 16 | Duplicate with a sound or visualiser picked | the FILM clip is doubled | fixed; emulator tests written, runs going (save-and-duplicate) |
| 17 | Duplicate a film clip | the copy is not in the seamless player | fixed; emulator tests written, runs going (save-and-duplicate) |
| 18 | Edit a card's code after duplicating it | the copy changes too | fixed; emulator tests written, runs going (save-and-duplicate) |
| 19 | Duplicate a leader and its follower | the new follower follows the old leader | fixed; emulator tests written, runs going (save-and-duplicate); PC test |
| 20 | Home, or Undo, while something is dragged on the picture | moved with no Undo step, or a step lost | fixed; emulator tests written, runs going (save-and-duplicate) |
| 21 | App killed during a trim | half a trim may have been saved | fixed; emulator tests written, runs going (save-and-duplicate) |
| 22 | Undo of a sprite delete | it may come back behind another sprite | fixed; PC test |
| 23 | Sprite flip and end behaviour, chapter name, caption box size | no Undo step | sprite: fixed, by reading; chapter name and caption box passed on to studio-voice |
| 24 | Delete stranded titles on a named lane, Undo | the lane's name is gone | fixed, by reading only |
| 25 | Split a title that runs over two clips; split a linked pair with struck words | the right half rides the wrong clip; starts early | title: fixed, PC test; linked pair: fixed, by reading |
| 26 | Edit a film card's code by hand | its keyframes, effects, speed, name and trim were thrown away | fixed; emulator tests written, runs going (save-and-duplicate) |

## For the owner to decide
- Copy and paste of objects does not exist in Studio, not in one film and not between films. Only Duplicate.
- Trim the front of a clip: titles over that clip keep their place while its pictures move under them. The code calls it a known limit.
- Markers do not move when the film gets longer or shorter.

## Safe, because
Plain split and its transition, trim of a clip shorter than its transition, group moves, align and edge flags (zero, past the end, blocker, locked), the project file (written aside, checked, renamed, with a backup), marker file, card films and reversed copies (made under another name first), snapshot Undo with old steps, marker edits, group/ungroup, transition edits, long-press timers with a second finger, Undo while the timeline is held. Line numbers are in the helpers' reports in this session.
Not traced: speed, freeze, volume and paste-of-picture end to end; puppet pins and helper views under two fingers.

## Landed 2026-12-29, with P124 (`claude/card-on-top-3`)

The black picture after Undo was the test film's own first picture; one real fault was behind it: after a delete the player stood at the start of the next clip's file, not at its cut. Fixed in `FaditorPlayerManager`.
Left: the Note 9 look (STU-hunt9). The notes from the pause follow, as they were.

## As it stood on 2026-12-25

**Next step:** read the runs below; when the black picture after Undo is explained and `claude/studio-1225` is green, rebase it on joy-creator, run the full Studio suite once more and land it.

- `claude/studio-1225` holds everything: one drawer over another, a clip put in front, quick taps, two fingers, length edits, saves and copies, and faults 1 to 26 above. Its code is d682377950.
  PC tests there: `run-cutandheal.sh` 63 of 63, `run-workloss.sh` green. The app itself has not been built on the joined branch yet.
- `claude/card-on-top-3` is P124 on top of it. It also carries the card label from `surface/card-way-in`, which lands first.
- **Black picture:** on the emulator the preview is black after an Undo that brings a film clip back into the one-clip player (`StudioClipInFrontTest`). Not known yet: the app or the emulator's decoder.
  The two `clipblack` runs try a seek, the view given again, loading again and playing, in that order; look for "black, after" in motion-log.txt. If the emulator alone is to blame, prove it on the Note 9.
- Runs on GitHub, unread: `clipblack` 51812178240 (steadier graphics) and 51812178506; on the joined branch `twofingers` 51812859507 and the full Studio suite 51812859873; `cardtop` 51813076684;
  `savecopy` 51811682845 (fixed) and 51811682683 (before the fixes, should fail); `messy` on the length edits 51809712306. Read: `busytap` 51808391839, quick taps pass, only the black picture failed.
- Owed when it lands: STATE, KEYS-1, POINTS, ROADMAP, BOARD, `POSTSHIP_IDEAS.json` P124; the SHA to the Surface and leftover-screens sessions; Note 9 checks (StudioClipInFrontTest, StudioCardOnTopTest,
  StudioInAHurryTest#oneOverAnother, StudioFullFilmTest); reading the queued STU-5a re-check, then deleting the two `stu-full` builds from the phone queue's folder.
- Tell the owner at landing: one tap on a title or picture now only selects it (since 11-10 it opened the drawer); the Opacity slider without keyframes is saved now.
