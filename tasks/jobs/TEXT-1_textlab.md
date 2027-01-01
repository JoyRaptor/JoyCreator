# TEXT-1: TitleScreen (code name TextLab): title text that looks like a film poster

> **Named 12-18:** the owner's launch song calls this wing **TitleScreen**; the rename is job [NAME-1](NAME-1_musicscape_titlescreen.md).

**Milestone:** M1  ·  **State:** 🔨 the room, lobby door, Joybot, Studio round trip and Library actions built 11-12 night (agent-checked); left: the owner's verdicts and tries, speed, packs beyond looks, other wings; see [TEXTLAB_ROADMAP](../TEXTLAB_ROADMAP.md)  ·  **Owner:** looks: Claude Fable 5.2 "TextLab"; phone / Studio: Claude Opus 5.5  ·  **Checked:** 2026-11-12 night

## Why it matters (for the user)
Studio's text box is fine for slides. TextLab is the step beyond it, the way VisLab went beyond the
first visualiser: words made of chrome, gold, steel, neon and fire, lit like a film title, moving
without the user thinking about it. A look made here appears as a one-tap style on any text in
Studio, VisLab and JoyBrush ("each room is a fountain that waters the others"). Stills for
illustration and moving titles for video.

**The owner's bar (2026-11-11, binding):** a handful of looks that would sit on a Hollywood
poster, not a shelf of presets nobody uses. Glow never covers weak work. See
`tasks/lessons.md` (2026-11-11 TextLab).

## Done when
- [ ] The owner says the hero looks are poster-grade (he judges on his own screen, not from my captures).
- [ ] The same looks draw in the app on the Note 9 from the same shader files (preview = export).
- [ ] Studio: select a text, pick a look from a carousel; the words stay typed and editable; "Open in TextLab".
- [ ] TextLab room on the phone: every knob in `parts.json`, save a look to Supplies, phone tilt moves the light.
- [ ] VisLab and JoyBrush read the same look shelf; the emitter (particles off any shape) is offered to VisLab.
- [ ] Hand-drawn ink (a JoyBrush drawing) can be the "letter".
- [ ] STATE.md rows move from pilot to built to LIVE; Joybot help topics.

## Where it stands (2026-11-11)
Built on the computer, as VisLab was, with the shader files written ONCE in the app's assets:

- **Shared files (what the phone will run):** `app/src/main/assets/textlab/`
  - `shaders/` (GLSL ES 3.00, assembled by the VisLab contract: version + precision + defines + `common.glsl` + body)
  - `parts.json`: every knob (name, uniform, range, plain label, slot). Panels are built from it.
  - `looks/*.text.json`: a look = font + knobs + a material sphere recipe + particles + how letters arrive.
    `looks/index.json` lists **looks** (finished) and **drafts** (kept, unfinished, never shown to a user).
- **Look book (the pilot):** `tools/textlab-web/` (`node tools/textlab-web/serve.mjs`, then
  `http://127.0.0.1:8791/tools/textlab-web/`). Address-bar switches are listed at the top of `tl-app.js`
  (`?sheet=2` shows every look; `&drafts=1` adds the drafts; `&bench=1` times every look).
- **How a look is drawn** (one fixed row of passes, `tl-engine.js` top comment):
  letters become distance pictures (once each) → composed into the FIELD (nearest letter wins, so
  letters can move on their own) → optional melt/wobble → optional fire ticks → the lit letters
  (`shade.frag`: bevel, raised frame, sides by a ray walked through the field, material sphere,
  cast shadow, wear) → flame → particles → bloom → film curve, wet floor, lens streak, grain → edge smoothing.
- **Five hero looks:** Dark Steel, Chrome '84, Gold Crown, Neon Sign, Blaze. Nine drafts kept
  (liquid chrome, steel plate, spirit flame, magma, water, ice, retro pop, candy, toon fire).
- **Proof:** seen by me in the look book at true pixels. All five compile and run on the **Note 9's
  own GPU** (Adreno 630) through the phone's Chrome, nothing installed: 11 to 35 ms a frame at
  1280 px wide including the look book's painted stage (`tools/textlab-web/note9-bench-20261111.json`);
  battery 25.1 °C before and after. **Not proven:** anything in the app; a long run's heat; the
  owner has not yet judged the rebuilt looks.
- **Owner, 11-11 evening:** Dark Steel "is looking good". Blaze "on the right track but still not quite there, keep
  iterating". Neon must be a real object, not a glow (see lessons): rebuilt that evening as a thick round glass rod with
  uneven drifting gas, a window-light, tie wires and a patchy strike (`shade.frag` TUBE; knobs `gas*`, `tie*`), and the
  fire now carries each streamline's own brightness up the flame (fibres; `fire_step.frag` channels b and a).
  Note 9 after that: neon 12 ms, blaze 32 ms a frame. Still owed on neon: electrode ends and blacked-out joins, real
  single-tube letter shapes (a monoline neon face); on fire: taller, wispier tongues.
- **Owner, 11-11 later:** the first real-neon pass was too thick. Rebuilt from his BAR photo: `neon-bar` (one thin tube
  writes each letter, a window at night), then the same tube in `neon-sign` (brick, two gases) and `neon-outline` (a
  big sign: the tube runs round heavy letters). New: `tubeHand` (blown glass wavers in width), stage 8 (night window).
  Seven looks in the list now. Note 9: the three neons 11 to 13 ms a frame.
- **Owner's neon rule, 11-11 night (with sketches of B and R):** one tube never joins another; a letter is as few
  tubes as still read; a tube stops short, doubles back (a loop, sometimes painted black) or crosses; every tube has two
  ends that go back to the case. Built: `app/src/main/assets/textlab/tubefont.json` (A-Z, 0-9, a few marks, as centre
  lines), `tools/textlab-web/tl-tubes.js` (path to a round rod, painted ends), `glyph.frag` (the later tube passes in
  front at a crossing), font family `"tube"` in a look. Neon Bar and Neon Sign use it. Owed: his verdict letter by letter
  (the shapes are my first drawing), painted double-backs, supply wires, a pen stroke as a tube, the Kotlin twin.
- **Owner, 11-11 late (with a marked-up Blaze):** (1) fire must also pool UNDER an edge and wrap round it before it
  climbs: built as `fireUnder` / `firePool` (`fire_step.frag`: the shape blocks the rising flame, a pool hangs below
  edges that face down, heat creeps sideways to the corner); off by default so the old fire stays selectable, on for
  Blaze. (2) A neon end is ROUND from the front (the tube turns away before the black tape): ends are now lit round
  elbows with a small dark spot (`tl-tubes.js`). Neither re-timed on the Note 9 yet.
- **Owner, 11-11 last:** Blaze "much closer, keep going"; the bottom must be softer (fire is a plasma): the pool now
  thins away downward with no edge of its own, trapped flame spreads, and carving and rims only come in as flame
  climbs. Neon ends show NO dark spot straight on (the tape is behind the turn): ends are plain round lit elbows.
- **Owner, "softer still":** new knob `fireSoft` (young flame is drawn as an edgeless glow that fades with its heat;
  off by default, on for Blaze), deeper and fainter pool, more spreading of trapped flame, cooler letter rim.
- **Owner, 11-12:** Blaze: "let's go somewhere in the middle of these two ... and then let's ship": set midway
  (`fireSoft` 0.5, `firePool` 0.072, spread 0.57) and locked. Neon Outline had no breaks: every loop of an outline tube
  now has one, with two round ends (`tl-glyphs.js` `withBreaks`, `glyph.frag` uTubePiece 2, `shade.frag`).
  **Second wave of seven (his order):** Liquid Chrome, Crystal Ice, Carved Stone, Diamond, Retro Pop, Hologram (new
  `HOLO` variant), Phantom (letters of mist: the fire with `fireSteady` and the letters hidden). Fourteen looks in the
  list. Note 9, all fourteen, 6 to 40 ms a frame at 1280 wide (Diamond 40, Crystal Ice 35 are the slow ones), 22.8 C.
  His verdict on the seven is owed; I judged them from one or two frames each, less closely than the first wave.
- **Owner, 11-12 later:** of the second wave, Carved Stone, Crystal Ice and Phantom were "completely unconvincing"
  (in that order). Rebuilt from the real things: stone = broken edges (static wobble), rock relief (`detailKind` 9) with
  darker hollows (`detailShade`) and patchy colour (`mottle`); ice = milky middle, fractures, frost, snow on top
  (`ice*` knobs, REFRACT); Phantom = a faint ghost letter (HOLO, no scan lines) with slow sideways mist. Note 9: stone
  29 ms, ice 45 ms (too slow, to trim), Phantom 9 ms. Owed: his verdict; then "take the others to the next level"
  (Liquid Chrome, Diamond, Retro Pop, Hologram), not started.
