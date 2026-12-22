# A serious audio editor: research and design (W1-P014, 2026-12-22)

Design only. No app code is written; the owner picks first.
Try-it page: `tasks/design/UI-Sound-editor-options.html` (private: https://claude.ai/artifact/BLL1Xa1T5wNaatsHdf4Us1).
Recommended picks: `A4 B4 C1 D2 E1 F3 G1 H1 I1`.

It is for editing recordings, not composing: the music room waits until after launch. It is the Studio we have with
a sound-only layout, not a second editor.

## What it builds on

- `RULINGS_NEEDED.md` section 9 (his three blockers), `FUTURE_PLANS.md` S5 and D-11.
- `SPEC_AUDIO_DRAWER_20261209.md`: Sound, Effects, Move tabs and effect cards. Kept as they are.
- studio-voice's branch `origin/claude/stu-bake-short-audio` (not landed on 12-22): EQ card, keys on sound cards,
  Tone, Bleep in the transcript, card drag, Before/After tape. A stretch uses these same cards.
- `UX-GRP_research_and_design_20261222.md`: hold and sweep, the button row by the thumb, After, Together. Its picks
  are also open. If he turns hold down there, use B2 (a mark button) here.
- Rulings: one card model for picture and sound; edits are recipes; length changes never silently break sync; one
  Undo per action; info never looks like a button.

## Today, job by job

Counted from the code at `757527cfc`, not timed on a phone. Tap, hold, drag = 1 each; scrolling is free.

| Job | Steps today | Touches |
|---|---|---|
| Start from sound | New, Blank audio project, Audio, file | 4 + picker |
| Tidy a voice note | Clean voice (2), Cut gaps (2 more), drag both ends (2) | 6; ums not reachable |
| Ums and gaps | gaps: select, Clean, Cut gaps = 3; ums need the hidden transcript | cannot be done |
| One bad bit | two splits, select, hold, Effects, chip, Apply | about 9 |
| Cut a middle and close it | two splits, select, delete, drag the tail | 7 to 8 |
| Two voices | one recording: no. A recording each: Even out loudness, about 4 per clip | no / 4 each |
| Music under a voice | add the music, hold its header, Duck under | about 6 |
| Send the sound | Export, sound only | 2 to 3 |

### Faults found on the way

Read in the code by me; none run on a phone. They stand on their own whatever he picks.

1. **The transcript cannot show in a sound-only project.** `transcript_panel` is a child of `player_container`, which
   `updateAudioOnlyLayout` hides.
2. **Cutting gaps in a sound breaks sync.** `cutAudioSilences` swaps that one clip; later clips and other lanes stay.
3. **Ducking hears one piece of voice.** `applyDuck` stops at the first voice clip that gives a curve.
4. **The mini-map is empty with no video.** `drawMinimap` returns early.
5. **Repeated words count as fillers.** `strikeFillers` strikes "very very".

From the code study, not checked a second time: the export loudness target measures the first clip only; audio pieces
cannot be shorter than 500 ms; clean-up covers a whole clip only; loudness choice returns to Off each time.

## What others do

**V** = the maker's own page · **T** = third party · **?** = a search excerpt or unclear. Counts come from written steps.
No rival app was run.

| Job | Best found | Touches |
|---|---|---|
| Start from sound | Ferrite [1] V | 1 |
| Tidy | Apple Voice Memos, one middle cut [2] V (Lexis trims in 4 [3] T, no clean-up) | 9 |
| Pauses | Riverside phone [4] ? | 2 + a slider |
| Ums on a phone | none confirmed; CapCut's is desktop only V | – |
| One bad bit | Lexis [5] ? | about 6 |
| Cut a middle | Ferrite two-finger drag, off by default [1] V, manual for v1.4.2 | 2 |
| Two voices in one file | Auphonic does it on the web [6] V; Ferrite levels, steps not stated [7] V | – |
| Music under voice | Ferrite [1] V, old manual, the song already there | about 6 |
| Send the sound | Riverside [4] ? | 3 to 4 |

Worth taking: edges that jump to where sound starts; the cut anchored to the playhead (Ferrite); coughs silenced rather
than cut (Auphonic); the transcript as another way to pick time (Google Recorder [8] V).
Worth avoiding: automatic gap cutting that clips laughs and word endings [9]; controls that do not look like controls.

**No phone editor I found** steps through finds with one thumb, lists ums, pauses and coughs together, cleans a chosen
stretch with before/after, or gives each voice in one file its own level.

**Not verified:** Ferrite 3's steps; Riverside and BandLab pages (blocked); CapCut phone details; ducking in LumaFusion
and DaVinci on iPad; silence removal in Logic for iPad; Hindenburg Field Recorder; Auphonic's phone apps; Dolby On;
WaveEditor for Android. Many pages were read through a summariser. Reddit gave nothing usable.

Sources: [1] service.wooji-juice.com/ferrite/user-guide/ferrite-user-guide-1.4.2.pdf ·
[2] support.apple.com/guide/iphone/edit-or-delete-a-recording-iphc9bdaee83/ios · [3] journalism.co.uk, Lexis article ·
[4] support.riverside.com articles 13993078729245 and 12245776523677 · [5] geeksforgeeks.org/?p=1190987 ·
[6] auphonic.com/help/algorithms/multitrack.html, singletrack.html and /help/web/auphoniceditor.html ·
[7] wooji-juice.com/products/ferrite/in-depth · [8] support.google.com/pixelphone/answer/16267367 ·
[9] sixcolors.com/post/2023/08/editing-the-sound-of-silence/

## The one new idea: a stretch

A stretch is a piece of time you have picked. Pick it by sweeping the wave, by marking its start and end, or by
sweeping words; the same button row comes up by the thumb: Cut, Clean, Quiet, Bleep, Done.

- **Cut** is a range the recipe skips. It leaves a seam; tap the seam and the piece returns. Everything after it on
  every lane moves with it, with a light check.
- **Clean, Quiet, Bleep** are ordinary cards with a start and end, drawn as a bar under the wave.
  `BakedAudioCache.Request` already takes a start and end.

## Directions and touches

| Job | Today | Best rival | 1 Close-up | 2 Words | 3 Steps | Mix |
|---|---|---|---|---|---|---|
| Start from sound | 4 | 1 | 2 | 2 | 2 | 2 |
| Tidy a voice note | 6 | 9 | 6 | 6* | 2 | 2 |
| Ums and gaps, keep one gap | – | 2 (gaps only) | 3 | 2* | 12 | 3 |
| One bad bit | 9 | 6 | 2 | 2 | 4 | 2 |
| Cut a middle | 7 | 2 | 2 | 2 | 4 | 2 |
| Two voices | – | – | 2 | 2 | 2 | 2 |
| Music under it | 6 | 6 | 2 | 2 | 3 | 2 |
| Send as a podcast | 2 | 3 | 2 | 2 | 4 | 2 |

\* Ums only; the long gaps stay. Picks: 1 = `A1 B1 C1 D2 E1 F1 G1 H1 I2`, 2 = `A2 B3 C1 D3 E1 F2 G1 H1 I2`,
3 = `A3 B2 C2 D1 E2 F1 G2 H2 I1`. A script played all eight jobs in all four setups on the page at 412 px: every job
finished in the number shown.

## Where it could let him down

- Ums are a guess; the speech engine drops many. So every find is a mark that can be tapped off, and ums start
  unticked in Tidy.
- A volume for each person needs names on the words. Doing it by itself needs a speaker model; none tested.
- A cleaned stretch may sound like another room at its edges. Needs a short melt and his ears.
- A thumb covers the wave while sweeping; the mark button is the way round.
- People talking over each other cannot be separated.
- With video in the project the picture keeps its place, so the close-up is a button there.

## Cost, in build order

| # | Step | Points |
|---|---|---|
| 1 | Sound-only projects made whole: words shown, mini-map with a colour per lane, short pieces, soft joins | 3 |
| 2 | A Sound door in New: record or open | 1 |
| 3 | The stretch, and cuts that carry every lane and leave a seam | 5 |
| 4 | Ums and gaps marked on the wave, a gap only when everyone is quiet | 3 |
| 5 | The close-up with its words | 3 |
| 6 | Clean, Quiet and Bleep on a stretch | 3 |
| 7 | Music that steps back, as a live card | 3 |
| 8 | Send by purpose, MP3 and WAV, loudness measured on the whole mix | 3 |
| 9 | Two voices: even out, and a volume per named person | 2 |
| 10 | The Tidy list | 2 |
| | **Whole mix** | **28** |

Steps 1 to 4 are 12 and fit the 13 on the row. Later, if wanted: tell voices apart by itself 5, chapters 2.
Steps 6 and 7 need studio-voice's branch landed first.

## Not settled

- Before or after launch (D-11).
- MP3 is not a question of tools: our FFmpeg build is noted as carrying libmp3lame (`VideoKeep.java:12`). The sound-only
  export still needs the path; not run on a phone.
- Whether ducking as a card belongs on the music or on a sound adjustment layer (GEN-1). The page shows it on the music.
