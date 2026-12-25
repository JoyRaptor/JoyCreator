# VOX-3: every clean-up is a card you can hear before you apply it

**Milestone:** M2  ·  **State:** ⬜  ·  **Owner:** open (asked of the Studio STU worker, 12-21)  ·  **Checked:** 2026-12-21 against `c4532cadb`

**Next step (12-25, paused by the owner; all on `claude/stu-land1`, not landed: AUD-live2 dissolves, the export's mix, P073 voice-overs from text):** read run 51806737128 (full Studio suite on d29c9fbcc) and the emulator run on 31e20570f (`StudioVoiceoverWordsTest`, look at its pictures); if green, rebase, compile, land. Then fetch phone build 51802397695 and queue `sound_live_any.ps1` with `blends:mix:play,blends4:mix:play,blends4:old:play` for the Note 9 (entry 1400, before the last cure: 0.6 s behind over five dissolves, sounds on lanes late or missing).

## Why it matters (for the user)
A noise removal on a long recording takes many minutes. The owner tapped it on a 54-minute screen recording (12-21),
waited 15 minutes, and got a short toast. He wants to hear what a clean-up does to his own sound in a few seconds,
switch before and after, and only then run the whole clip, with the card showing its own progress.

## Done when
- [ ] **VOX-3a cards:** every effect on a clip is a card in its effect stack, with its own icon and its own progress
      while it bakes (placeholder icons now; final art from the Fable art session, list below).
- [x] **VOX-3b preview:** tapping an effect chip renders about 5 s from the playhead and loops it, with a "Rendering a
      preview" note. A before/after toggle works at any moment. Moving the playhead renders a fresh 5 s there.
      Cancel throws the preview away. Apply runs the whole clip in the background on the card.
- [x] **VOX-3c waveform:** the tape's colourful 4-band waveform, one waveform labelled "Before noise removal" /
      "After noise removal" that switches with the sound. Never a greyed second one. If two-up reads better on the
      Note 9, it becomes a setting (unsure calls become settings).
- [x] **VOX-3d time:** before Apply on a long clip, say how long the full run will take, from the preview's own speed.
      **12-24, wrong on the Note 9 and put right:** saving is a third of the work and the bar gave it 8 %; the estimate stretched the
      preview's start-up time too. `audio/StepCosts` now keeps what each step costs on this phone, per second of sound.
- [x] **VOX-3e Do it all:** the do-everything chain gets the same preview.
- [ ] Dialog kit and design language followed (glass card, greys fade and colour guides, hover labels on every button).
- [ ] STATE.md row updated (voice clean-up entry), phone-queue look on the Note 9, owner try.

## Where it stands
Built and landed 12-22 (0ed8e9919; full suite 411/0, phone looks seen, real-project run on the Note 9 passed, queue 1262): the preview with its 4-band tape and run time
(`CleanUpPreview`, `PreviewTape`), icon tiles and progress on cards (`BakeBar`), Windy outside (`VoiceCleanChains.WIND`), the EQ
(`EqBand`, `EqCardProcessor`, `EqGraphView`), keys on every live card (`AudioFxCard`, `CardKeys`), the Tone card and bleeps
(`ToneProcessor`, `Bleep`). `SoundFxLookActivity` (debug) works the real drawer by itself and saves pictures: looks preview, eq, gen.

## What is left
- [ ] The proof in a real project on a phone (queue 1271: `SoundProofActivity` works the real editor, then
      `tools/sound_proof_compare.py` holds the export against what the preview played); the owner's ears.
- [ ] Final icons (Fable art session).

## Adjustment layers for sound (12-22)
The owner's ruling (12-21): "audio adjustment layers apply their cards to all sound beneath". They are the adjustment layers the
timeline already has: `AdjustmentLayer.getAudioFx()`, a **Sound** tab in its drawer (`SoundLayerTab`). `audio/bus/SoundLayers`
says which layers a sound passes: the film and the sound lanes lie beneath every layer, a picture-in-picture beneath those above
its lane. `audio/fx/SoundLayerChain` runs them last on each sound. EQ, echo and reverb are linear, so on each sound they add up to
the same as on the mix (SoundLayerTest), which is why the preview plays them live and the export needs no extra pass. Moving a
layer carries its keys; trimming or cutting it leaves them on their sound (`trimStartMs`, `soundKeysFromMs`).
Limits: Tone is not offered on a layer; Linear phase runs as Natural there; the film's and picture-in-picture's preview enters
and leaves a layer at the playhead's tick (export exact); a layer's live spectrum draws one of the sounds beneath, not their sum.

## Speed and Fade are not cards (decided 12-22, for the owner to overrule)
Both were on the art list as cards. Neither fits what a card is without changing how it behaves today:
- **Speed** changes the clip's length and its picture too, and everything after it moves. A card can be switched off, reordered and
  keyed; switching Speed off would pull the timeline about, and its place in the order would mean nothing.
- **Fades** belong to the clip's edges: they are the handles on the tape and the first and last volume keys, and they always run
  after the cards so a reverb's tail fades with the clip. As a card they could be carried above the reverb and would chop its tail.
They keep their own tabs. A cheap middle way, if wanted: a small line in the stack that says "Fades in 0.5 s" and opens that tab.

## Art for the Fable session (placeholders until then)
One icon per card, bold cut-out style (art picks 12-05):
Remove background noise, Remove room echo, Cut hum and ring, Good-mic polish, Do it all, Even out loudness,
Speed, Fade in/out, plus the preview's before/after toggle and a "rendering" state for the card.

## Specs, handoffs and evidence
- Orchestrator brief 12-21 (owner's Note 20 log, owner design asks with the orchestrator's calls).
- Memories: dialog-kit picks 12-04, greys fade / colour guides, unsure calls become settings, every button gets a hover label.

## Files and traps
- `ui/faditor/tools/sound/SoundEffectsTab.java` (Clean up buttons, bake progress `BAKING`), `ui/faditor/audio/BakedAudioCache.java`
  (a preview is a bake with a 5 s span: the cache key already holds start/end), `VoiceCleanBake.java`.
- A preview bake must never replace the clip's source; only Apply does (one undo step).

## AUD-live: the preview's sound lanes, one output for all (design, 2026-12-23)

**What is wrong (Note 9, from the phone's own mixer and its log).** Every sound piece has a player with a decoder and a sound
output of its own. 25 pieces on three lanes: Android answers "no more tracks available" 181 times and takes 5 outputs away,
so lanes and film go silent (about 2 s) and pieces start up to 0.7 s off. 120 shuffled pieces: 27 taken away. With two whole
lanes nothing runs out, but they sit 17 to 41 ms ahead: `AudioLayerSync` measures each start and calls it normal.

1. **One output.** All lanes are mixed by us into one `AudioTrack` (`audio/live/LaneMixer`), whatever the number of pieces.
2. **Readers, not players.** One reader per sound heard AT ONCE (four full lanes: four), handed from piece to piece, the next
   piece opened ahead of time. It is Media3's reader with the export's patch (run-up, exact cuts, MP3 frame count), with our
   own sink that keeps half a second of PCM: the same samples at a cut as in the export.
3. **Same chain as the export.** Speed, `SpanEnd`, voice, cards, volume, pan, adjustment layers, in the export's order, run
   when the sound is mixed and not when it is read, so a slider is heard after about a tenth of a second.
4. **The film is the clock.** The mixer asks where the film is HEARD now, knows when its own next block will be heard
   (`AudioTrack.getTimestamp`), and mixes that moment of the timeline. Under 20 ms off: stretched back by at most 0.5%, not
   audible. More: one 5 ms cross-fade to the right place. No baseline, no restart. Over pictures, muted film and the sound
   after the film's end the editor's playhead is the clock, through the same door.
5. **Pause and scrub.** Pause stops the output and empties it; readers move to the playhead when the finger rests, so Play has
   its sound ready. Scrubbing stays silent on the lanes, as today.
6. **Edits, also while playing** (a cut, a trim, Undo, a clip's speed). The mixer gets the new list of pieces and compares:
   untouched pieces play on, only changed ones are read again. The output never stops for an edit.
7. **Little memory.** Per reader 0.1 MB of PCM and at most 0.6 MB read ahead (estimate, to be measured); no more decoders
   than sounds at once. If the phone refuses one, that sound stays silent, the editor says so once, the rest plays on.
8. **A way back.** Studio settings: "Sound lanes in the preview: new / as before", on as before until the proof is in. The
   editor talks to both through one small interface; `AudioClipPreviewPlayer` and `AudioLayerSync` stay as they are.
9. **Proof, silent.** Pure tests of the mixer against a made-up clock (late starts, stalls, 25 and 200 pieces, edits while
   playing). Then `HearProofActivity` at volume 0: 25 pieces on each of FOUR lanes, play, scrub, play, cut while playing,
   Undo: within 20 ms of the film, no silence that is not in the project. Memory before and after, also on a 2 GB emulator.
10. **Not in it.** The film's own player, picture-in-picture sound and scrub sound stay as they are.

## AUD-live: built and landed after three rounds on the Note 9 (2026-12-23)

**State.** On joy-creator since 12-23 as "Preview in step: Automatic, On, Off" (Studio settings), Automatic from the start:
above 16 pieces of sound, or once Android refuses an output, the new way; else the way it was (`audio/live/LaneWay`). It changes
only while nothing plays and goes back by itself where it fails. History: branch `claude/stu-aud-live4`. What is left is
AUD-live2; no more tuning before that row is picked up.

**What the new way does (Note 9, round three, volume 0).** Film and lanes as recorded from the phone's own mixer:

| project | film against its clock | lanes against the film | read too late |
|---|---|---|---|
| 4 whole sounds, cut while playing | 0 ms | 6 ms ahead | 0 |
| 25 pieces on 3 lanes, music, 25 cuts in the film | 21 ms | 4 ms ahead | 0 |
| 25 pieces on 4 lanes, played, moved, played | 0 ms | 6 ms ahead | 0 |
| 25 pieces on 4 lanes, played | 21 ms | **54 ms late, steady** | 0 |
| the same after cuts and Undo | 21 ms | **50 ms late, steady** | 0 |
| picture-in-picture | 21 ms | 4 ms ahead (the picture-in-picture's own sound: 119 ms and more) | 0 |
| mixed speeds | about as today | about as today | 0 |
| dissolves | 2.0 s behind, as today | voices as today; **music silent 1.5 s, today 0.75 s** | **1.6 s** |

Android refused no output anywhere (today up to 324). The exports of the same version pass every check. 2 GB emulator: lanes in
step to the millisecond, 170 MB against 318 MB today, film silent 0.05 s against 1.0 s.
Not measured: the 20-minute run (the queue's entry hung after the install, before the app was started) and the
120 pieces of round three (the entry hit its 30 minutes; round two: film 1.2 s behind at the end, today 3.9 s and mostly silent).

**What was learnt.**
1. *The recording itself moves sounds.* Two test sounds with nothing else playing: after a pause, when Android's recorder has
   gone to sleep, the second one is recorded 40 to 41 ms from where Android says it was heard, five times out of five and once
   more in the try that woke it; awake, within 3 ms (3 tries). A steady lateness of that size in a recording is no proof.
2. It is not the whole answer: the recorder was kept awake in the two runs that read 50 and 54 ms, and in the four that read
   4 to 6. The mixer's own log, from Android's clocks, has the lanes 8 to 10 ms from the film in all six. So either the recorder
   also does it when an output starts beside a busy one, or Android's clock for one of the outputs is off by 50 ms after some
   starts. A microphone at the speaker would settle it, and the phones have to stay silent.
3. *Dissolves.* The film falls about 2 s behind over five dissolves in both ways, and the playhead steps back at each. Every
   step back is a jump for the lanes. Keeping two seconds of what was read helps the voices and not the music. The cure is the
   film (dissolves in the player that runs on), not the lanes.
4. *Clocks.* Media3 asks Android where a sound is only every ten seconds and guesses between; after a stall it is wrong for
   seconds. Asked twice a second it is worse on a weak phone. Asked again once, 300 ms after a stall, it is right.
5. *One thread for all readers starves them.* Every step of a decoder is a wait; four lanes need four threads.
6. A film can only run on through its cuts when all its clips sound alike; whatever is set at a cut otherwise comes late.

**To finish it.** (a) Find out whether the 50 ms is real: start both outputs in one go and compare `getTimestamp` of both with a
recording from the headphone socket. (b) Dissolves inside the running player. (c) The 20 minutes with edits, heat and memory.
(d) The 8 ms fade at cut seams in `FilePieceSound.begin`, as `JoinFadeProcessor` does it in the export (`SoftJoin.of`).

**Since then (AUD-live2, 2026-12-24).**
- (d) is done: `JoinRamp` is one formula for the export's `JoinFadeProcessor` and the preview's `FilePieceSound`; the length is the
  piece's own (`LaneSpec.frames`), not that of a part the mixer cut it into.
- (c), without edits, is measured (Note 9, queue 1376, volume 0): a 20-minute film in 200 pieces with 369 sound pieces on four lanes,
  15 minutes in one go. Memory 410 to 465 MB in all, the native part level at 125 MB from minute 4; the battery from 31.9 to 39.5 C;
  the film ended in step with the lanes. 13 s of lane sound came too late, of about an hour on the four lanes; 8.8 s of it at five
  places where three or four lanes begin a piece within two seconds, each deep inside one 20-minute MP3. (With 25 cuts made while it
  played, six rounds of 15 s, queue 1375: nothing late.)
- An entry whose app is not in front within five minutes is ended by the queue: open the app before the install (1356, 1372).

## After AUD-live: the sound cards of the sound editor (W1-P014, the owner's picks A4 B4 C1 D2 E1 F3 G1 H2 I1, 2026-12-23; not begun)

player-toolkit owns W1-P014 (picking, seams, words, close-up); files are agreed with it before anything is built. Ours:
- **E1** Clean, Quiet and Bleep on just a stretch: a card shown as a bar under the wave, with a short melt at both ends.
- **G1** Music that steps back by itself and keeps listening, on as soon as music is added.
- **H2** (was H1; the owner changed it the same day) Send just the sound: type first (M4A, MP3, WAV), then loudness (as it is, or
  podcast, measured on the whole mix), then Send. Under each choice one short plain line, what it is good for and about how big
  THIS file will be ("MP3: plays anywhere, about 9 MB"), and the real numbers behind it (192 kbps, -16 LUFS). The last choice is
  remembered. Owner: "you choose the file type and loudness yourself... I like to know what I'm getting. For beginners, we
  could always have a little bit of text to tell them what it is if they need their hand held through."
- **F3** Two voices: even out by itself, and a volume for each named person.

What the mix (AUD-live) must leave room for: a loudness that changes along the film for a whole lane (G1, F3), worked out ahead
from the sounds themselves and read by both the preview and the export. The mix cannot listen to the film's own sound, which has
a player of its own, so a voice in the film can only be followed that way. A card with a beginning and an end (E1) is a step in the
piece's own chain. H2 is the export's business; the preview only needs the same loudness.

Agreed with player-toolkit (12-23): our cards plug in at `sound/StretchCards` (`can`, `add` in the clip's SOURCE ms, one call = one
Undo), registered with `SoundDesk.setCards(...)`; a clip that is cut keeps its cards and each piece shows and plays only its own
part. Its export puts an 8 ms fade at cut seams (`sound/SoftJoin`, `JoinFadeProcessor`): the preview's mix must do the same, from
the same numbers, when both are on joy-creator (ours to wire).
For E1: `AudioFxCard.equals` must take in both ends of the stretch, because `StretchCut.joined` makes two pieces one clip again only
when their cards are equal. H2's Send goes in `SoundDesk`'s row beside Tidy (one `small(row, ...)` line; theirs or ours to add).

## AUD-rec: our own recorders in step (2026-12-23 and 24)

**The fault.** Films from the camera, the screen and both together carried their sound at the time it was *read*, not heard, each
track of a file began at a 0 of its own, and the film writer moved a still screen's pictures by up to 1.5 s. On the Note 9 before:
camera 45 to 60 ms early with up to half the clicks missing (a full encoder lost the block), later files of a split take 1.2 to
1.3 s late, the screen 0.1 to 0.2 s late and wandering.

**How it works now.**
- `HeardClock`: when a sample was heard, from Android's own stamps (`AudioRecord.getTimestamp`); a stamp that jumps is not believed.
- `TakeClock`: the take's one clock and its pauses. `RecordingClock` (screen) is built on it; `stamp()` keeps a pause's pictures out
  before they are drawn.
- `SoundFeed`: one way into the encoder for all three recorders. It cuts a block at the sample a pause begins at, fills a real hole
  with silence (players run over a hole, and all that follows is early), and waits for a full encoder instead of losing sound.
- `TakeZero`: one 0 per file, its first picture; a file that goes on where another ended drops nothing; a second film follows the first.
  Waiting is limited (3 s without a picture, 4 s in all, 16 MB): a take is never lost for it.
- `TakeFile` (screen): sound queues while a new file is opened.
- The camera's microphone stays open in a pause on Android 10 and later; a stopped one loses count of its samples.
- A still screen is drawn again each second, and `media3-fadcam.patch` (FragmentedMp4Writer) keeps every sample's own time and closes no
  piece without a picture for ten seconds: Android 11's reader takes such a piece for the end of the film.
- No length in a file is guessed: when a piece closes, a track whose next sample is not there yet keeps its last one for the next
  piece. Android's own reader adds the lengths up and ignores where a piece says it begins; with a guess in every piece a still
  screen's pictures ended long before its sound (28.8 s of 47). `StillScreenTest` reads a film that way. Two guesses are left: the
  very end of a film, and a piece that the ten-second limit closes while one single sample waits (held back, there would be a piece
  without a picture, which is worse; the still screen is drawn again each second, so it should hardly happen).
- `LiveCutter`: a live picture begins where the film does.

**Measure it.** `RecorderProofActivity` (debug builds) flashes and clicks by the phone's own clock while a recorder films it;
`tools/cloud/emulator/recorder_sync.py measure film log latency` reads the take back. Its extras: pause, split, busy screen, the phone's
own sound, nothing to draw on (`bare`), the old Orientation choice (`turned`). A microphone take needs the volume at 2 of 15.
PC suites: `run-taketimes.sh`, `run-fragmenttimes.sh` (MEDIA3_PATCHED), `run-livepieces.sh`.

**What stays.** A steady 30 to 60 ms late on microphone takes is most likely the phone's own microphone and speaker: with the phone's
sound recorded from inside, the same film is right within 8 ms.

**Films already made** play as they always did. Their pictures' true times can be worked out again exactly (the last picture of each
piece stands in the next piece's start; checked on 16 of 16 flashes in four takes); how late their sound is can not. So: on bringing
one into Studio, offer to put the pictures right on a copy, say what it does, never do it silently, and point to nudging the sound.
Built 12-24: `OldTakeTimes` (a film counts as an old one only if the old writer, given the times worked out, would have written every
number in it) and `OldRecordings`; the note does not mention the sound yet.
- 2026-12-24 AUD-slow closed: Media3 counts a speed from a piece's first frame; `SpeedFromCutEffect` counts it from the cut. `sound_sync_slow`: four pieces 29 to 65 ms early before, none after.
- 2026-12-24 AUD-first closed: `OnTimeAudioEncoder` tells the last run-up packet it drops, `LeadPacket` puts it back in front of the finished file (new index behind everything, the old one freed last in one small write). Found on the way: the silence behind the sound was all stamped with one time, so the last three packets had no length; each has its own now, and `sound_sync` checks that the sound lasts as long as the film.
- 2026-12-24 Awkward sound: FFmpeg's `-ac 1` to float adds the sides at 0.71 each and never holds back, so one side alone loses 3 dB, two alike gain 3, and two that run against each other are gone. `VoiceSides` makes the one voice now, and `LostVoice` gives a near-silent transcript a second try with one side turned over. FFmpeg's `deesser` blows up on anything over full scale (1 dB over in, 36 dB over out): a peak press and a hard cut stand before it, and sound below that comes through as it was. The cache version is `vox2-v3`. `SPEECH=<file> python tools/jvm-harness/run-voicepreview.py VoiceAwkwardTest`; `BAKE=<folder>` cleans every .wav in it to listen to.

## After the restart (12-24, 11:05, the Studio STU worker)

**Done, on joy-creator (0f7c6193eb):** the unlucky ways of repairing old recordings; voice clean-up on awkward sound (suite 441/0, run
51616089707; the same app code compiled as 4abf222e01).

**Owed on the Note 9:** queue entry `1502-stu-awkward-note9` was waiting in `C:\Temp\phone-queue\pending` at 10:52 (its apps are in
`C:\Temp\phone-queue\apk\1502-stu-awkward-note9`, build 4999a3552). Read `results\1502-stu-awkward-note9\result.txt`: OldRecordingTest,
OldRecordingDoorsTest, VoiceAwkwardPhoneTest. The voice fixes have not run on a phone yet: if VoiceAwkwardPhoneTest fails, look at the
guard before the de-esser first (`VoiceCleanChains.OVER_THE_TOP`). Then correct the two STATE rows, and delete the entry's apk folder.

**The sound drawer over other controls (from owed-checks): landed 12-24.**
- Upright: the close-up of the sound makes room (`WordBarRoom`), and the drawer opens no lower than the play bar.
- A phone on its side: every object drawer stands beside the small window (`DrawerPlace.chooseBesideWindow`), between the play row and
  the tools. It is about 200 dp high there, so `DrawerTuck` lets the name line slide away with the scroll; tabs and close stay; MORE shows
  the next rows (it did nothing beside the picture before); folded it is a strip, not an empty box. The film is not made smaller.
- The walks' two failures were not ours. On joy-creator without the change (747595d827) the tablet froze eight times and missed the
  sprite too (51643126298); the phone was clean (51642891822). The freeze is the emulator's display ("dequeueBuffer failed, error = -110").
  The missed double tap was the walk's: it starts a program for every touch step, on a slow tablet 60 ms and more each, so the two
  taps were too far apart. It can send a pair in one go now (`fingers(at_once=True)`).
- Owed: a look on the Note 9 on its side.

**AUD-live2, what is left:** dissolves inside the film's running player; the 50 ms question
needs a cable from the headphone socket.

**The late sounds, cured (2026-12-25).** Making a decoder takes about 25 ms; what took up to 2.4 s was finding the place. An MP3 has no table of
its frames, and Media3 counts them from the start for every reader. `androidx/media3/extractor/mp3/Mp3Places` counts once, in the
background, and fills the index of every reader after that (lanes only; the export and the old way read as before). Same film, same phone:
13.1 s late before (queue 1504), 1.3 s after (1534); 20 minutes, 369 sounds on four lanes (not twenty, as this card said). The rest is up to
about 0.1 s a lane at 13 of 200 picture cuts, where the film itself makes a step.

**Waiting for others:** nothing: VOX-3a, 3d and 3f are closed (Note 9, queues 1402 and 1505). AUD-live2 (2 points) is as its row says.

**Tools and pictures** that were only in a temp folder: the shared notes folder, `studio-worker-tools-20261224` (README there).