- **Owner, 11-12 night:** ice "actually looks a little bit worse" (with four reference photos): it must be crystalline
  and jagged, clear in places with deep fissures, frosty in others, chips in the outline that lead to cracks, bubbly low
  and inside, clearer outward and upward. Rebuilt: `chip`/`chipSize` (angular cells bitten out of the outline in
  `soften.frag`), each crystal bends light on its own slant, fissures along the same cell walls and only where the
  block has split, milk and bubbles low and deep, frosted patches. Still short of his photos (too even, too grey).
  Phantom "coming along, push further" (two smoke-letter photos): parts fade in and out of existence (`presence`,
  in `common.glsl`, used by the ghost letter and the mist's feed), the letters waver (animated wobble), denser curling
  mist. Neither re-timed on the Note 9.
- **Owner, 11-13:** ice "much, much better, especially with the parameters that are available"; he tuned it on his
  phone (chip 0.011, crystals 6.285, bevel 0.014 wide, 0.128 high, scooped -0.65) and those ARE the look now. His ask:
  one more push of new parameters. Added: `grow` (shards stand proud), `iceVeil`, `iceBacklight`, `icePrism` (sparks
  that move with tilt), `iceWet`, and cold vapour sinking off the letters (the fire with a negative rise).
- **Owner, 11-13 later:** ice accepted ("Yes, lift the others"). Lifted: Diamond = brilliant-cut stones (`detailKind` 10:
  a table and eight facets per stone); Hologram = colour split, ghost copy, projector beam from the floor line, static,
  and it uses `presence`; Liquid Chrome = slow flow and beads of metal off the edges; Retro Pop = uneven ink, rough
  edges, harder shadow. His verdict on these four is owed.
- **Owner, 11-13 evening:** Diamond "is ready to ship. It's great" (still 46 ms a frame on the Note 9: trim before the
  app). Hologram: a very soft lens colour fringe toward the screen's edges (`lensFringe`). Retro Pop: the printer's
  version (plates out of register, `printFringe`), and the white line in his HOT reference is its own element hovering
  over the letter, not an inner stroke (`hoverX` / `hoverY`). He wants to explore flat print styling further. He asked
  what I would do to the STONE of Carved Stone (the shadow already works): answered in chat, his pick owed.
- **Owner, 11-14:** Retro Pop "is perfect". Carved Stone: build all five of my ideas: done as the `STONE` variant
  (`stone*` knobs: chisel marks, fresh pale chips, veins and strata, mineral grain, dust on ledges, moss in hollows).
  He asked whether people can bring their own fonts: the engine takes any shape, so yes in principle; the look book now
  has a "Your font" file button (pilot only). In the app this should reuse Studio's font keys (`file:` fonts), not built.
- **Fonts (owner's yes, 11-14):** five open-licence faces bundled in `app/src/main/assets/textlab/fonts/` with their
  OFL texts and a README (Pacifico, Bebas Neue, Cinzel, Racing Sans One, Orbitron; about 700 KB). Look book: a font
  picker and a "Your font" file button. Set as the look's own face on Liquid Chrome (Pacifico), Carved Stone (Cinzel)
  and Hologram (Orbitron); the looks he has already approved keep Archivo. The app must load these from assets and
  mirror the keys in `TL.FONTS`.
- **Third wave (real date 2026-11-11; the 11-12 to 11-14 labels above are steps of one long session, not days).**
  The owner asked for seven more TYPES of look, each bringing a new PIECE people can build with (his example: fur),
  an opinion on which fourteen would add the most, and slider groups that fold away. Mid-way he asked whether an
  upright phone would do better with tabs for the families of controls. Built:
  | Piece (new) | Where | Look that shows it | Note 9, 1280 wide |
  |---|---|---|---|
  | Drips: threads with a bead that lengthen, let go and fall; a true shape, so they take the whole finish | `soften.frag` `dripOf`, `uDrip` (`drip*` knobs, slot Shape); engine does shape first, then rounding | Slime | 28 ms |
  | Fur: every strand drawn (18 slices tip to root), tufts combed their own way, ragged overhanging edge | `shade.frag` `FUR`, `uFur`, `furTip` | Shag | 22 ms |
  | Lamp board: the word is rows of glass bulbs in sockets on a framed sign; round or square; a chase | `shade.frag` `CELLS`, `uCells`, `uBoard` | Marquee | 5 ms |
  | Vessel: glass letters part full; level leans with tilt, waves, rising bubbles, a head of froth | `shade.frag` `REFRACT` + `uTank` (`tank*`, slot Glass) | Fizz | 38 ms (slow) |
  | Lightning: bolts that leap off the outline, jag, fork and re-strike (particle shape 5, so ANY shape can throw them: VisLab's emitter gains it), plus a quiet crawl on the metal | `particle.vert/frag` kind 5; `shade.frag` `ARCS`, `uArc` | Voltage (Dark Steel's material) | 35 ms |
  | Cut paper: stacked sheets, each cut by hand, lit and shaded cut edges, a shadow on the sheet beneath | `shade.frag` `PAPER`, `uPaper` | Paper Cut | 11 ms |
  | Burning away: char, a hair of live ember, nothing behind it (no ghost shadow); `burnGone` is an exit animation | `shade.frag` `BURN`, `burnAt`, `uBurn` | Ember Fade | 15 ms |
  Slider families: a row of tabs over the sliders (All + each family; a dot marks the families the look uses). A family
  shows only its own sliders; All keeps the scroll-through view with every group folding away, remembered per device.
  An upright phone starts on a family (the look's own special one). The phone room should copy this.
  Checked: each of the seven looked at up close on the computer, most at one or two moments only (the motion of drips,
  burn, chase and bolts was not watched as a moving picture); all 21 looks still draw; no shader errors on the Note 9's
  GPU; battery stayed 23 C in short runs. Not checked: a long heat run; the owner's verdict on any of the seven.
  Proposed next seven (my pick, his yes owed): vines and leaves that grow along the letter; real water with splashes;
  stitched thread / embroidery; a foil balloon; sand or powder that blows away; a letter made of many small things
  (sequins, coins, sprinkles); ink that bleeds into wet paper.
- **Fourth wave (2026-11-11, the owner's "Yes, next seven").** Seven more pieces, the ones proposed above:
  | Piece (new) | Where | Look that shows it | Note 9, 1280 wide |
  |---|---|---|---|
  | The FRONT: a ragged line that crosses the words; letters and particles share it, so a particle can be born exactly as it passes (`front` particle knob; its drift becomes the wind) | `common.glsl` `uFront` `frontAt`; `particle.vert` `uPFront`; slot Front | Ember Fade moved onto it (sparks now rise from the burning edge only) | 16.4 ms |
  | Vines: stems along the outline, turns wound round each stroke, tendrils; leaves and blossoms are rooted particles (kinds 6 and 7) that open after the front passes, each with its own shadow | `shade.frag` `VINE`; `particle.vert/frag` | Overgrown (Carved Stone's material; grows from the ground up, once) | 35.9 ms |
  | Splashes: drops thrown off the tops, a follower behind each, falling back and merging (true shapes, like the drips) | `soften.frag` `splashOf`, `uSplash` | Water (the draft rebuilt; out of drafts) | 39 ms |
  | Satin stitch: threads straight across each stroke, mitred at corners, twisted, padded, ragged ends; a cloth stage (9) | `shade.frag` `STITCH`; `backdrop.frag` | Stitched | 14.9 ms |
  | Foil balloon: flat weld seam, sharp crinkles that run in from it (along rays from the seam), slow dents | `shade.frag` `BALLOON` | Foil Balloon | 25.4 ms |
  | Sand: every grain its own speck and tilt, glassy grains that flash with tilt, a crumbling edge, loose grains round the foot; blown off grain by grain at the front | `shade.frag` `SAND` | Dust | 19.4 ms |
  | Made of small things: sequins, beads, sprinkles or coins (one knob), overlapping like roof tiles, each with its own tilt, colour and shade on the next | `shade.frag` `BITS` | Sequins | 32.7 ms |
  | Ink on wet paper: bleeds outward along rays from the brush mark, tide line, lighter dye beyond, backruns; takes light from whatever is behind it (multiplies a video) | `shade.frag` `INK` | Ink Bleed (letters arrive one by one) | 7.7 ms |
  Checked: every one looked at up close on the computer AND at several moments (vines growing, sand leaving, ink
  spreading, splashes mid-leap); all 28 looks draw with no shader errors on the computer and none on the Note 9's GPU.
  Battery went 28.2 to 28.8 C over about twenty-five short timing runs (it began warmer than last time). Not checked: the look book's tabs with the seven new families on a real phone screen; a long heat run; the
  owner's verdict on any of the fourteen. Known weak spots: leaves are drawn (illustration, not photograph); sequins make
  a coarse letter at small sizes; Water's top half reads a little like glass because it mirrors a pale sky.
  Speed work this wave: Overgrown first timed 69 ms (its stone base, not the vine: the vine and its leaves cost about
  5 ms); it now uses the stone without the rock relief, veins, dust or moss (all hidden under leaves) and each stone
  feature is skipped when its slider is zero. Drips and splashes find their edge by a fixed 7-look walk (Slime 28 to
  25 ms, Water 53 to 39). Still over the 33 ms line: Water 39, Overgrown 36 (with Diamond 46, Fizz 38, Voltage 35,
  Carved Stone 36 from before). The look book on an upright phone now shows the looks as one row to swipe.
- **Owner, 2026-11-12 (after wave four).** Water "looks excellent, especially with these settings" (his sliders:
  thickness 0.012, melt 0.019, wobble 0.047, wobble size 9.287, wobble speed 2.085, chips 0.009: now the look), but
  "the drip particle emitters don't look as good as the rest of the text". Dust: he likes the idea, "pretty
  unconvincing": the dust "blows away in round clusters" and the puffs do not seem to come from the grains
  dissolving off the word. The painted backdrops (sea, bricks) do not convince him, and matter little: there will be
  video, a visualiser or a picture behind; he wants transparent as an option. He asked how a look's shimmer and
  its dissolves should be set for export, how this wires to VisLab, and what a next seven would be. Done:
  - **Water**: the bubble sprites are gone; every drop is a true shape of the same water (two more followers behind
    each leaping drop, `splashOf`).
  - **Dust** rebuilt: no soft round sprites; the front can be combed into wandering tongues by the wind
    (`frontComb`); the letter thins over a wider band that starts just ahead of the line; and THE STREAM
    (`uSandB`, `sandWind` / `sandStream` / `sandLift` / `sandEddies`): the grains that have left are still drawn,
    carried downwind. A point ahead of the line is reached only by grains from one place upwind, so it costs one
    look per pixel and is the letter's own grains, moved. Front-born particles now start from rest, gather speed,
    and leave a little before or after the line as the letter's grains do.
  - **Look book helpers (pilots of what Studio and JoyBrush would carry)**: the LIGHT helper under the picture
    (Live = follows the phone; Pinned = stays where the pad puts it, what an export uses; Sway = moves by itself
    round the pinned place); a PROGRESS bar for looks with a front (drag to hold a moment, or Plays); what is
    behind now stays as chosen from look to look, with Clear (grey squares) and Your picture (stage 10 and 11).
  - Timing: Note 9 at 1280 wide after this pass: Dust 26 ms (was 19; the stream), Water 50 ms at his settings (was 39; his crystal-chips slider adds a cell search to the shape pass: to trim), Ember Fade 16, Overgrown 36. Battery 23.7 to 23.8 C. Checked on the computer at several moments and at phone size; the light helper, progress bar, Clear and own-picture were exercised by script, not by hand on a phone.
  **My recommendations to him (his yes owed):**
  - Export never reads the sensor. Every text carries a light position; the helper has Live (try it), Pinned (the
    stored value) and Sway (a stored gentle motion, the no-thinking choice for video). Studio keyframes the pinned
    position and the progress on its timeline; JoyBrush stores them with the layer (a still uses Pinned; an animated
    export may use Sway). Progress defaults to "plays in at the clip's start / plays out at its end".
  - VisLab: a look is a skin any VisLab word part can wear; the music's bands drive a look's sliders (glow, wobble,
    light position, progress, particle rate) through the same follow-the-music mapping VisLab has; VisLab's own
    shapes can use TextLab's pieces (bolts, leaves, sand, the front). One renderer draws to a clear layer that
    VisLab, Studio and JoyBrush composite (`final.frag` `uOut = 1`, still untested).
  - Next seven proposed: fog on glass (wipes clear, blurs the video behind), shatter (rigid shards, in or out),
    cloth (the whole word waves like a flag: a warp for any look), written by hand (the stroke draws itself: the
    pen's path as a piece), stained glass (leaded panes, coloured light on the floor), peeling paint and rust (coats
    that wear through), jelly (light through the body, springy arrival).
- **Owner, 2026-11-12 (who builds what).** He is short of credit for the lead's model and has Opus 5.5 as well. His
  question: which of us should build the phone app? Lead's answer, which he acted on by asking for the looks: the
  phone engine is a careful PORT with a picture to match (same shader files, a reference engine to mirror file for
  file), so a second session builds it from `tasks/jobs/TEXT-1_PHONE_ENGINE_BRIEF.md`; the lead keeps to looks.
- **Wave five (2026-11-12): the third seven.**
  | Piece (new) | Where | Look that shows it | Note 9, 1280 wide |
  |---|---|---|---|
  | Shatter: a letter drawn as up to eight rigid shards, each a solid chunk with the look's whole finish; thrown, falling, turning, fading, then back together. Compose level, so ANY look can wear it | `glyph.frag` `uShard` / `uSeeds`; `tl-engine.js` `brokenNow` / `shards`; sliders `shatter*` | Shatter (Dark Steel's material) | 35.1 ms whole, 36.7 ms mid-break |
  | The pen's path: a tube letter's picture says how far along its writing each point is (`1 + arc`, so neon still reads "bare"); the field carries it per letter (`uArc`) | `tl-tubes.js`, `glyph.frag`, `PEN` in `shade.frag` | Handwritten (ink + pen), Fogged Glass (the finger writes it) | 8 ms |
  | Fog: a steamed pane over the whole picture, soft behind the mist (the backdrop's blurred copies), sharp where wiped, tiny drops, a bead along the wiped edge; runs are the look's own drips | `FOG` in `shade.frag`; the engine blurs the backdrop only for these looks | Fogged Glass | 15 ms |
  | Flag: the word printed on a hemmed cloth flying from its left edge (a warp with fold light) | `FLAG` in `shade.frag` | Banner | 5.2 ms |
  | Stained glass: leaded panes, each its own shade, lit from behind, shifting with tilt; their colours on the floor | `STAINED` in `shade.frag` | Stained Glass | 34.5 ms |
  | Rust: a coat of paint failing in patches (edges first) over rusting steel, with runs | `RUST` in `shade.frag` | Rusted (Dark Steel's shape) | 36.8 ms |
  | Jelly: light goes into the body (thin rims glow, deep middle, light out the far side, bends what is behind); `spring` arrival | `JELLY` in `shade.frag`; `EASE.spring` | Jelly | 18.4 ms |
  The look book's progress bar also drives a break ("Broken"). Checked: all 35 looks draw with no shader errors on
  the computer; each new one looked at on the computer at one to three moments (Shatter whole, mid-break and gone;
  the pen mid-word; Jelly mid-bounce); the seven ran with no errors on the Note 9's GPU. Battery stayed at 21.4 C over two short runs. Not checked: the
  motion of Banner, Fogged Glass and Stained Glass over time beyond two stills; anything by hand on a phone; the
  owner's verdict. Known weak spots: Stained Glass's light on the floor still reads as a mosaic more than as light;
  Banner has no pole and no shadow; the handwriting is the neon letters' single-stroke capitals, not a script hand.
- **Owner, 2026-11-12 (wave five):** "They all look good, except Rust needs a lot of improvement", with four
  photographs of rusted steel letters. Rebuilt from them (`RUST` in `shade.frag`, new sliders `rustPlates`,
  `rustUnder`, `rustRelief`, `rustSteel`, `rustUnderCol`; particle shape 8 = rivet): the letter is a tray (a rusted
  raised frame round a lower face) built of plates each painted its own colour, with seams; the paint is a coat
  with a thickness that lets go in sharp flakes over an older coat, blisters, is crazed, chalked and dirty; the
  steel beneath is rough, mostly deep red-brown with orange and ochre spots, black pits and dark iron scale; rust
  runs down the paint; rivets hold the plates. Checked up close against the photographs on the computer; Note 9
  36 ms (as before). General wear (grain, mottle, grime, scratches) is now skipped when its slider is zero, which
  took Dark Steel from 30 to 24 ms. His verdict on the new Rusted is owed.
- **Owner, 2026-11-12, on the rebuilt Rusted:** three surfaces need three kinds of light: "bare metal ... high
  specular and anisotropic", rust "very, very matte, porous", paint "medium specular". And rivets need "logical
  rules ... orderly in a line ... symmetric", either on the raised outline or in the recess. Done:
  - `RUST` now has a band of bright bare steel between the old paint and the rust (`rustMetal`), brushed one way
    per plate: fine grooves, a soft bright streak ACROSS the grooves that slides with the tilt, a slightly blurred
    reflection. Paint: a satin sheen (`rustPaintShine`). Rust: no shine, its pores hold shadow. (`rustMetalShine`)
  - Rivets by rule, `TL.rivetsOf` in `tl-glyphs.js`: the line a fixed distance in from the outline (`rivetInset`,
    by default the middle of the raised frame) is traced from the letter's distance picture; a rivet at every
    corner, then evenly spaced between corners, never further apart than `rivetGap`; a loop without corners (an O)
    starts at its top. They are an ORDERED list in the emitter's rows 192 to 255 and drawn by particle `from` 4.
    Changing the frame, weight, stroke or rivet sliders re-places them.
  - Checked on the computer, up close. Note 9: 42 to 43 ms (it was 36 before the shiny steel), but the phone was
    at 30.8 C against about 23 C in earlier runs, so heat slowdown may be part of it; not re-measured cool.
  - A slip found on the way: a slider group that fills only three of a four-number setting is silently refused
    (`Program.set` warns in the console and sets nothing), so the bare steel, paint sheen and steel shine all read
    as zero until the setting was declared with three numbers.
- **T13, the eight slow looks (2026-11-13, the owner asked through the Studio session).** All eight now run under
  33 ms on the Note 9 (its own GPU through its Chrome, 1280 wide, 28.7 C, two runs each):
  | Look | before | after |
  |---|---|---|
  | Diamond | 48.1 | 24.8 |
  | Water (his settings) | 48.1 | 31.7 |
  | Rusted | 45.1 | 20.2 |
  | Carved Stone | 35.4 | 20.6 |
  | Fizz | 32.6 | 17.6 |
  | Voltage | 29.4 | 21.5 |
  | Overgrown | 29.1 | 19.2 |
  | Crystal Ice | 28.8 | 19.1 |
  ("Before" is the original code measured the same night at 27.8 C; the roadmap's older numbers came from a warmer
  phone.) **No look changed:** all 35 looks' stills were compared with the original code's (`tools/textlab-web/tl-compare.js`,
  1280 x 720 at 3.0 s and 6.3 s): the worst (Chrome 84, Rusted) have 0.004% of their values off by more than 8 out of
  255, scattered single pixels on sharp highlights, from the compiler arranging the same sums differently.
  **What it took.** On this phone a program's SIZE is the cost, more than its work: code switched off by a setting
  still slows everything round it, and two small passes beat one big one. Measured: Rusted's rust costs 4 ms on a
  flat letter and 24 ms in the same program as the 3D march. So:
  - the depth march runs as its own pass (`MARCH_PASS` writes each pixel's hit to a 32-bit target, `MARCH_READ`
    paints from it); a look seen straight on is built without the march at all (`FLAT_FACE`);
  - the shape pass builds only the pieces in use (`SOFTEN_PARTS` + `SOFTEN_WOBBLE` / `_CHIPS` / `_DRIP` / `_SPLASH`),
    the blur passes are blur alone (`SOFTEN_BLUR_ONLY`), and a look with drops runs its shape work as a chain of
    small passes (chips, drips, splashes, each reading the last: `SOFTEN_SHAPE_ONLY`, `SOFTEN_C_FROM_PREV`), with the
    wobble's offset worked out once into a 32-bit layer (`SOFTEN_WOBBLE_ONLY` / `_READ`);
  - the far-lights backdrop's 26 lights are a table read back from the GPU (they were recomputed per pixel: 7 ms);
  - cut-stone and rock reliefs are built for their one kind (`DETAIL_KIND`); ripples are NOT (measured 35 -> 53 ms).
  Tried and dropped, measured slower or no faster: a shared search for the relief's three points, the relief's slope
  from the noise's own slope (it also moved Water's highlights), fewer blur samples, the march as an unknown-length
  loop. The shaders work unchanged in an engine that passes none of these names (they compile whole, as before), so
  the phone app is correct today; it is faster once `TextLabRenderer` makes the same passes (sent to the Studio session).
  **Rusted's outline (same day, found by the Studio session's ClearCheck in the app):** Rust tips its surface by
  `dFdx`/`dFdy` of its heights inside the "hit the face" branch; at the outline a pixel of the 2x2 block has missed,
  so the slope is undefined and the Note 9 gave a different answer each draw (two identical draws differed by up to
  49/255). Now the slope is used only along rows/columns where both compared pixels are on the face (a test worked out
  before the branch, weighted by `gl_FragCoord` because the GPU's pair need not include this pixel). Proof on the
  Note 9's own GPU (`?bench=1&only=rusted&same=1`): two draws 0 difference (was 49); with the slope term off, split and
  one-pass match exactly. With it on they still differ at 0.4% of values, single sparkles along the frame's edges: the
  GPU measures slope at a different grain in the two builds (`&samepic=1` sends the patch; side by side at 3x they
  look the same). PC vs the original: 0.02-0.05% of values, the outline ring. Speed unchanged (21 ms on the Note 9).
- **Honest limits today:** the fire is good stylised fire, not yet the photograph the owner showed;
  water and the other drafts are below the bar; only the app's own fonts are used (Archivo, Plex,
  Ubuntu, Doto), so there is no script or true display face yet.

**Night run 11-12 (owner: "try to get through the whole list"; anything unsure deferred).** Built and checked on
the Note 9 by the agent, none of it owner-tried: (1) the room, (2) the lobby door, (3) Joybot, (4) the Studio round trip,
(5) the Library's look actions, a `.joypack` file opening the pack screen, (8) plain words on a phone that cannot draw
the looks, (10) 36 JVM checks and `TEXTLAB_ROADMAP.md`. Also fixed: the Fire tab never showed (the panel expected an
object where looks say `"fire": true`); the room lost Joybot's changes when it came back from behind the chat.
Deferred, with reasons, in the roadmap: the owner's verdicts and name (his), speed of eight looks (the shaders are the
TextLab lead's), packs beyond text looks and fonts (other wings' loaders; signing and the shop are his calls), VisLab /
JoyBrush using looks (their leads; JoyBrush has no text tool), `strings.xml` (a whole-app job), WebP sheets (the sheet
name rule spans Sprite Lab and the Library).

**T13 in the phone app (11-13, phone session).** `TextLabRenderer` now builds the lead's passes (twin of tl-engine.js
27fa20727): the march split into a 32-bit layer, FLAT_FACE, DETAIL_KIND 9/10, soften in small passes, the wobble worked
out once; it falls back to the old way where 32-bit targets are refused. Pictures, Note 9, old build against new,
1280x720 at t=3: ten of 14 looks byte-identical, Water worst 5/255, Diamond and Fizz scattered edge pixels (under 0.1%
past 8/255). ClearCheck worst 1 on Rusted, Diamond, Water, Carved Stone, Slime, Dark Steel, Retro Pop. Rusted's edge
flicker (a surface slope taken inside a branch, undefined at the outline; the lead's b2e267eb9) is fixed in shade.frag,
so Rusted uses the split in the app too: ClearCheck worst 1 on two runs, two draws identical, 0.015% of pixels moved
against the old build (single sparkles). Speed in the app's check screen (GPU warmed, alternating builds at the same
temperature): Diamond 53 -> 38 to 43 ms; Rusted 58 either way.

**Where the app's "slow" frames went (11-13, phone session): nowhere; the check screen measured differently.** The
check screen waits for the GPU to finish after every frame (glFinish) and times that, so its number is the processor's
5 to 12 ms plus the GPU's work plus the wait, with the GPU idle between frames. The look book sends 40 frames back to
back and times the lot. Timed both ways in the app, Note 9, 1280x720, 28 to 29 C:

| Look | Check screen, wait each frame | App, 8 frames back to back (`--ei burst 8`) | Look book in Chrome | Room's real frames (SurfaceFlinger) |
|---|---|---|---|---|
| Dark Steel | 52 to 61 ms | 18.6 to 19.6 | 17.6 | 18.3 ms (55 fps) |
| Rusted | 33 to 51 | 21.9 to 22.6 | 20.4 | |
| Diamond | 45 to 51 | 24.1 to 24.3 | 24.9 | 24.6 ms (41 fps) |

So the phone engine is as fast as Chrome's, and the room, which never waits on the GPU, gets that speed. GPU time by step
(`--ez gputime true`, `TlGpuTimer`, EXT_disjoint_timer_query; ms):
Dark Steel backdrop 1.5, letters 0.3, soften 3.4, march 1.6, shade 5.4 to 6.1, sparks 0.2, bloom 1.3, final 5.9 to 6.3, fxaa 0.7 (20 to 22 total);
Rusted shade 21.5 to 22.3 of 36; Diamond backdrop 4.9, shade 14.3 to 14.9, final 7.0 to 7.2 of 35 (the timer's own waits
inflate the totals a little). Next speed targets, if any: Rusted's and Diamond's shade, Diamond's backdrop, the final
pass (6 to 7 ms on Dark Steel and Diamond).
**Studio's titles (11-13, phone session).** Studio draws a title's look and reads the picture back every frame
(`StudioTextLab.draw` -> `readBitmap`), so it waits on the GPU per picture. Timed through `StudioTextLab` exactly as
Studio calls it (check screen `--es studio <look> --ef pem <preview px/em> --ef xem <export px/em>`,
`StudioTextLabBench`), Note 9, 21.6 to 22 C, after the read-back speed-up (`readBitmap` keeps its two pixel buffers and
turns the rows over buffer to buffer: read back on a 1086x561 picture 20 -> 9 to 12 ms; ClearCheck worst 1, the same bytes):

| Title | Preview, pictures a second | Export, ms a video frame |
|---|---|---|
| Dark Steel, 80 px to the em (401x215) | 61 to 68 | 25 to 26 (120 px/em) |
| Diamond, 80 px to the em (434x224) | 44 to 47 | 30 to 34 (120 px/em) |
| Diamond, 200 px to the em (1086x561) | 14.5 to 19 (was 14) | 64 to 77 (240 px/em, 1303x673) |

A title at an ordinary size keeps up with video. Asked the way Studio really asks while playing (the title box wants the
playhead's moment on every tick, not only when the last picture is in; the bench now does that), the very big Diamond
title previews at 20.6 to 26.2 pictures a second and the 80 px one at 50 (Note 9, 26 C).
**Tried and dropped: reading the picture back one frame late** (a GPU pixel buffer and a fence, so the drawing of one
picture and the reading of the last overlap). On the Note 9 it was slower, not faster: the big title 16.5 to 17.5
pictures a second against 20.6 to 26.2 waiting for each, the 80 px one 39 to 40 against 50. Not kept.

## Ship list (2026-11-12 night): everything between today and a finished wing

The owner asked: what is left before TextLab is a fully polished, fully integrated, ready-to-ship wing, with full
Joybot integration, its own lab room and its ties to the Library, packs and everything else. Checked against the
code on `joy-creator` (an audit of every place VisLab, the model wing, is wired in; evidence in this session's
handoff). Order is the recommended build order; the owner's verdicts run alongside.

1. **The room (biggest; everything else hangs off it).** Today's screen is a picture, chips, words, Save, Export.
   Owed: every slider of `parts.json` in its 37 tabs (icons ready: `TlIcons.forTab`); the light (Still / Sway /
   Record tilt, as in Studio) and the progress scrubber; a background picker (stage, see-through, your picture or
   video); font picker; duplicate, rename, delete, revert-to-default (the user's copy wins, factory copy kept);
   undo (one press, one step); a Joybot orb; building a look from parts, VisLab's lab model.
2. **Lobby:** a TextLab room tab and door (`LobbyFragment` has `ROOM_VIZ` = 4, nothing for TextLab), a hero still,
   saved looks in the recents (`LibraryGlance.recentParts` leaves `.text.json` out).
3. **Joybot:** actions to list looks, put a look on a title, set its light and sliders, save / rename / revert /
   delete a look, open TextLab, export (VisLab has 12, `VisLabActions` + `VisLabLookFiles`; TextLab has 0: today's
   `TextLookActions` are the plain text drawer); a navigate route; room awareness (`IdeaEngine.Room`, `WhatHere`);
   tips (`TipBook` Wing); help topics in `HelpBook` (four STATE rows say "Help mapping: pending").
4. **Studio round trip:** "Open in TextLab" from a title and back (VisLab has "Edit in VisLab"); a title's own
   slider changes (`TitleLook.knobs` is there, no UI); the title's font / colour with a look on; phone-try the
   progress row, corner pin, a real hand tilt; VisLab showing a looked title on the phone.
5. **Library and files:** item-sheet actions for a look (Open in TextLab, Use on a title, Export); WebP previews
   (sheets are ~0.9 MB PNG); Sprite Lab's own sheets on the moving-name rule.
6. **Packs (PACK-1):** open a pack from the Library or a share; remove and update; only the `text-look` socket is
   read (vis-look, vis-part, brush, paper, palette, font, grade, caption-style are kept but unread); signing; the
   shop and paywall; the release waves.
7. **The looks (the owner's bar, his verdicts):** rebuilt Rusted, Crystal Ice (short of his photos), Phantom,
   Dust, Water's drips; "next level" for Liquid Chrome, Diamond, Retro Pop, Hologram; Stained Glass's floor light,
   Banner's pole and shadow, a real script hand; fire toward the photograph; open-licence display fonts (his yes
   to download) and your own font.
8. **Speed and phones:** over the 33 ms line on the Note 9: Diamond 46, Crystal Ice 45, Rusted 42, Water 39,
   Fizz 38, Overgrown 36, Carved Stone 36, Voltage 35; never run on the Note 20; a long run's heat; a phone without
   half-float targets needs a plain-words fallback.
9. **Other wings:** VisLab reading the look shelf and the emitter; JoyBrush has no text tool at all (a look needs
   one there first); hand-drawn ink as letters. Related, separate job: STU-6 (TextLab's pieces as Studio effects).
10. **Ship hygiene:** the words in `strings.xml` (all English is in code today, as in VisLab); JVM tests for the
    shelf, packs, `linkSheets`, `LookFrame`; a `TEXTLAB_ROADMAP.md` like VisLab's; the name ("name pending");
    STATE rows from agent-checked to LIVE with the owner's own try; help mapping filled in.

## Other wings (11-13, cross-wing session, branch `claude/textlab-cross-wing-2dd79d`; roadmap T14 to T17)

**VisLab wears TextLab looks (T15, built).** VisLab › a Picture layer › Picture row › "Words in a look": pick a look
(the app's, the packs' and your own, from `TextLookShelf`; the one worn is ticked), type the words, Use. The layer
shows them in that look, moving (fire, particles, its light swaying), drawn by `StudioTextLab` exactly as Studio's
titles are; "Change the words" on the same row edits them; "Joy emblem" goes back. One undo step. The layer keeps the
whole look with its words (`"image": "textlab:{words, look}"`, `vislab/room/WordsPicture`), so a VisLab look carries
it into Studio, an export and another phone, and a later change to the look's file never changes it. Frames at 30 a
second of the look's clock (the same in the room and an export); plain white words when a phone cannot draw looks.
The look's own sliders from VisLab (TX-02, 11-13): "Look's sliders" beside "Change the words" opens TextLab's own slider panel (`cc.joycreator.textlab.LookKnobs`: the room's `TlKnobPanel` without the Pieces tab) in a sheet over the room; changes go into the worn look's `knobs` (never the look itself), each slider or colour is one undo step, "As it came" empties them (one step), the VisLab look keeps them. VisLab's words now keep one renderer and one frame per layer's words + look (`WordsPicture.Parsed.slot`), so a slider drag redraws in place. Studio's titles can use the same `LookKnobs.panel` (TX-01, the Studio session's). Note 9: the sheet showed Blaze's tabs; a Bump strength drag was saved in the look file (`detailAmount` 0.1748); As it came removed it; one undo brought it back, a second took the drag away. JVM: `run-textlabroom.sh` 40 pass (4 new: changes over the look's own, look unchanged, As it came).

**Strings (TX-03, 11-13):** the progress bar's names (Broken, Grown, Blown away, Burned away) now come from `strings_textlab.xml` (`TlParts.progress` gives a kind as well as the English). **Parked on purpose, stay in code:** Joybot's replies (Joybot is English-only for now), slider and group names (they are the look data's own, in `parts.json`, the TextLab lead's file), and the debug screen. **Library card (11-13, Note 9):** a look with a WebP preview (`WebP check`) shows as one card in the Library and plays (about 30% of its pixels change between frames).

**Packs (T14), previews (T17), words (T16), built 11-13:** see PACK-1 for what every wing now reads from packs. Look
previews are written as `<Name>.5x4.sprite.webp` (Note 9: 77 KB against 894 KB as PNG, same picture); old PNG
previews still play, follow a rename and go to Trash with their look; a new preview replaces an old PNG one. TextLab's
on-screen English is in `res/values/strings_textlab.xml` (206 strings, keys `textlab_*`): put new UI words there.
Left in code on purpose: what Joybot reads (`TextLabRoom`, the room's `*FromJoybot` replies), names stored or compared
as data (stage names, fonts, slots, "My looks"), `TlParts.progress` labels and `LookVideo.refuses` (no Context; the
latter is matched by `startsWith`), `PackInstaller`'s reasons, and the debug screen.

**Spec: the emitter for VisLab (not built: large).** TextLab's particles start on a letter's outline
(`particle.vert/frag`, `TlGlyphs` distance field, the emitter rows in `TextLabRenderer`). To offer them to VisLab as a
layer of their own ("sparks off my logo", "embers off the words"): (1) a VisLab element type `tl-particles` in
`types.json` whose knobs are the particle knobs of `parts.json` (kind, rate, life, speed, gravity, size, colour); (2)
its source shape is the layer's picture (any picture: a logo, the words): build a distance field from the picture's
alpha with `TlGlyphs`'s code path, once per picture; (3) draw with TextLab's particle program on VisLab's GL thread
(TextLab's engine already compiles its shaders with VisLab's own `GlProgram`, so the GL side is shared); (4) sound drives rate and speed as VisLab's own
elements do. Cost: a new element in VisLab's compiler and renderer, a shared distance-field helper moved out of
`cc.joycreator.textlab`, and the TextLab lead's yes on sharing the particle shaders. Until then, a words layer already
carries its look's own particles.

**Spec for the JoyBrush lead: a text tool (none exists; not built).** JoyBrush has no way to put words on a drawing,
so a look has nowhere to go there. The smallest useful tool: (1) a T in the tool bar; tap the canvas to place a box,
type, drag to move, pinch to size, as Studio's text box; (2) a Look row under it from `TextLookShelf` (Plain first);
(3) the words stay editable as a layer of their own until "Flatten onto the layer below" (one undo step), which
paints `StudioTextLab.renderBlocking`'s picture onto the layer at the box's place; (4) saved in the drawing as the box
(words, font, place, `TitleLook` JSON), so it reopens editable; (5) the export draws it the same way. Hand-drawn ink as
letters (the owner's idea) is a later step on top of the same box. This is JoyBrush's own design call; nothing was
built here.

## What is left

**Audit, 11-12 evening (phone-engine session), checked against the code on `joy-creator`.** Everything below is
real work, not done; the itemised history follows.
- **The TextLab room on the phone** is the biggest gap: today's TextLab screen is a plain first screen (picture, chips,
  words, Save, Export since 11-12 late). Owed: every knob in `parts.json` by its tab (37 tabs; their icons are
  in the app, ready: `TlIcons.forTab`),
  live tilt light with Still / Sway, the progress helper, a background picker, your own font, rename / delete / revert
  a saved look, and a door from the lobby (today only the Library opens it).
- **Studio's Look row:** no way to change a look's knobs for one title (the data is there: `TitleLook.knobs`); no
  "Open in TextLab" to edit a title's look; the title's font, colour, bold etc. are ignored while it wears a look
  (the look decides); Joybot cannot set a look yet; no help topics; the hand-tilt direction is unconfirmed; the
  progress row and corner pin are not phone-tried; VisLab showing a looked title is not phone-tried.
- **Previews:** PNG sheets are ~0.9 MB each (WebP would be ~1/5); Sprite Lab's own sheets do not use the moving name.
- **Packs (PACK-1):** only title looks are read from packs; opening a pack from the Library or a share, removing,
  signing and the shop are not built.
- **Wider:** VisLab and JoyBrush using looks; the emitter for VisLab; hand-drawn ink as letters; abilities as
  installable pieces (with the lead); an FX'd title never bends in export (plain titles too).
- [ ] **Owner's verdict** on the five heroes (and which drafts he wants raised next).
- [ ] Fonts: a short list of open-licence display faces to bundle (needs his yes to download).
- [ ] Fire toward the photograph (finer filaments, a real fluid step if the Note 9 allows); water with splashes.
- [~] **Phone engine** (brief for the builder: `tasks/jobs/TEXT-1_PHONE_ENGINE_BRIEF.md`). **Built 11-12 by the
      phone-engine session (Claude Opus 5.5, branch `claude/textlab-phone-20261112`)**, brief steps 1 to 3 in one go:
      package `cc.joycreator.textlab` in `app/src/main/java` (Java, like VisLab, so the app module needs no Kotlin
      plugin): `TextLabRenderer` (every pass of `frame()`, `still()`, fire, particles, shatter, photo stage),
      `TlGlyphs` (letters, distance transform, emitter points), `TlTubes`, `TlGl` / `TlProgram` (typed uniforms by
      name, on VisLab's `GlProgram` / `GlTarget` / `ShaderLib`, made public for it), `TlFonts`; debug screen
      `TextLabDebugActivity` (adb: `--es look <id> --ef t 3 --ei w 1280 --ei h 720`; saves the still to the app's
      files folder `textlab/<look>_t3.png`, then plays live with the frame time on screen; tap holds / plays).
      **Proof, Note 9, against the look book in Chrome on the same Note 9** (`&t=3&w=1280&h=720`, same words; pictures
      in `tasks/screens/textlab-phone/`, compare with `tools/textlab-web/compare.py`, phone side `phone-stills.sh`):
      neon-bar identical (worst 0 of 255); slime, dust, ink-bleed mean 0.01 (worst 44, 126, 13 on a few pixels);
      dark-steel mean 0.62 and blaze 0.17 (worst 133, 217 on single pixels; the same by eye, `side-by-side.png`).
      Cause, measured: those two use Archivo at weight 800, and Chrome on Android snaps a big letter's outline to
      the 64 px grid it builds it at (a T's top at 286.0 px where the font says 285.8; slight hinting), so a long
      straight edge sits a fifth of a pixel apart and the brushed bevel detail along it speckles. No Android call
      gives that snapped outline (drawing the letter as a path was tried: same pixels); the phone keeps the true
      outline. Not the tilt sensor: a re-capture with the light pinned (`&tx=0&ty=0`) gave byte-identical stills
      (Chrome sends no tilt to a plain http page). Every picture is the same size as the look book's.
      Live frame time, dark-steel at 1280 x 686 (wall clock with glFinish, debug build): about 46 to 55 ms.
      **Two traps found:** (1) the browser's letter ink box is Skia's box at 64 px rounded out and scaled
      (multiples of 6.5 at 416 px); the phone copies that rule or every cell is cut a pixel or two off;
      Android also rounds advances to whole pixels unless measured large. (2) The look book on the COMPUTER is not a
      reference for font looks: Windows draws letters with DirectWrite, so edge points (where particles and glints
      are born) differ; compare with the look book on the phone. **Name clash for the lead:** `uArc` is both the
      lightning knob (vec4, `shade.frag`) and a tube's share of its letter (vec2, `glyph.frag`); `setAll` tries the
      knob on the glyph program every letter and is refused (both engines; harmless, the right value follows).
      Left: brief step 4 (`uOut = 1`), GPU time per pass, then Studio
      (ask the lead first).
- [x] **TextLab icons (owner, 11-12):** "Stylish custom small icons… next to their word". Two rounds on the review
      page; final picks 11-12 late: all kept; Depth = the block, tapering as it goes back (his note); Sides = the
      bevelled tile; Export = Studio's own mark. **In the app:** 46 vector drawables `ic_tl_*` (9 Look row,
      37 `ic_tl_tab_*`), written by `tasks/design/textlab-icons/to_android.py` from `textlab-icons-final.json`.
      Studio's Look row shows them beside LOOK, Plain, Light, Still, Sway, Record tilt, Plays, By itself, Pinned
      (zinc off, cut out of the cyan when on). The tab icons wait for the TextLab room (`TlIcons.forTab(slot)`).
      Proof: all 46 drawn by the Note 9 (`--ez iconcheck true`, 0 failed) and the Look row seen in Studio
      (`tasks/screens/textlab-phone/icons/`).
- [x] **Quick export (owner, 11-12 late):** "textlab should have an export icon (could reuse the same one as studio
      has) for quick exports directly from it with type and size dialogue". **Built and agent-checked on the Note 9**:
      the TextLab screen's export button (`ic_export_studio`) opens a dialog (Picture / Video / Sheet; Wide / Square /
      Tall; 720 / 1080 / 4K, a sheet Small / Medium / Large frames; Stage / See-through or 3 / 5 / 10 s), then a
      progress bar with Stop. Files go where Studio's exports go (`Placement.What.EXPORT`). Code: `LookExport` (own GL
      thread and renderer per export), `LookVideo` (H.264 fed from GL through the encoder's surface), `LookFrame`
      (margins widened to the frame's shape; the floor line moved so it stays under the words), `LookExportDialog`;
      adb check `--es export picture|video|sheet --ei ew 1920 --ei eh 1080 --ez eclear true --ef es 3`. Proof
      (pictures in `tasks/screens/textlab-phone/export/`): 1080p Dark Steel picture; 3 s Blaze video 1920 x 1080,
      90 frames (and 4K, 30 s to make); a tall see-through Neon Sign (corners clear, alpha 0..255); a medium Dust sheet
      2400 x 1080; the dialog's Video export made `TITAN - Dark Steel.mp4`; Stop saved nothing. First try: the tall
      frame put the floor far below the words (the floor line is a share of the height); fixed.
- [x] **Look previews (owner, 11-12):** pick a look by its picture, not its name, and browse saved looks in the
      Library moving, like pictures. **Built and agent-checked on the Note 9, 11-12** (branch
      `claude/textlab-phone-20261112`; pictures in `tasks/screens/textlab-phone/ui/`): the TextLab screen has the
      chips (cyan ring on the chosen one, which plays), your words and Save; Save wrote `HOT.text.json` +
      `HOT.5x4.sprite.png` (880 KB) to `Supplies/Looks/` in 3 s; the Library lists HOT once, and its card plays (four
      screenshots 0.25 s apart, a fifth of the card changes between each); tapping a saved look opens it in the
      TextLab screen with its words; a look saved without its picture got one from the Library by itself. A chip
      picture costs 1.5 to 4 s to make, once (35 looks: about 2 minutes, in the background, the first time; remade
      only when the shader, knob or tube files change). Code: `LookPreview`, `TextLabPreviews`, `LookChipRow`,
      `com.fadcam.ui.library.SheetDrawable`, `FolderReader.linkSheets`, `LibraryThumbs.bindSheet`,
      `joyfolder.SheetName` (+ `.text.json` in `FileKind.LOOK`; tests in `tools/joyfolder-tests`). Not done: the
      owner has not tried it; the sheet is a PNG of about 0.9 MB (a WebP would be about a fifth); a hand-edited
      look is remade only when the Library is next opened. Plan as built:
      - A saved look is two files side by side in `Supplies/Looks/` (the existing Looks kind; `.text.json` added
        to its endings): `<Name>.text.json` and its moving preview `<Name>.5x4.sprite.png`: a sprite sheet, 5
        across and 4 down, 20 frames at 10 a second (2 s), each 256 x 144, drawn by the same renderer from 3 s in.
        The grid is in the name, so anything reading the file knows how to cut it.
      - Name: the words written (cleaned), the user can retype it; a clash gets "2", "3" (the folder's free-name rule).
      - Library: any `*.<C>x<R>.sprite.png` plays as a loop (only cards on screen play); a look's card shows its
        sheet, and a sheet beside its own look is not listed twice. A preview older than its look is remade.
      - Chips: the TextLab screen gets a row of look chips (each look's own sheet, made once in the app's cache):
        still until chosen, the chosen one plays. Studio's carousel will reuse the same chip row.
      - Not here yet: packs, installable abilities (a separate job, with the lead).
- [x] **Studio: built 11-12 (phone-engine session), agent-checked on the Note 9, not owner-tried.** The text drawer
      has a LOOK row (picture chips, "Plain" first; built-in packs + installed packs + your own looks), then Light
      (Still with a small pad, Sway, Record tilt) and, for burn / blow-away / grow / shatter looks, Plays (By itself /
      Pinned + a slider at the playhead). A title keeps its look in its own block (`TitleLook`, saved as
      `"textLook"`: a whole copy of the look, knobs by name, light, its own keys), never in the title's keyframes;
      a project with a look is stamped v14 (`FaditorProject.SCHEMA_VERSION`), so an older build refuses it instead
      of dropping the look. Preview: `TextBoxView.drawLook` asks `StudioTextLab` (its own GL thread, one renderer per
      title, newest request wins) and draws the see-through picture at the title's letter size; the box resizes to
      the look. Export: `CompositeExportOverlay.drawLookItem` (both the GPU and the canvas routes go through
      `drawTextItem`; a look makes the title clocked). Light takes: `LightTake` (rotation sensor only during a take;
      the tilt at the start is the zero; thinned and curve-fitted with the puppet's `simplifyRange` and
      `MeshEasingFit`; one undo step). Arming puts a see-through sheet over the picture (under the drawer): hold
      anywhere on the picture, not only the letters (easier one-handed; does not fight the title's own drag).
      Split and trim shift the look's keys. **Proof on the Note 9 (test project "Untitled audio 4"):** HELLO in Dark
      Steel drawn live in the preview; exported `textlab-hello-check.mp4` (5 s, 17 s to export) carries the look in
      every frame checked; a 3 s hold recorded a take (one undo step, saved as v14 with lightX / lightY keys, thinned
      to 2 each because the phone lay still); closing the drawer disarms. Pictures:
      `tasks/screens/textlab-phone/ui/studio-*.png`, `export-hello-frames.png`.
      **Not checked yet:** a real tilt by hand (the sensor's left / right and up / down signs are a guess:
      `LightTake.onSensorChanged`; the owner's first try settles it), the progress row on the phone; Joybot setting a look.
      **Done 11-12 (later the same day):** a title with FX exports its look with the effect on it (`TextFxGlEffect`;
      Note 9: Invert on Dark Steel, `export-look-fx-invert.png`; the FX route has never applied a bend, plain titles
      included, so an FX'd title exports unbent); a bend and a corner pin apply to the look in the preview
      (`CornerPinTextView` via `TextBoxView.drawLookInto`) and the export (`CompositeExportOverlay.drawLookItem`)
      (Note 9: an arched Dark Steel in the preview and in `textlab-bend-check.mp4`, `export-look-bent.png`; corner pin
      shares the code but was not tried on the phone); VisLab shows a looked title moving (`StudioPictures.lookTitle`,
      its own renderer) (built, not tried on the phone: the test taps could not open a visualizer's drawer to point a
      picture layer at the title).
      Original plan below.
- [x] **Studio: a title wears a look, live (owner, 11-12).** A titled look in Studio is NOT a picture pasted in:
      the words, the look and its knobs stay editable, and the engine draws each frame at its own moment (preview
      at a lighter size, export at full size) as the see-through picture (`output = CLEAR`) Studio lays over the
      video. **The light in Studio is recorded, never live:** the owner's "record live". **The owner's pick (11-12):
      arm, then hold the title** (over arm-then-Play). It is the same pattern as the puppet's existing "Record on touch"
      (`PuppetDrawerTabs`: arm it, then touching records; a take is a dense run of keys drawn as one bar on the tape,
      `PuppetTapeMarks`; "Detail of recorded moves" thins it; `MeshEasingFit` turns the thinned keys into curves,
      overshoots included). So: arm "Record tilt"; hold a thumb on the title; the video plays from the playhead and
      the phone's tilt at that instant is the zero; the tilt is recorded as the light's keys until the thumb lifts;
      one take = one undo step; recording over a stretch again replaces its keys; the keys then edit, thin and
      cut like any. Export reads only the keys, never the sensor.
      **The lead's answers (11-12), binding for the Studio step:** start it (after the rivets / `uPenArc` port, done
      11-12, `1a15b7caa`). A look on a title is opaque data plus knob overrides keyed by name; unknown keys are
      skipped, never an error (the lead keeps adding knobs, slots and pieces; existing names change only with a
      note). Studio offers index.json `looks` and the person's own looks in Supplies, never drafts. Beside "Record
      tilt", two no-thinking light choices, both stored as keys: **Still** (one key, set on a small pad: the look
      book's Pinned) and **Sway** (generated keys round that point: x + 0.4 sin(1.1 t), y + 0.28 sin(0.8 t + 1) in
      tilt units; the look book's default for video). Looks with a FRONT (Ember Fade, Dust, Overgrown) or SHATTER
      play in from the clip's start by default (frontAuto / shatterAuto as the look sets them); a keyframe can pin
      the progress (frontGone with frontAuto 0, or shatter with shatterAuto 0, as the look book's progress bar
      does), so export is exact. Look values (not shapes) will still change with the owner's verdicts.
- [x] Output for a compositor (phone-engine session, 11-12). `uOut = 1` (linear light, premultiplied) tested as
      written; and **`uOut = 2` added to `final.frag`** (the lead's file; the look book's own picture, `uOut 0`, is
      unchanged): the words alone, see-through, with the look's own film curve, colour and contrast, sRGB,
      premultiplied, 8 bits: what Studio lays over video as a picture. Glow is light, not paint: its cover is its
      own brightness. No dark corners or grain (they belong to a whole frame). Proof (`ClearCheck`, and the same
      sums in the look book on the computer): laid over black, `uOut 2`, and `uOut 1` finished by
      `final.frag`'s sums, equal the screen picture over a black ground to within 1 of 255 (rounding) on dark-steel,
      neon-bar, blaze, slime, dust, ink-bleed; no pixel has more colour than cover. The renderer:
      `TextLabRenderer.output` = `FOR_SCREEN` / `CLEAR` / `LINEAR_CLEAR`; `readBitmap()` gives a see-through
      Bitmap for `CLEAR`, `readLinear()` floats for `LINEAR_CLEAR`; both skip FXAA (it would fill in the
      see-through). **On the Note 9 too** (`tools/textlab-web/phone-clearcheck.sh`, the app's `ClearCheck`): the same six looks give the same result, within 1 of 255, no colour above cover. Limits, by nature: over a
      bright video the words' film curve and their light spilling onto the background cannot be the same as the
      look book's (that picture grades its own stage); paper looks (ink-bleed) bring their paper.
- [ ] Studio: a look on `TextOverlayItem` (new optional field; old projects must still open), carousel in the
      text drawer (one press = one undo step), preview and export through the same renderer.
- [ ] TextLab room; Supplies shelf (`Supplies/Text looks/<Name>.text.json`, the user's copy wins).
- [ ] Emitter for VisLab; hand-drawn ink as a piece; weld mode (a whole word as one piece, for script faces).
- [ ] Each letter's own motion carried to its particles; vines, fur and other growing elements (owner's wish list).
- [ ] Materials from a photo of a shiny ball (the sphere is just a picture).
- [x] One-file build of the look book for sharing: `node tools/textlab-web/build.mjs` (`--drafts` adds the drafts).
      Published for the owner 11-11 as the artifact "TextLab Look Book", https://claude.ai/artifact/LwJZr7bdN3erpCreQib64S
      (private to him; republish the same page from a new session by passing that address).

## 12-05 Note 9 ("Phone sweep" session): the basics pass
Build: debug build installed 16:03 (APK sha256 starts `405a04715c8bdb4d`). Screens `60_` to `64_` in
`tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Lobby > TextLab > New opens the room | PASS |
| Pick the Neon Bar look, type a word, Save | PASS (`60_`) |
| Export Video, 720, 3 s | PASS: 1280x720 H.264, 90 frames (`62_`) |
| The saved look in the Library | PASS, with a fault: it is labelled "VISLAB LOOK" and its thumbnail is the whole 5x4 sheet of frames (`61_`) |
| Studio title > Edit in TextLab > pick Gold Crown > Save | PASS: the Studio title turns gold (`64_`) |
| After that round trip | Fault: Studio's Look row still highlights the old look (Titan), and the saved project keeps the old look key and name beside the new look id |

Not tried: look quality (owner's verdict), packs, VisLab words, transparent export. Not fixed here.

## 12-05 Finish pass: T19, T9, T11 (branch `claude/textlab-finish-92e8ff`)
All the Codex audit items were already fixed in code on 11-15; only phone proof was missing. Getting it found more.

| Fault found | Fixed | Proof |
|---|---|---|
| Joybot picking another look threw unsaved changes away | refused unless the person says to drop them | failing-first in the cloud; Note 9 before and after |
| Joybot's changes made behind the chat were not in the draft; a room could delete another room's draft; the draft question could be cancelled and then overwritten | yes | failing-first in the cloud; Note 9 (change behind chat kept, question has no way out) |
| Opening any `.joypack` crashed ([PACK-1](PACK-1_joypacks.md)) | yes | failing-first in the cloud; Note 9 |
| A second quick Save after Save as could write over the original; a Save-as copy kept standing in for a built-in | yes | read in code; Note 9: Save wrote the new look |
| After Save as or Rename, a later Save wrote the OLD look's name into the file (seen: a test copy calling itself "Blaze"); Undo brought the old name back (`TlLookIdentity`) | yes | seen on the Note 9; failing-first in the cloud (4 checks); fixed code 154 of 154 suites. **Phone recheck owed** |

Note 9 pictures: `tasks/screens/textlab-phone/finish-20261205/`. Phone temperature during the checks 33.0 to 35.7 C,
light throttling (status 1) at the end. Test looks and the test pack were removed (looks to Trash).

Owner's files: a look saved with **Save as** and then saved again, or renamed and then undone and saved, before this
fix may carry the wrong name inside. Renaming it once puts it right.

Open (seen, not fixed; all but the menu fixed 12-08 on a branch, see below): the lobby labels a TextLab look "VisLab look" and shows its whole frame sheet; Studio's Look row
keeps the old highlight after Edit in TextLab (both from the phone sweep); in the room's menu Joybot stands over
"Delete"; the pack screen says "1 title looks"; `run-textlabroom.sh` only runs on the PC (its class path is the PC's
Gradle cache), so the cloud does not run it.

## 12-08 Finish pass (branch `claude/textlab-text1-20261208`, Claude Opus 5.5 side session)
The two 12-05 Note 9 faults and the small ones seen beside them. Each: a test that fails on the old code first.

| Fault | Fixed in | Proof so far |
|---|---|---|
| A TextLab look on the lobby's Recent work row said "VISLAB LOOK" and showed its whole 5x4 frame sheet | `ui/lobby/PartCard` (what a recents part is; which preview sheet its card plays), `LobbyFragment` (`Kind.TEXT_LOOK`, `loadSheetInto`: the sheet decoded at cell size and played by the Library's `SheetDrawable`, first frame when the phone's animations are off). The label is `lobbyv2_kind_text_look` = `%1$s LOOK` filled from `lobby_room_textlab`, so renaming the wing (S24) stays one line | `TextLabCardsTest` (labs-audit): 5 of 15 failed on the old code, 15 of 15 now. Cloud emulator, same script on both: base `85369b355` "Card Check, VISLAB LOOK" and the whole sheet (run 48104825652); fix "Card Check, TEXTLAB LOOK", one frame (run 48104825311; that emulator has animations off, so it holds frame 1 as designed) |
| After Edit in TextLab, picking another look in the room and Use on the title, Studio's Look row still lit the old look; the project kept the old look's key and name | `TlTitleBack.after` (new; the editor's hand-back moved out of `FaditorEditorActivity` into it): a look picked from the shelf in the room brings its key and name; the light the person set stays; a pinned progress (it belonged to the old look) goes, as when a look is picked on the Look row. `TlTitleEdit.Back` carries the key and name; the room passes `editing` | same test (the key, name and progress checks failed first) |
| The pack screen said "1 title looks" | pack counts are plurals `textlab_pack_count_*` (one / other); the old noun strings are gone from the 12 languages (they read English until translated; `tools/check_strings.py` OK) | read in code; phone owed |
| `run-textlabroom.sh` ran only on the PC; it had in fact stopped compiling (TlLookFiles needs BuildConfig and JoyBrush's PlainWords), hidden by its output filter | org.json stand-in when the runner has no jar, `stubs-textlabroom/` for the two missing classes, a missing test class fails the run; joins `run-studio-all.sh` (so `cloud-build.ps1 test <ref> studio` runs it) | 40 of 40 on the PC; first cloud run found the compile fault |

Cloud: Studio suites 181 of 181 on `b16ab1ce3`; 182 of 182 with the room's checks on the commit that fixed them.
**Note 9, 12-08** (builds of `dbcebc6dd` and `b79bd8b49`, screenshots in `tasks/screens/textlab-phone/finish-20261208/`):

| Check | Result |
|---|---|
| Lobby card for a TextLab look | ✅ "TEST Card 1208b, TEXTLAB LOOK", its sheet playing a frame at a time (`after_lobby_card.png`; `before_lobby_card_other_build.png` = another lane's build: VISLAB LOOK, whole sheet) |
| Wrong name on Save (12-05 fix) recheck | ✅ both ways: Save as then Save, and rename, undo, Save keep the right name (`save_1..3`) |
| Pack screen with a one-look pack | ✅ "1 title look" (`pack_one_look.png`) |
| Joybot over "Delete" in the room's menu | ✅ he stands beside the menu, no word covered (`menu_joybot_beside_not_over.png`); nothing for UI-DIALOGS |
| Studio round trip Titan > Edit in TextLab > Gold Crown > Use on the title | ✅ on `b79bd8b49` (23:40): the open Look row lights Royal (Gold Crown) as soon as the room hands back (`studio_5..7`); the saved project's `textLook` is `asset:textlab/looks/gold-crown.text.json`, "Gold Crown". The first try on `dbcebc6dd` caught the open row staying on Titan until reopened (`studio_3`, `studio_4`): fixed by `TextLookRow.Host.openInTextLab(back)` running the row's `refresh()`, which re-lights the chip |

**Landed on `joy-creator` 12-08** after the Note 9 pass; cloud Studio tests 182 of 182 on the merge. Agent test files left on the Note 9: look "TEST Card 1208b", projects "Untitled audio 15" and "Untitled audio 16" (safe to bin). Points: TX-a -2, TX-b -1 (its Library-card part stays).

**12-09 TX-b, Note 9 agent pass:** the Library card's own Export (export choices open; the picture `BAR - TEST Card 1208b.png` is made in 807 ms) and Rename (the card becomes "TEST Card Renamed", the toast says Renamed, and its moving preview follows the new name). Shots: [`txb-20261209/`](../screens/textlab-phone/txb-20261209/). The Library tags a look SUPPLY, as it tags every supply, VisLab looks included. That is correct and needs no change. Points -1. Agent test files on the Note 9: the look "TEST Card Renamed" and the picture "BAR - TEST Card 1208b" (safe to bin).

Not done here, on purpose: **look quality.** Fire toward the photograph, water with splashes, neon electrode ends and
blacked-out joins, the drafts below the bar: shader art, which the owner gives to a Fable 5.2 look specialist
("stunning and award winning"); fonts wait for his yes; the wing's name (S24) is his.

## Specs, handoffs and evidence
- Design conversation and owner rulings: this card, `tasks/lessons.md` 2026-11-11.
- Phone timing: `tools/textlab-web/note9-bench-20261111.json`.

## Files and traps
- **Change the assembly contract in both places** (`tl-gl.js` `TL.assemble` and the future Kotlin twin).
- A shader's surface bumps must use computed noise (`vnoise`); anything that only drifts uses the noise
  texture (`tnoise`, 4 to 7 times faster on the Note 9). Mixing them up shows as steps in a mirror.
- The fire travels several pixels a tick: its feed is read along the path (`fire_step.frag`) and its heat
  picture has a fixed fineness (640 across), or flames comb into stripes and cost grows with the picture.
- When a pattern must run ALONG an outline (crinkles from a seam, ink feathers, threads) there is no such
  coordinate in a distance picture. Use the FOOT: `q - normal * distance` is the nearest point of the edge, and it
  is the same for every point on one ray out of the edge; noise read there gives one value per ray. Where two
  edges' rays meet (gradient shorter than 1) fade it out, or it shows as slits.
- A shape change (drip, splash) must be its own pass BEFORE the rounding blur, or the blur dilutes it away.
- **Program size is the Note 9's real cost (measured 2026-11-13, T13):** code a setting switches off still slows the
  whole program, and two small passes beat one big one (Rusted 45 -> 20 ms by moving the march into its own pass).
  Prefer a build option (`#define` from the engine) to a runtime switch for big optional code; split a heavy
  program into passes with a 32-bit target between them; and MEASURE each change on the phone: making a value a
  compile-time constant helped two relief kinds and made a third 50% slower. Time with `?bench=1&only=...`
  (`&k=`, `&nop=1`, `&minus=`, `&stage=`, `&nosplit=1`, `&onekind=0`), prove the picture with `tl-compare.js`.
- **What the Note 9's driver skips (measured 11-11):** a branch whose test is a slider (uniform) alone IS skipped;
  a per-pixel test round a block of texture looks is NOT (all the looks still run). So: guard optional work by
  its own slider (`if (uStone.z > 0.0)` took Overgrown from 54 to 36 ms), and replace search loops that `break`
  with a fixed, short walk (`edgeAlong` in `soften.frag` walks the field's own distance: 7 looks, was up to 19).
- The timing page can leave things out to find a cost: `&bench=1&only=a,b`, `&k=knob:value`, `&nop=1` (no
  particles), `&minus=VINE` (without that piece). Inside `adb shell "... -d '...'"` write `&` bare.
- A film curve run per colour channel bleaches colour: `final.frag` scales by the brightest channel.
- Half-float render targets are required (present on the Note 9).
- A NEW slider group (slot) or look feature has THREE places besides the shaders: `tl-app.js` `SLOT_NEEDS` /
  `HIDDEN_FOR_TUBE`, their copy in `cc.joycreator.textlab.TlParts`, and an icon in `TlIcons.forTab(slot)`. Change all
  three, or tell the Studio session. The phone room treats a look's `"fire": true` as a piece called Fire.
- A slider group must fill every number of the shader setting it drives (a `vec4` needs four sliders, or
  declare it `vec3`). One short is refused whole, silently except for a console warning.

- Look files are plain JSON; the web page reads them from the app's assets, so a look seen on the
  computer is the file the phone ships.

**12-09 TX-l speed, Note 9:** every look measured in the phone engine with frames sent back to back (`TextLabDebugActivity --ei burst 4`, 1280x720): all 41 under 33 ms. Slowest: Water 31.7, Blaze 30.9, Crystal Ice 28.9, Rusted 26.3, Diamond 25.1 (the 40 ms of the old row was the check screen waiting on every frame). Battery 32.4 to 34.0 C over the 10-minute run. [Numbers](../screens/textlab-phone/speed-20261209/all-looks.txt). Points -3. The long heat run (TX-m) is still open.

## 12-09 plan: the rest of the TextLab rows and wave 1 (TEXT-1 worker)

Owner rule 12-09: nobody waits idle for the phone; queue device checks and keep building.

- [x] **W1-P041 Word pace** (VisLab Words layer): a "Word pace (s)" slider, 0.2 to 3 s a typed word, default the old 0.6
  (saved looks keep their timing). Phone `TypedPace` + `WordFeed.setTyped(text, beat)` + `VisRenderer` (one feed per text,
  font and pace, snapped to 0.05 s); pilot `vislab-engine.js` the same. `run-vis-wordpace.sh` (failed first). Device check owed.
- [x] **TX-i = W1-P039 Sparks off a picture**: not a second particle engine. VisLab's own Particles get two more "Born from"
  choices, **Picture outline** and **Picture (filled)**; the picture row (Logo layer's) shows once one is picked, so any
  picture, a drawing or "Words in a look" can throw sparks, embers, smoke, with every Particles knob and sound link.
  TextLab's outline maths moved to `TlShape` (pure; `TlGlyphs` delegates, letters unchanged); `ShapeEmitters` makes each
  layer's birthplaces once per picture (measured at 384 px); `particles_sim.frag` reads `uShape`. `run-tlshape.sh`
  (failed first; it also found that a hard-edged picture gave no outline at all: pictures use a wider edge band).
  Limit: a picture with no see-through parts throws from its frame. Device check owed.
- [x] **W1-P044 particles go with their letter** (2e269c4b3): `particle.vert` gets `tlPose()`, the engines' `pose()` and
  `ease()`; the emitter carries each point's letter (`uEmitOwner`: index, count, pivot). A particle is born where its letter
  WAS when it left, facing the way it faced, and leaves with the letter's speed; leaves, rivets and front-born ones move with
  it. Before, sparks were born at the resting places, so during an arrival they hung where the letter was not yet. Phone and
  look book alike (`uMotOn` 0 unless set); glslc compiles it. Device check queued: `47-text1-p044-particles-follow.ps1`
  (before/after stills of a TEST Blaze whose letters drop in over 2.5 s).
- [x] **W1-P040 Letters arrive** (19d5098e6): a Words layer choice giving each letter its own entrance as the singing reaches
  it, Studio's `CaptionAnimator` presets that a pre-drawn word can show: Typewriter, Fade, Rise, Beam, Wipe, Flicker
  (Unscramble, Matrix, Odometer swap characters and Ghost slides across letters: not offered). `WordFeed` measures each
  slot's letter edges (`LetterEdges`, pure) into a float texture; `words.frag` `arrive()`; compiled only when chosen
  (`LETTER_IN`), so All at once is unchanged. Seen working in the web pilot (Rise, Beam paused mid-word); glslc compiles
  all seven; `run-vis-letteredges.sh` (failed first). Device check added to `45-text1-vislab-picture-sparks.ps1`.
- [x] **TX-k your drawing as the letters** (99f7230d1): the room's More sheet, "Your drawing as the letters": the look dresses
  a drawing (hand lettering, a signature, a doodle) instead of the words. `TlInk` (pure) reads ink on paper or a drawing on a
  see-through layer, crops to the marks, sizes them to the font's capitals; `TlGlyphs.inkPiece` / `layoutInk` make one piece;
  `TextLabRenderer.setInk`. The look keeps a copy's path under `ink` (room, reopened look, export); typing words or "Words
  instead of the drawing" goes back, one undo step. Not in title mode (Studio titles draw words); Studio titles, VisLab
  "Words in a look" and the look book do not draw a drawing yet. `run-tlink.sh` (failed first). Device check queued:
  `49-text1-txk-drawing-letters.ps1`.
- [x] Device checks PASS (12-09). First round (45, 46) was void: VisLab was not exported, so `am start` was refused and the
  "bright pixels" were the home screen. Debug builds now export VisLabActivity (d0c8ef87f) and every script checks the room
  is in front before passing. Tablet queue `52-text1-vislab-sparks-letters-r3`: picture outline made in 120 ms, sparks
  ring the emblem (35% of samples moving), Rise and Beam letters drawn, no crash. Tablet `54-text1-txk-drawing-letters-r3`:
  the Dark Steel heart and squiggle (6.1% of the stage differs from the words). Note 9 `48-text1-p044-particles-follow-r2`:
  settled stills match the old engine (0.01%); the mid-drop difference is small (0.09%), embers visibly denser above the
  late letters. Note 9 `90-text1-heat-run` (TX-m): 25 min, max 31.3 C, thermal 0; Water 50 ms in the app (T13's 32 ms is
  look-book only; TX-n). POINTS -30 (TX-i and W1-P039 were one item on two rows).
- [x] **P043 weld mode** (418e9a204): a look's `font.weld` makes each line one piece (phone and look book), More ›
  "Join the letters" (ticked while on, one undo step). Browser check: "Joy Day" 6 pieces, welded 1, same width.
  Device check `56-text1-weld` (parted vs welded stills mid-drop and settled).
  Seen on the Note 9 (56 shots; the script's pixel compare tripped on the narrower welded picture).
- [x] **P046 material from a photo** (26a47bb41): `TlMatcap` + More › "Material from a photo"; tablet 58 shots show the
  letters taking the ball's colours (the script's red/blue count missed purple; shots are the proof).
- [x] **W1-P045 growing things** (925a39bb5): particle kinds 9 toadstool, 10 grass tuft (sways), 11 frost crystal, rooted
  and opening with the reveal like the leaves, each with a shadow (shared shaders, so phone and look book alike). New
  looks Wildwood (Stuff) and Hoarfrost (Film). Seen in the look book in a browser; `run-tlgrow.sh` compiles both shaders.
  Device check `71-text1-p045-growing` queued in pending-any on b4e058bae (12-10; replaces 64, which never reached the queue).
- [ ] **TX-n Water 50 ms**: T13 *was* ported; `60-text1-water-steps` showed soften 12.95 ms of Water's 37 ms GPU frame
  (Blaze: 2.42). Cause: each drip and splash pass walked 7 chained field reads per column, 2 columns each, on every
  pixel. 215a5fbf2 works the edges out once per column into a small float table (`SOFTEN_EDGES_ONLY` pre-pass,
  `SOFTEN_EDGE_TABLE`); look book keeps the old walk (same picture). Bench `--ez noedgetable true` draws the old way.
  Device check `72-text1-txn-edge-table` (same stills table on/off, Water steps on/off) queued in pending-any on b4e058bae
  (12-10). Shade (18.8 ms) is the next target if Water is still over 33 ms.
- [x] **P002 Lecture mode** (f43bebb53, landed 910db8e87): Joybot's "Edit this as a talk" card on a talk of 5+ minutes;
  one tap cuts ums and dead air, boxed captions, chapter titles; one undo. `run-ideas.sh` 2048 pass; cloud jb-android +
  joybot suites green. Also fixed "Tighten the pauses" (found pauses, cut nothing). **Owed after the rush:** phone
  check with a recorded talk on the phone (none there to script against).
- [x] **P084 part 1 earlier versions** (5974904fd + b4e058bae, landed 2304a83dd): every save over work or a supply keeps
  the replaced copy in `.joycreator/Versions/<path>/` (one per 10 min, newest 20, older to Trash); Library > item >
  Earlier versions restores one as a copy beside it. `run-versions.sh` 22 checks; cloud Studio 226/226.
  **Owed after the rush:** phone check (save a project, wait 10 minutes, save again, bring the old one back).
- [x] **P084 part 2** (16ef93da3): grade/FX/text-look presets as files in `Supplies/Looks/` (folder copy wins at start;
  save writes, delete trashes) and `.joycreator/settings.json` from an allow-list (secrets never written; fresh install
  fills only missing keys). `PresetFilesTest` 37; cloud Studio 320/320. **Owed after the rush:** phone check (save a
  grade preset, see its file in the folder; edit it there, restart, see the change).
- [x] **W1-P045 proven** on the tablet (queue 71): Wildwood grass and leaves, Hoarfrost crystals, no shader error. POINTS -5.
- **TX-n**: queue 72 ran on the Fold (same picture with the table; Water 31.3 ms a frame there, drip+splash 3.22 -> 2.22 ms);
  the Note 9 proof is queue 74 (`-Device note9`).
- [x] **P073 voiceover from text, slice 1** (bba0814e5..d94d27e9b): Studio > Add > Voiceover from text and Joybot's
  `make_voiceover`; offline voice only (rule from the Studio Voice session's take, e91d30804, not merged). Tablet queue 73
  PASS (7.7 s and 4.8 s voiceovers, faster is shorter). Next slice: the person's own cloned voice (needs a provider key).
  Debug probe `JoybotWriteProbe -e do studiotool` runs any Studio tool on a test project.
- [ ] TX-j JoyBrush text tool (JoyBrush lead's design call: check BOARD first).
  W1-P047 / TX-h fonts: closed as already done (12-09).

## 12-23 The first five minutes in MusicScape and TitleScreen (artist, pro, toddler; cloud emulator)
| Touches | MusicScape | TitleScreen |
|---|---|---|
| Lobby into the room | 2 | 3 (one is a swipe to its name) |
| My own song / my own words | 4 (three in Android's picker) | 3 |
| A look | 1 each | 1 each |
| Playing in Studio | 3 | 3 |
| A file to share | not from the room; 2 more in Studio | 2, then no Share on the notice |
- Plain faults fixed: typing gave TITANHELLO (the sample now goes as you type; your own words keep the cursor); picking another look after typing asked "Save your changes?" though the words come along; the export icon was read aloud as "Export the finished video"; the empty lobby offered New and Start one for the same door; a song reached Studio as "Your song".
- [x] A MusicScape film from Studio, Note 9, phone silent (`MusicScapeFilmTest`, queue entry 1381, build 0a6bdc559): a ten-second song sent, exported in 22 s, played back. 1080 x 1920, 300 pictures, sound and picture both ten seconds. Seven uneven notes: the picture jumps 33, 33, 67, 67, 67, 67, 67 ms after each note, so one or two pictures late and never drifting. The look sits in an upright film as a square with black above and below. The cloud emulator cannot make this film: its video encoder gives up waiting for software drawing.
- Toddler: 45 mashes in each room, no crash, still in the room. One "not responding" on the emulator at full size, none at half: software drawing, not proven on a phone either way.
- Moments of doubt: Android's song picker opens on Recent, which was empty; the lobby shows one small line and no picture; MusicScape's way out is one icon; TitleScreen opens on thirteen sliders.
- [x] Owner's picks 1B 2B 3B 4B 5B (`tasks/screens/music-title-first-20261223/picks.png`), built 12-23. Before and after: `tasks/screens/rooms-picks-20261223/`.
- Faults only the phone showed: a tap on Adjust this look closed TitleScreen once the pictures were there; Share a video failed every time (the export takes no project without a clip), then came out 192 x 108 (a solid colour counted as the film's size, in Studio too), dark round the edges, and drew the whole song to keep 15 s. All fixed, films looked at.
- Awkward screens (`TitleScreenPicksAwkwardTest`): 320 dp wide, on its side, text at 1.8, no animations, 300 letters, family emoji, Hebrew with emoji, made again by Android. Joybot was cut off in both rooms at 320 dp and the lobby's headline lay over TITAN: fixed.
- A look that fills the whole picture upright no longer fades out before the edges, in Studio's preview and film too.

## 12-23 MusicScape and TitleScreen with awkward things
| Tried | Before | Now |
|---|---|---|
| A call rings, is answered, ends (MusicScape) | the song played over it | it waits and goes on |
| Another player starts | both played | the song pauses, the button says so |
| A sound file with nothing in it | the picture stood still for good | the demo song, and a word why |
| MIDI or tracker song to Studio | the notes file, which Studio's player cannot read | a recording of it |
| Sending to Studio fails | an empty project stayed | nothing stays |
| Export with the phone on its side | the Export button was off the screen | always there; the choices scroll |
| Turned twice while it exports | fine | fine, one file |
| Long title or look name in emoji, Hebrew, Chinese | half an emoji, or too long to save (up to 350 bytes; a phone takes 255) | whole letters, 200 bytes at most |
| An emoji among Hebrew or Arabic words | a blank disc | its face, as when it stands alone |
| Silence, an hour of music, 24-bit, 32-bit and float recordings, microphone refused three times | fine | fine |
| One letter, a full stop, emoji, family emoji, Hebrew, Arabic, mixed, 300 letters as pictures | fine | fine |
- Opening MusicScape stops music another app is playing, because its demo song starts by itself. In Microphone the other music goes on.

**Share a video, interrupted (12-24, Note 9, queue 1458, `ShareInterruptedTest`):**
- Its notice led to Studio, which has nothing of it: now it comes back to the room as it was, the card still up.
- A song moved or deleted since it was picked: the card names it, says it can't be read any more, and offers Pick a song.
- Fine already: Android makes the screen again half way, Stop, another one at once.
- The one FAIL on that run was the check's own (it looked for words in the middle of a sentence); the picture shows them. The
  corrected check ran on the Note 9 on 12-24 (queue 1500): all 16 pass, pictures looked at. On the emulator MusicScape stops answering before the end, so this runs on a phone only.

**MusicScape and TitleScreen in a hurry (12-24, cloud emulator, old code beside new):**
- Fixed: two-hour songs were read as 44 minutes and the look went deaf; 8 and 16 kHz songs were cut short and played high; a film
  wore a look as the export process had first read it, and stood on black whatever the look's backdrop; long titles ran off the picture
  (1591 of 360 across); Hebrew and emoji were invisible in Handwritten, Neon Sign and Neon Bar; a slow look was gone before it was
  written; a deleted font changed the title; a word longer than sixteen heights was cut off in MusicScape.
- Fine already: three-second songs, silence, a broken or gone song, twelve looks in a second and a half, turning the phone, twenty
  titles in one film, leaving in the middle of a video.
- Every look from Studio and back (`EveryLookTest`, `EveryMusicRoomTest`): 43 title looks come back as they went, under their own name; 43 MusicScape looks open as asked and are left as they were.
- Left as notes: brand colours do not travel with Use in Studio; the room's own 3, 5 and 10 second videos cut a slow look short;
  the web look book does not have the Hebrew fallback; sound copies made wrong before are not made again.
