# VOX-3: every clean-up is a card you can hear before you apply it

**Milestone:** M2  ·  **State:** ⬜  ·  **Owner:** open (asked of the Studio STU worker, 12-21)  ·  **Checked:** 2026-12-21 against `c4532cadb`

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
