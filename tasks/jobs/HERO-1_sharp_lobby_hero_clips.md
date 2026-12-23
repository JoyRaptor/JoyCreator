# HERO-1: sharp, smooth moving pictures in the lobby's hero cards

**Milestone:** M2  ·  **State:** 🟡  ·  **Owner:** "Hero clips" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 against `c5048bb75`

## Why it matters (for the user)
The lobby's big card is the first thing anyone sees. Today it stretches 256 x 144 frames about four
times at 8 frames a second, so your work looks low-res and grainy (owner, 12-05: not shippable).
It must show your work as sharp and smooth as it really is, without making the lobby or big
projects slow.

## Done when
- [x] One shared hero clip piece: a short muted looping video at the card's real pixel size, 30 fps,
      hardware H.264, played in the lobby by the hardware decoder (Media3, the player Studio uses),
      muted, looping, paused when the lobby is off screen or covered. The old 5x4 sheet and the still
      stay as fallbacks.
- [x] VisLab: the clip is the room's own picture over the last few seconds before leaving.
- [x] TextLab: the clip is rendered by the room's own renderer when the person leaves (never while sliders turn).
- [x] SpriteLab: the hero plays the real sprite sheet live, native resolution, nearest-neighbour for pixel art, true frame timing.
- [x] Avatar: a muted clip of the last take or scene, through the same piece.
- [x] JoyBrush: a full-resolution still of the latest drawing (time-lapse clip: later job, below).
- [~] Studio, cheapest first (a and d built; b and c stay designed fallbacks, a later job): (a) the project's export, muted, jumping between 3-4 one-second moments
      with short crossfades; (b) frames the editor preview already drew while Play ran; (c) a background
      mini-export only when charging or idle; (d) a slow pan/zoom over the still.
- [x] Failing-first tests: moment picker, fallbacks, file naming.
- [x] Note 9 before/after: lobby open time, memory, temperature; screenshots in `tasks/screens/hero-1-20261205/`.
- [x] STATE.md row, ROADMAP row, BOARD claim released.

## Where it stands
2026-12-05 evening, landed on `joy-creator` (branch `claude/hero-clips-ebebb5`):
- Built: the shared clip piece (`ui/lobby/hero/`: `HeroClipPlayer` (Media3 on a TextureView, muted, looping, released
  when the lobby is hidden), `HeroClipRing` (rolling hardware H.264 at the card's size, steady 30 fps, hardware encoder
  only), `HeroStageRecorder` (Avatar: the character drawn once more, plain, only when a clip frame is due; the stage
  window keeps its 4x MSAA), `HeroFiles`, `HeroPick`, `HeroPrefs`, `HeroMoments`, `HeroStudio`, `HeroSprite`,
  `HeroSheetDrawable`); VisLab rolling clip; TextLab clip on leaving; Studio tier (a) moments of the newest export and
  (d) the drift; SpriteLab live sheet (a one-picture sheet shows sharp with the drift); Avatar stage clip, keyed by the
  character's file and following the room's door (audit A); JoyBrush card-size still (framed like the Library's
  thumbnail, L4); Settings > Appearance > Lobby pictures (Sharp / Classic / Still).
