# VOX-3: every clean-up is a card you can hear before you apply it

**Milestone:** M2  ·  **State:** ⬜  ·  **Owner:** open (asked of the Studio STU worker, 12-21)  ·  **Checked:** 2026-12-21 against `c4532cadb`

## Why it matters (for the user)
A noise removal on a long recording takes many minutes. The owner tapped it on a 54-minute screen recording (12-21),
waited 15 minutes, and got a short toast. He wants to hear what a clean-up does to his own sound in a few seconds,
switch before and after, and only then run the whole clip, with the card showing its own progress.

## Done when
- [ ] **VOX-3a cards:** every effect on a clip is a card in its effect stack, with its own icon and its own progress
      while it bakes (placeholder icons now; final art from the Fable art session, list below).
- [ ] **VOX-3b preview:** tapping an effect chip renders about 5 s from the playhead and loops it, with a "Rendering a
      preview" note. A before/after toggle works at any moment. Moving the playhead renders a fresh 5 s there.
      Cancel throws the preview away. Apply runs the whole clip in the background on the card.
- [ ] **VOX-3c waveform:** the tape's colourful 4-band waveform, one waveform labelled "Before noise removal" /
      "After noise removal" that switches with the sound. Never a greyed second one. If two-up reads better on the
      Note 9, it becomes a setting (unsure calls become settings).
- [ ] **VOX-3d time:** before Apply on a long clip, say how long the full run will take, from the preview's own speed.
- [ ] **VOX-3e Do it all:** the do-everything chain gets the same preview.
- [ ] Dialog kit and design language followed (glass card, greys fade and colour guides, hover labels on every button).
- [ ] STATE.md row updated (voice clean-up entry), phone-queue look on the Note 9, owner try.

## Where it stands
Nothing built yet. The failure that started this (VOX-1f) is fixed first: a clip whose sound track ends before its
picture failed every time after the full run. See the VOX-1 card.

## What is left
- [ ] VOX-3a, 3b + 3c together (the preview needs the card to live on), then 3d, then 3e.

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
