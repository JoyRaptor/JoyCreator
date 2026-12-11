# OIL-KNIFE: a palette knife that handles like a real one, and oil that pulls where strokes cross

**Milestone:** M1 (JoyBrush base brushes)  ·  **State:** 🔨 soft passage, Knife 3 first build, varied hairs, the hair brushes' colour pull and the thick-paint heap (12-05) built; the knife is parked by the owner (11-11: "the app can survive without a perfect palette knife")  ·  **Owner:** Claude Fable 5.2 "atlas solid" session  ·  **Checked:** 2026-12-05

## Why it matters (for the user)
The owner (2026-11-11, on a Note 9 film of four oil brushes crossing, with Bob Ross reference photos): where a stroke
crosses wet paint it leaves hard straight lines "like sticks, no glop with thickness"; real paint would be softer, or if
thick it would be pulled along. The knife is "unwieldy" and "too razor sharp flat": he could not make Bob Ross evergreen
touches (the knife's edge, short broken wavy horizontal marks) or build thick paint and carve into it. Some oil strokes
lack size variance and look "uniform and rake-like". "Our oils look decent."

## Done when
- [ ] A stroke crossing thick wet paint drags that paint along its travel and squeezes it up at its sides; no straight
      hard-edged strip. Owner's eye on the Note 9.
- [ ] A new **Palette knife 3** beside knives 1 and 2 (kept to compare): one tool that lays, breaks, cuts and carves by how
      it is held, per the table below. The owner makes a Bob Ross tree and a snow break with it.
- [ ] Hair brushes: no regular rake; visible size variance with pressure and tilt.
- [ ] Lab and app agree (golden, uniform parity, footprint bounds); all 22 media brushes re-checked against a same-hour
      baseline; STATE.md row.

## Where it stands
Found in code 11-11 (`shaders/media/jb_paste.glsl`, `jb_paste_dab.frag`, `core/media/Paste.kt`): Knife 2 and the Scraper are
a flat rigid plate. Everything above the plate comes off onto it at once (`rPick`), its own paint fills up to it, and the
plate's sides are a one-pixel ramp (`jb_bladeCover`). Nothing moves sideways and nothing is dragged, so a crossing is a
planed strip: the "stick". The plate's outline is fixed (`jb_bladeHalf`: a rounded point widening to one width), tilt only
changes how much edge is in play, pressure only its height. Broken coverage over the canvas tooth already exists
(`jb_bladeReach`, LOAD mode) but the paint on the blade is even along the edge, so marks break evenly, not in clumps.

Research 11-11 (read by a helper agent; mechanisms, not marketing):
- IMPaSTo (Baxter, Wendt, Lin 2004), https://math.vu.nl/~eliens/demo/local/documents/impasto.htm : paint under the tool
  moves at half the tool's speed plus a push away from where the tool presses deepest; that push squeezes ridges out at
  the sides. Transfer is gated by how far the tool sinks into the paint, so a light touch rides on top.
- Stuyck et al. 2017 (iPad, GLES 3.0), https://tuurstuyck.github.io/assets/oilpaint_low_res.pdf : thick paint holds its
  shape (movement under a threshold is stopped); layers shear, they do not mix at once.
- RealBrush (Lu et al. 2013), https://gfx.cs.princeton.edu/pubs/Lu_2013_RPW/Lu_2013_RPW.pdf : at a crossing the old colour
  trails downstream into the new stroke in streaks.
- Corel Painter Thick Paint (help pages): knife "corner tilt" blends the contact from corner to flat; plough strength and
  radius; "clumpiness" = random bristle radius, length and load. ArtRage: a knife carries a set load and, thin, "sticks to
  only the high points of the canvas". An Apple Pencil oil app (Soyatec): travel direction against the blade decides lay
  or scrape; pressure thins the layer, it does not change the knife's size.
- Not used: a pickup map at canvas resolution (Chu et al. 2010 is patented, US 9,030,464; the guard at the top of
  `jb_paste.glsl` already forbids it). Rebelle, Fresco and Verve publish controls, not mechanisms.

## The proposed feel of Palette knife 3 (waits for the owner's yes)
| What the hand does | What the knife does |
|---|---|
| **Tilt** (how flat the pen lies) | Which part touches: upright = the tip's curved corner (a small touch); half way = the straight edge (a line); laid flat = the whole face (a wide slab). This is the size variance. |
| **Lean direction** | Where the edge points, as on Knife 2. |
| **Pressure** | How hard it bears down: light = paint catches only the high spots and breaks (snow, tree touches); firm = fills the weave; hard = digs into wet paint and ploughs it. Pressure does not change the knife's size. |
| **Travel with the edge trailing** (the face pulled over the paint) | Lays and spreads its roll of paint. |
| **Travel with the edge leading** (the edge pushed into the paint) | Scrapes and carves; paint piles up ahead and curls off at the sides. |
| **Travel along the edge** | A thin cut, or a thin line of paint. |
| **The roll of paint** | Lumpy along the edge and running out as it is used, so touches are broken and uneven by themselves. Reloads when the pen lifts. |

## Patents: what the two claims cover (an engineering reading 11-11, NOT legal advice; a patent lawyer before launch)
- **US 9,030,464 (Microsoft, "Simulating painting", to 2031):** every independent claim needs a 2D paint pickup map on the tool
  whose resolution matches the canvas paint map (and a 3D tool model). We have no pickup map. Its "streak map" is not claimed.
- **US 8,462,173 (Adobe, pickup and reservoir model, to 2031):** needs TWO paint stores on the brush (pickup and reservoir)
  and a rule that lays from the pickup store alone once it reaches the flow rate. Our brush cell holds ONE mixed paint and
  lays a continuous blend: keep it so. Never add a "recently picked up" store beside the load, or a switch between stores.
  Its dependent claims describe a bristle-by-position buffer layout like our lanes by depth, which is why the rule matters.
- **Free as published before both:** moving the CANVAS paint under the tool (IMPaSTo 2004), which is what the soft passage does.
- **Not read:** the Adobe siblings US 8,599,213 (wetness, drying, mixing settings) and US 8,654,143 (non-uniform brush loading).
  Read them before touching Covers / Carries or the loading tray.
- Claim PDFs: https://patentimages.storage.googleapis.com/25/15/3e/96a096e8bd187e/US9030464.pdf ,
  https://patentimages.storage.googleapis.com/b2/b9/74/ad2c1ad1741f59/US8462173.pdf

## 2026-11-11: built so far
- **Soft passage** (`PasteBrush.soft`, `u_bladeSoft`): rounded underside, sides fading inward, thick paint ridden down over a
  stretch, wet paint dragged at half the blade's speed. The owner chose strength 1 from a Note 9 film of 0 / 0.6 / 1. It is
  the default on Palette knife 2 and the Scraper; a brush's settings have **Passage: Soft / Hard**. On `joy-creator`
  (6bcc5a9e5), unit tests pass, lab table and golden updated. The lab's own picture of it has not been compared.
- **Palette knife 3** (`PasteBrush.hand`, `rollLump`; `u_bladeLay`, `u_bladeLump`): first build on `joy-creator`, unit tests pass, filmed on the
  Note 9 with new bench strokes (`knifeSpread`, `knifeSnow`, `knifeCarve`, `tree0..9`). Not owner-tried.

- **Hair brushes, the rake look** (`PasteBrush.vary`, `u_hairVary`; on All-round, Oil flat, Oil round, Fan): the hair runs gather
  in a few wide bunches of unequal weight with uneven spacing, and stretches of the stroke smooth out or bite; a flat
  leaned sideways to its travel paints up to half as wide. A brush's settings: **Hairs: Varied / Even**. Note 9 film of six
  matched strokes, Even against Varied, sent to the owner; unit tests pass; on `joy-creator`. Not owner-tried. The flat's
  narrowing was not filmed (the bench strokes lean along their travel).

- **Hair brushes pull wet colour along** (2026-11-13; `PasteBrush.pull`, `jb_paste_dab.frag u_pull`; 0.7 on All-round, Oil
  flat and Oil round): the wet paint under the brush takes on the colour of what lay a little way back along the
  travel, mixed by volume, so a stroke crossing wet paint trails that paint into itself and out the far side instead of
  showing it through a hard-edged strip (the owner's "sticks"). Only colour moves: with thickness moved too, even a
  quarter of the way a step, every stroke lost its ridges and showed the canvas weave. One mixed paint a brush cell and
  canvas-side movement only, as the patent reading below requires. A brush's settings: **Wet paint: Pulled along / Left
  lying**. Judged on the lab's sheets `oilover` and `oildirty` (pictures in
  [evidence/atlas-2to8-20261113](../joybrush/evidence/atlas-2to8-20261113/README.md)); unit tests, golden and uniform
  parity pass. Cost on the Note 9 (profiler off, off against on): Oil flat 3.50 and 3.50 ms a step, Oil round 3.15 and
  3.33, All-round 3.12 and 2.99; Palette knife 1 3.74 and 4.36 in an earlier form, so it stays off there.
  **Not on the Fan blender:** on the Note 9 its fast stroke across wet stripes left a row of bead-like patches and dotted
  lines. In a burst a hop stretches to 12 % of the brush's width (`PasteSpacing.behind`); the fan is 14 mm wide with
  2.5 mm of hair, so each hop pulled its own patch. `PasteBrush.pullNow` is the one rule: no pull on a blade, on the
  trowel, or where the hairs are shorter than 4 mm, and the setting is offered only where it can act. The other three at
  their widest hops stay clean (lab, `?hop=`). Not owner-tried.
- **The media lab draws hair-brush oil strokes again** (2026-11-13): since the 10-31 noise-texture speed change it had
  drawn each as a stub a few mm long (the shader's noise texture was never bound in the lab). `lab/media/js/engine.js`
  now builds the same lattice as the app's `MediaPasteNoise`.

## The owner's rulings on Knife 3 after trying it (2026-11-11 night): these replace the feel table above where they differ
- **Direction of tilt = the direction the knife points.** (As built.)
- **How steep the tilt is = the LENGTH of blade in play.** Not which part touches: no switch from edge to face by tilt.
- **Pressure = how hard it scrapes / scoops paint AND how far it trails other paints**: pressed hard it pushes the colours
  under it FURTHER along.
- **It must be able to leave close to razor-thin lines**, slightly clumpy.
- Brainstorm, not a ruling: the pen's side button (S Pen, Wacom) held to switch between laying paint and scraping it, or to
  load a new colour pair.
- **Needed: a live hover preview of the brush**: a very thin outline of the most it could cover, shown while the pen
  hovers, so he sees the angle he is about to put paint down at ("sometimes it's not quite right"). All brushes, knife first.

- **Hover outline** (`HoverOutlineView`, `JbCanvasView.onPenHover`; built 11-11 night, on `joy-creator`): under a hovering pen,
  a thin outline of what this hold would put down and, fainter, the most the tool covers: a blade along the pen's lean
  at the length this tilt gives, a hair brush or trowel the same way, any other brush a circle of its size. Compiles and
  is installed; **never seen working**: the bench cannot hover a pen, so the lean's direction on screen is unchecked.

## What is left
- [~] 1. Crossings. Blades: the soft passage (11-11). Hair brushes: the colour pull (11-13). Thick paint squeezed up at the
      flanks and heaped ahead (ledger E2): landed 12-05 (below). Still open: Palette knife 1 (ledger E1).
- [x] 2. (built 11-11, be4cdee6d; owner has not tried it) Palette knife 3: outline with a straight edge, a facet and a curved tip; contact from tilt; pressure as bearing;
      lay or scrape by travel against the blade's normal; a lumpy, depleting roll. Bench strokes with tilt and lean.
- [x] 3. (built 11-11, 41926d158: uneven bunches, Hairs Varied / Even; owner look owed) Hair brushes: per-run variance in length, load and width that drifts along the stroke (clumps), instead of a
      fixed streak profile; width from how many hairs touch.
- [~] 4. Lab port: `paste.js`, `engine.js`, golden and `MediaUniformsParityTest` carry soft, vary, pull and the knife's hand
      terms (11-13). `oils.js` (the lab's free-painting page) and `PasteFootprint` bounds not re-checked.
- [x] 5. (12-11, OIL-d) Note 9 films of each, off then on in one install (queues 298-299): `tasks/screens/oil-films-20261211/`
      (soft, pull, heap, vary: film + end still each); STATE row; help `joybrush_oil`. Against his reference photos and his
      own try: the owner's (POINTS OIL-a), the photos being his media and not in git. Palette knife 3 not filmed (parked).

## Thick paint heaped (ledger E2), landed 12-05
- Hair brushes long enough to pull (`PasteBrush.heapNow`) push paint standing above their underside: a share goes ahead
  (left as a heap where the stroke stops), near the sides a share is squeezed outward into a ridge. Thin paint and bare
  canvas untouched. Setting Thick paint: Heaped up (default) / Picked up flat (exactly as before).
- Cost control: the heap is drawn on 1 step in `PasteHeap.EVERY` = 5 (sooner past 2 mm of slide, every step while the pen
  lifts) by a JB_PASTE_HEAP build of `jb_paste_dab.frag`, compounding the steps it stands for; every other step is main's
  program over main's box. The heap step's atlas reach is its own pushes, not a fixed 97 px.
- Note 9 (agent, 12-05, work a stroke vs same-hour main `a0f50900c`): All-round +12 %, Filbert +9 %, Impasto flat +11 %,
  Oil flat +16 %, Oil liner +7 %, Oil round +4 %, Fan blender level; knives too noisy to call. The heap's own passes are
  about level (clean-canvas strokes -4 to +6 %; heap every step costs the same as 1 in 5): the rest is the extra, thicker
  paint later strokes cross. The first build (heap every step) was 20-55 % slower a frame. Owner chose to land it on (12-05).
- Lab: `oil_heap_check.js` passes Oil round, Filbert, Oil flat, All-round; **Impasto flat misses "heaped ahead"** (1.09,
  bar 1.15; it did on the first build too). Owner look owed.
- **12-10 (OIL-b, JB paint engine session): Impasto flat heaps ahead.** Cause: the heap moves only paint standing above the
  brush's underside, and at a 1.3 mm coat Impasto flat's underside rode above the wet paint it crossed. Its coat is now 1.1 mm
  (the smallest that passes; 1.3 scored 1.09, 1.1 scores 1.27 against the 1.15 bar, flanks 1.59). More scrape alone did not
  help (1.10); less cover made it worse. The lab pictures at 1.3 and 1.1 look all but the same
  (`tasks/screens/oilb-20261210/`). The check now keeps the heap off in its baseline when given a `pb` override (before,
  both sheets had the heap on and every override read 1.00). Phone: queue 111, every media brush once. Owner look owed (OIL-a).
- **12-09 window check on the Note 9 (OIL-c, JB paint engine session), today's main 5f9f17533, cloud build:** every media
  brush (33: pencils, oils, knives, watercolours) one scribble + fast curve with the heap on as shipped: 66 strokes, 0
  refused, no failed frame. Then the 10 paste brushes heap off / on / off / on in the same APK and hour (`jb_paste_heap 0`):
  all 80 strokes clean; work a stroke (busy mean x frames, median of 2) 46.9 s off against 47.8 s on in all (+2 %), single
  brushes swinging both ways (Impasto flat -37 %, Filbert +22 %, the knives, which never heap, +-50 %): run noise, no
  regression. Phone 30.3 to 33.1 C, CPU up to 60 C, no throttling seen. Not checkable by an agent: the pen hover outline
  (adb cannot hover a pen). Logs: `C:\Temp\phone-queue\results\55-jbengine-oil-heap-window\` (outside git).
- Bench notes and logs: the orchestrator's shared notes `oil-heap-gated-20261205.md`.

## Specs, handoffs and evidence
- The owner's words: this card. His reference photos are his media and are not in git.
- Note 9 film he judged: runs `oil100`, `oil31` (session scratch; the judged frame was sent to him).
- Earlier knife rulings: [MEDIA-SPEED](MEDIA-SPEED_large_brushes.md) (turns, blade easing); the Knife v3 notes in `Paste.kt`.

## Files and traps
- `joybrush/shaders/media/jb_paste.glsl`, `jb_paste_dab.frag`, `jb_paste_brush.frag`; `core/media/Paste.kt`, `PasteFootprint.kt`
  (its bounds quote shader lines: a wider footprint must widen them or strokes clip in squares); `androidkit/.../MediaUniforms.kt`.
- The lab mirrors all of it and tests compare number for number: port in the same change, or gate new terms at 0.
- Patent guards at the top of `jb_paste.glsl` (one paint per brush cell, a coarse brush grid, no pickup-first rule): keep them.
- The JoyBrush Lead and Codex hold other oil items (Covers / Carries): say so on the BOARD before changing shared shaders.

## 2026-12-10 OIL-e receipts (Covers / Carries / Leans), Note 9 queue 113
- Same APK (7254fae4e) and hour; scribble, each switch off then on (Impasto flat `jb_paste_cover`, Oil round `jb_paste_carry`, Filbert `jb_paste_force`). All six runs PASS: 1 stroke, nothing refused, no failed frame. Pictures: [covers](../screens/oil-receipts-20261210/covers-off-vs-on.jpg), [carries](../screens/oil-receipts-20261210/carries-off-vs-on.jpg), [leans](../screens/oil-receipts-20261210/leans-off-vs-on.jpg).
- Not accepted yet: on the Note 9 "covers off" shows only a short piece of the stroke (the Fold's queue 112 drew the whole Z with the same setting before it rebooted), and the bench drew on a page that already had strokes and 4-way symmetry on. The bench clears before every stroke, so the extra strokes are mirrored copies: the phone had 4-way symmetry on. Re-run with `jb_symmetry 0` (queue 117) before OIL-e comes off POINTS. Carries and leans differ only subtly; their looks are the owner's.
- The Fold rebooted mid-run in queue 112 (04:23); the Note 9 ran the same script cleanly.

## 2026-12-10 OIL-e accepted: clean receipts, Note 9 queue 117
- Same three pairs with `jb_symmetry 0` (APK 33ddbc223): all six PASS, and both sides now draw the whole stroke. Covers on lays
  denser, blockier paint; Leans on fills the gaps between bristle streaks; Carries on differs least (a few light streaks change).
  Pictures replaced in `tasks/screens/oil-receipts-20261210/`. Queue 113's short "covers off" stroke was the phone's 4-way symmetry.
  The looks stay the owner's (OIL-a).
