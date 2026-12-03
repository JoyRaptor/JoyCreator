# Job 17: sprites and GIFs on VisLab effect and particle cards (owner, 12-02)

**His words:** "have them in VisLab for effects that can be on effect cards or particle cards. So you could do one particle effect
and then have that go on a card to a particle emitter."

**Depends on:** job 15 (a GIF becomes an ordinary sprite-sheet asset). Use the sprite-sheet asset, not GIF specifics.

**Build:**
1. A VisLab particle emitter card can use a sprite sheet (or an imported GIF, which is one) as its particle. Each particle plays the
   sprite's frames (loop, ping-pong or random start frame, its frame rate, an option to tie playback to the particle's life), along
   with the emitter's existing size, spin, fade and colour controls. Find the particle and emitter cards in `app/src/main/java/com/fadcam/vislab/`.
2. **The other direction:** a particle or effect made in VisLab can be saved as a sprite-sheet asset, by rendering N frames of the loop.
   So it can be used on another emitter card, in Studio, or exported as a GIF.
3. Keep VisLab's lab model: browsable, tweakable parts with a tiny preview beside every part. Follow the house look and hover labels.
4. Pure logic gets host tests (frame selection per particle age, loop modes, render-to-sheet frame timing). Show they fail first.

Watch the Note 9 GPU budget: one texture atlas per sprite, and no per-particle texture switches. **Phone check owed:** an emitter with a
GIF particle; a particle saved as a sheet and used on a second emitter.
