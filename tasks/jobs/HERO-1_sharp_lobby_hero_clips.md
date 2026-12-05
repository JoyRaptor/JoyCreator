# HERO-1: sharp, smooth moving pictures in the lobby's hero cards

**Milestone:** M2  ·  **State:** 🔨  ·  **Owner:** "Hero clips" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 against `c5048bb75`

## Why it matters (for the user)
The lobby's big card is the first thing anyone sees. Today it stretches 256 x 144 frames about four
times at 8 frames a second, so your work looks low-res and grainy (owner, 12-05: not shippable).
It must show your work as sharp and smooth as it really is, without making the lobby or big
projects slow.

## Done when
- [ ] One shared hero clip piece: a short muted looping video at the card's real pixel size, 30 fps,
      hardware H.264, played in the lobby by the hardware decoder (Media3, the player Studio uses),
      muted, looping, paused when the lobby is off screen or covered. The old 5x4 sheet and the still
      stay as fallbacks.
- [ ] VisLab: the clip is the room's own picture over the last few seconds before leaving.
- [ ] TextLab: the clip is rendered by the room's own renderer when the person leaves (never while sliders turn).
- [ ] SpriteLab: the hero plays the real sprite sheet live, native resolution, nearest-neighbour for pixel art, true frame timing.
- [ ] Avatar: a muted clip of the last take or scene, through the same piece.
- [ ] JoyBrush: a full-resolution still of the latest drawing (time-lapse clip: later job, below).
- [ ] Studio, cheapest first: (a) the project's export, muted, jumping between 3-4 one-second moments
      with short crossfades; (b) frames the editor preview already drew while Play ran; (c) a background
      mini-export only when charging or idle; (d) a slow pan/zoom over the still.
- [ ] Failing-first tests: moment picker, fallbacks, file naming.
- [ ] Note 9 before/after: lobby open time, memory, temperature; screenshots in `tasks/screens/hero-1-20261205/`.
- [ ] STATE.md row, ROADMAP row, BOARD claim released.

## Where it stands
2026-12-05: started. Today's code: `vislab/room/HeroMotion`, `textlab/TlLobbyHero` write
`<still base>.5x4.sprite.webp`; `ui/lobby/LobbyHeroMotion` plays it with `SheetDrawable` or drifts over the still.

## Plan (engineering calls, 12-05)
- **File name**: the clip sits beside the still, `<still base>.hero.mp4` (`joyfolder/HeroClipName`, pure Java,
  tested like `SheetName`). The lobby looks for the clip first, then the sheet, then drifts over the still.
- **Size**: the lobby remembers the hero card's real pixel size (`HeroClipSize`); rooms encode at that size
  (even numbers, at most 1280 wide).
- **Encoder**: TextLab's `LookVideo` (MediaCodec H.264 into the encoder's own GL surface) is the app's hardware
  encoder for GL output; VisLab records the same way into a rolling few-second memory buffer (no file until it
  leaves; a keyframe each second so the clip starts clean). Studio's Media3 Transformer exporter is for whole
  projects and is used only by tier (c).
- **Player**: Media3 ExoPlayer on a TextureView laid over the still inside the hero, volume 0, repeat, faded in on
  its first frame; paused by the lobby's existing `syncHeroMotion`.

## What is left
- [ ] Piece 1: names + size + lobby clip player (fallback to sheet / drift).
- [ ] Piece 2: VisLab rolling clip.
- [ ] Piece 3: TextLab clip on leaving.
- [ ] Piece 4: SpriteLab live sheet; JoyBrush full-res still.
- [ ] Piece 5: Studio tier (a) moment picker over the export, (d) pan/zoom.
- [ ] Piece 6: Avatar clip; Studio (b) and (c).
- [ ] Later job (not this card): JoyBrush time-lapse clip of the latest drawing.

## Specs, handoffs and evidence
- Owner-approved plan: the orchestrator's 12-05 brief (this card's "Done when").

## Files and traps
- `ui/lobby/LobbyFragment` (hero part only), `ui/lobby/LobbyHeroMotion`, new `ui/lobby/HeroClip*`,
  `vislab/room/{HeroMotion,LobbyHero}`, `vislab/view/VisTextureView` (one recording hook),
  `textlab/{TlLobbyHero,LookExport}`, `studiokit/.../joyfolder/HeroClipName`.
- Studio, Avatar, motion blur, dialog kit and Select sessions are active: their files are not touched.