- Tests: `run-heroclips.sh` 65 checks, each rule broken on purpose first. Cloud on 151ea369a: Studio harness 154/154,
  jb-android 750/750 (run 47583990600); AvatarCardsTest passes with the hook in (run 47583992134; on the emulator the
  recorder finds no hardware encoder and stays off, which is what fixed the first run's starved export sheet).
- Note 9 BEFORE (12-05 11:14): warm open 138/196/211 ms; PSS 308 MB; TextLab hero 2.6% slow frames, 11 ms median.
- Note 9 AFTER (12-05 18:00, build b8134cdb4): warm open 175/153/149 ms; PSS 295-315 MB, Graphics 56-77 MB; battery
  31-33 C, thermal status 0. Clips play in the lobby for Studio (moments change over), Viz Lab (2.0 MB, 3.4 s,
  1080x750) and TextLab (1.1 MB, 3.0 s, 90 frames); JoyBrush wrote its still on leaving. Avatar clip pulled off the
  phone and decoded on the PC: 1080x750, 101 frames in 3.4 s, character upright and moving, mean brightness 41/255
  with detail (not black). Frame times: Sharp vs Classic the same in alternating runs on one hero (2-9% slow frames,
  10-11 ms median); spells of 78% slow frames came and went in both, with the GPU at its lowest clock (phone state,
  not the clips; the lobby's constant redraw is the known cause). Shots: `tasks/screens/hero-1-20261205/after_*.jpg`.
- 12-05 night (orchestrator's close-out list, branch `claude/hero-clips-ebebb5`): Sprite Lab frame sequences
  (separate pictures) now play live like sheets: laid into one sheet inside one sheet's memory and the GPU's side
  limit (`HeroPick.sequencePlan`, `HeroSprite.sequence`). The idle lobby's constant redraw was found and fixed: Joybot's
  hover moved his button 0.03 px a frame, and because he may draw outside his box (clipChildren off all the way up)
  Android redrew the WHOLE lobby for each move, 60 times a second, while nothing visible moved. His hover and the
  hero's slow drift now take a new place only when they have moved a quarter of a pixel (`JoybotHover`,
  `HeroPick.driftStep`): the same motion on screen, a few drawings a second. Tests: `run-lobbyidle.sh` 8 and
  `run-heroclips.sh` 78 checks, each failing first on the old behaviour (60 drawings a second).
- Note 9 12-05 23:20-23:46 (landed build 8e517d013): idle lobby on the motionless Capture hero, 10 s untouched:
  BEFORE 608 and 609 frames drawn (61 a second), AFTER 54 and 54 (about 5 a second; the few left come on a cold GPU
  so their slow-frame share reads high, which nobody can see). Shots `before_idle_capture.jpg`, `after_idle_capture.jpg`.
  Evening fixes checked: Viz Lab's new clip 1080x750, 80 frames in 4.4 s (18 fps) = the room's own speed on this look
  (its log says 20 fps at 40% scale, and 18-19 fps with Lobby pictures set to Classic, so recording costs it nothing;
  the 30 fps schedule takes every frame the room draws); Sprite Lab's one-picture sheet (Pip) whole, pin-sharp at
  1:1 and drifting; Avatar: opening the card's character and leaving wrote `Topps_3.character.json.hero.mp4` (keyed by
  the file) and the card switched to the room's door ("Topps", Avatar library) and plays it; JoyBrush: a new full-page
  drawing wrote a 1080x2220 still (covers the card at full sharpness; the lobby shows its middle). Not checked: a
  frame-sequence sprite (none on the phone) and a drawing with ink in it (injected strokes leave no ink: no pressure).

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
- [x] Piece 1: names + size + lobby clip player (fallback to sheet / drift).
- [x] Piece 2: VisLab rolling clip.
- [x] Piece 3: TextLab clip on leaving.
- [x] Piece 4: SpriteLab live sheet; JoyBrush full-res still.
- [x] Piece 5: Studio tier (a) moment picker over the export, (d) pan/zoom.
- [x] Piece 6: Avatar clip.
- [ ] Later job (not this card; orchestrator 12-05: they stay designed fallbacks): Studio (b) frames the editor preview drew while Play ran, (c) a background mini-export when charging or idle (the editor and exporter are held by the Studio solid and motion blur sessions).
- [x] Sprite Lab frame sequences (separate pictures) play live like sheets.
- [x] The idle lobby draws only when something visibly moves (Joybot's hover, the hero drift).
- [ ] Later job (not this card): JoyBrush time-lapse clip of the latest drawing.

- [x] LOB-DEMO (owner, 12-23): a room with nothing of the person's own plays its demo clip. The slot is in; the clips are the owner's to cut ([what they should be](../lobby-demos/README.md)). Order in the box: own work, a live example, the clip, today's box. A live example turns it off in `LobbyFragment.showsDemo` (`liveExample`).

## Specs, handoffs and evidence
- Owner-approved plan: the orchestrator's 12-05 brief (this card's "Done when").

## Files and traps
- `ui/lobby/LobbyFragment` (hero part only), `ui/lobby/LobbyHeroMotion`, new `ui/lobby/HeroClip*`,
  `vislab/room/{HeroMotion,LobbyHero}`, `vislab/view/VisTextureView` (one recording hook),
  `textlab/{TlLobbyHero,LookExport}`, `studiokit/.../joyfolder/HeroClipName`.
- Studio, Avatar, motion blur, dialog kit and Select sessions are active: their files are not touched.
