# NORTH-1: Northern Lights that looks like the real thing

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** northern-lights (side session, the owner's own request)  ·  **Checked:** 2027-01-02 on joy-creator

## Why it matters (for the user)
The owner, 01-02: the Northern Lights musicscape needs "the majesty or subtlety of the plasma that would illuminate the sky
in real life", mountains that "look like real mountains and hills rolling in the background, as if you were driving on an
isolated northern highway at night", glow, twinkling stars, "everything going to music and being formed from the music",
and still many knobs to customise.

## Done when
- [x] The look is rebuilt from four new parts, each usable in any look: Night sky, Northern lights, Snow mountains, Spruce trees (about 70 knobs, all with music links).
- [x] The song makes the land: quiet stretches are plains, loud ones mountains; each tree is as tall as the song was loud when it came into view. Land in view never changes shape.
- [x] The old look stays, as "Northern Lights Classic", under its old id, so films made with it do not change. Aurora, Aurora curtains, Stars, Mountains and the look Aurora Parts are untouched.
- [x] The land is the same played or scrubbed to, on Android (emulator: `NorthernLightsTest`; the export draws by the same route). What sways with the sound differs a little after a scrub: VIS-jumplevels.
- [ ] Seen on the Note 9, with its frame rate and temperature.
- [x] STATE.md row.

## Where it stands
Before and after pictures: `tasks/screens/north1-northern-lights-20270102/` (drawn on the PC by the app's own shaders).
Cost on the PC (Iris Xe, 1280x720): 6.2 ms a frame; Sound City 4.9, Aurora Parts 4.5, the old look 2.4, Storm Core 13.2.

## How it works
- **Maps.** A part can list small pictures it draws for itself before each frame (`types.json` `"maps"`; `VisMap`,
  `VisRenderer.drawMaps`, the web engine's `_maps`): the land from above, where the curtains stand. Half floats, the layer's own
  knobs, nothing kept between frames. Built-in parts only; a pack still brings one shader.
- **Land.** `vislab/audio/Land`: bass, mids, highs and loudness of each half second of the last 512 s, with seven smoother
  copies, all looking backwards only. Shaders read it with `land(age, over)` in `common.glsl`. Live it is fed as the sound is
  heard; in Studio it is looked up from the whole song (`HitCounts.land`), so preview, seek and film agree.
- **Two hosts.** `tools/vislab-web/vislab-engine.js` and `VisRenderer` stay in step; `run-land.sh` compares them number for number.

## What is left
- [ ] Note 9: look and speed, when it is plugged in (`LookKnobAvatarBenchActivity -e look northern-drive`, and the room).
- [ ] The owner's look.

## Found on the way
- Two music looks in one Studio film: the one made last lent its clock and sound to the others (`VisRenderer.uploadAudio`
  claimed the shared uniform slot only once). Fixed; `LooksInTurnsTest` holds it.
- After a scrub every look hears mids and highs too quietly for a while: VIS-jumplevels in POINTS.md, open.

## Files and traps
- `zOf()` stands in all four `range*.frag` and must stay the same in each; `borealis_map.frag`'s `/32.0` is `borealis.frag`'s `STEPS`.
- Ridges running away from us go comb-toothed if a crest gets narrower than the map's row spacing (`blunt` in `range_map.frag`).
  None as made; with Mountain height and Peaks both near their top, fine teeth can still be seen up close.
- `tools/vislab-web/render.mjs` draws any look on the PC to pictures or a film with sound.
