# ART-1: JoyBrush's art (brush-category icons, the chosen swash, strip shapes), drawn by a Fable 5.2 specialist

**Milestone:** M1  ·  **State:** 🟨 picked 12-05; 37 drawables and their masters exported on the branch; seen working in the app on the cloud emulator; the seven redraws landed by the icons lane (`dfffca7a7`); the builder has merged the art and is wiring; Select tool picked (C, the lasso) and exported as `ic_jb_tool_select`; the colour button's hole set aside by him; phone look owed  ·  **Owner:** "JoyBrush art" (Claude Fable 5.2, `claude/zealous-kilby-c28641`)  ·  **Checked:** 2026-12-05 against `d2d5e61f6`

## Why it matters (for the user)
The brush shelf, the brush button and the "chosen" mark are what an artist looks at all day. The owner, 12-04: because this is so visual, the assets should be built by a Fable 5.2 session that specialises in them, so they look **stunning and award winning**.

## The prompt for the session (paste as its first message)
> You are the art specialist for JoyBrush, the painting room of Joy Creator (Android, phone-first; the owner draws one-handed on a Note 20, and the Note 9 is the test phone). Build the assets below so they look **stunning and award winning**. That is the owner's bar, in his words. Read `tasks/jobs/ART-1_fable_joybrush_art.md` (this card), `tasks/jobs/UI-JBRAND_joybrush_on_brand.md` §K (where every asset is used), and `tasks/design/JOYBRUSH-UI-options.html` (the first-pass icons in the `c-*` symbols, the swash in `SW`/`SR`). Those first-pass drawings are a starting idea, not the target. Show the owner options on a true-size page before anything goes into the app. Design and assets only: no app code beyond dropping finished vector drawables into `res/drawable` once he picks.

## What to draw
1. **Brush-category icons**, one per shelf category: Mine (favourites), Pencils, Inks, Markers, Calligraphy, Paints, Watercolour, Oils, Charcoal, Chalk / pastel, Airbrush, Frills (patterns and stamps). Check `BrushDrawerView` and the brush library for the categories the app actually has, plus Import and New. Idea from the first pass, which the owner liked: **the tool's tip, tilted as in use, over the mark it leaves** (grainy dots under the pencil, a flat band under the marker, thick-and-thin ribbon under the nib, a pooled wash under watercolour, a ridged slab under the palette knife). His reference: another painting app's shelf, where each icon is the distinct tip of its brush and only the chosen icon inverts inside a disc. Take the idea, never the drawings. Ours must be original and better.
   - One colour, line-led, readable at **24 dp** inside a **36 dp disc**, on the dark glass panel. Every icon must also work **inverted** (dark inside a light or coloured disc). The same icon is the **brush button** on the tool strip, on a disc of the user's current colour, so it must read in black, white, grey and strong hues (the contrast guard picks white or black ink).
   - A family with ICON-1's room and tool icons: check `tasks/jobs/ICON-1_icons_rooms_tools_boards.md` and its picks so JoyBrush doesn't get a second style.
2. **The chosen swash**, the brush mark behind whatever is chosen (chips, brush rows, shelf discs, round group buttons). Draw a long one for rows and chips and a round dab for discs and round buttons. Make **3 or 4 variants of each** so a column of chosen things doesn't repeat. It is a mask that the JoyBrush gradient (or a guarded user colour) fills, so it needs edges that look painted (dry-brush ends, a little bristle texture) and must still read at 32 dp tall. The owner: "the paint swatch will only be as good as the paint swatch used". The app keeps a gradient-pill fallback, so make the swash earn its place.
3. **Strip shapes:** the **palette** colour button (takes the colour, paper-coloured outline, thumb hole), the **watercolour drop** for the tilt pad's corner (a drop that fills and empties, wetness 0 to 100 %, and reads at 18 dp), and the **wedge** size button (fills as the size grows). The watercolour drop is now the water gauge (item 6).
4. **Brush-underline headings** (optional trial): a short brush stroke under a group heading's words.
5. **Menu-group icons** for Joybot's menu tiles (UI-JBRAND §K "Menu groups"): Brush, Pen (nib with a steadying wave), Tilt (a tipped sheet with a drip), Paint (how paint behaves), Files, Layers, Screen (panels), Look. Same family as the category icons, readable at 22 dp, inverting when chosen.
6. **Water gauge**: the drop drawn so its water level reads at every height from empty to full at 18 to 24 dp, and stays legible while the level moves.

## How to show and hand over
- A true-size options page in `tasks/design/` (1 CSS px = 1 dp, Note 9 width 360 dp, on the dark JoyBrush glass and on the paper), with 3 or 4 directions per asset family, inverted states, the brush button in black, white, grey, yellow and two hues, and a copy-picks line (the house options-page shape: one scrolling picker beside live previews).
- Once he picks: SVG masters in `art/joybrush-ui/` (or the design folder if art/ isn't tracked for these) and Android VectorDrawables (`ic_jb_cat_*`, `jb_swash_*`, `jb_dab_*`, `ic_jb_palette`, `ic_jb_drop`, `ic_jb_wedge`). Note them in UI-JBRAND's card for the builder.
- No identifiers in files (the owner is "JoyRaptor"). Don't touch the phones.

## Done when
- [x] Owner picks a direction for each family on the options page (his picks line in this card). **Picked 12-05, both lines below.**
- [x] Vector drawables committed, named as above, each checked at 24 dp (icons) and at 32 dp tall (swash) in both normal and inverted states. **12-05: 37 files; they compile with `aapt2`; checked by drawing the XML back at true size on the PC, and seen in the app on the cloud emulator. Not on a phone.**
- [~] UI-JBRAND card links them (12-05); STATE.md row when they ship in the app.

## The owner's picks (12-05, his words)
> ART-1 picks: icons=solid; swaps=none; menu-icons=follow; swash=loaded; dab=loaded; colour-button=c; water-gauge=d; size-wedge=a; underline=a

> For the size I actually likes the vertical wedge from the last session best besides a number

> ART-1 redraws: JoyBrush=C "Brush first, small palette"; Studio=A "Clapper open"; VisLab=keep today; Drawing or painting=B "Peeking, big brush"; Video=C "Tilted up"; Sprite board=A "Hero beside his tiles"; Animation board=A "Cel stack, squared up"; Radial symmetry=B "Hollow petal, dotted ring"

> These art picks were fantastic! I may have to jave you do more icons for other regions but for now these are my choices!

Read as: Cut-out icons everywhere (shelf and menu), the Loaded brush swash and dab, the "dab of paint" colour button, the stepped
drop. **Size:** his note overrides `size-wedge=a`: the wedge is the **upright wedge from the first design round**
(`JOYBRUSH-UI-options.html`, the "Wedge that fills up" option; he sent a picture of it), shape unchanged, filling from the bottom,
**beside the number**. (Fable's reading of "besides a number": the wedge sits next to the size number. If he meant "the number
stays the default and this is the wedge when the wedge is on", the drawing is the same; only the builder's layout differs.)
VisLab's room icon stays as it is today. More icons for other rooms may follow from him; none asked yet.

## Where it stands
**12-05, round 4 (Fable 5.2): three things from the owner after seeing the art in the app.** His words:
> All icon is Fantastic! Good job!
> Let the ui worker know that it needs to update the eraser to handle your new eraser art and smudge icon.
> Why don't you try your hand at the selection tool as well see if you can do better then what we have.
> an issue I have with the color pallet icon is that the circle inside of it is a circle and not a hole. It should be a hole so it reads clearly

- **Strip Eraser and Smudge buttons:** told the builder (12-05): `ToolSlot.ERASER` and `ToolSlot.SMUDGE` (and `brushIcon` for
  erase-blend brushes) take `ic_jb_cat_erasers` and `ic_jb_cat_smudge` instead of `JbIcon.ERASER` / `JbIcon.SMUDGE`. Builder's code.
- **Colour button, the hole:** the thumb hole is now a big tilted oval (6 x 4.6 dp, was a 3.5 dp circle), a real hole in
  `ic_jb_palette`. New `ic_jb_palette_line`: the paper outline as a 1.6 dp stroke of the **outer edge only**, drawn over the
  colour in the same bounds (builder note 3 becomes: fill, then this line; drop the scaled copy). No rim round the hole on
  purpose: a rim made it read as a ring drawn on the palette, which was his complaint. Checked at 24 dp on the strip in seven
  colours, on paper, and big; compiles with `aapt2`. With today's code (scaled copy) the bigger hole already reads as a hole.
- **Select tool:** four takes beside today's `JbIcon.SELECT` (an arrow trailing four dots), first on the redraws page
  ([tasks/design/ART-1-icon-redraws.html](../design/ART-1-icon-redraws.html), which now opens on his 12-05 picks for the other
  eight): A Arrow in a dotted loop (my pick) · B Arrow at the marquee · C The lasso · D A stroke in its loop. Source
  `RD.ic_jb_tool_select` in `redraw.js`. **His pick owed.** After it: flatten to one 24-unit path (the icons lane's converter
  does this) for `JbIcon.SELECT`, old one kept selectable.
- `ic_jb_cat_all`: he has seen it and likes it.

**12-05, his answer on round 4:**
> C, a rope lasso with a knot. The whole wasn't quite what I had in mind, so we'll just forget about that for now.

- **Select tool = C "The lasso".** Delivered as `ic_jb_tool_select.xml` (+ master `art/joybrush-ui/ic_jb_tool_select.svg`): the
  same drawing with no cut, the rope simply stops short of the knot (`RD.ic_jb_tool_select.flat`, export section 7b), so it is
  two strokes and a dot and needs no converter. Checked beside take C big and at 24 dp on the strip and on paper; compiles with
  `aapt2`. Builder told: the strip's Select button takes it by name, `JbIcon.SELECT` stays as the fallback and the old choice.
  Not seen in the app or on a phone.
- **Colour button's hole: set aside by him.** The round-4 hole (bigger tilted oval, `ic_jb_palette_line`) is not what he had
  in mind. Nothing more is drawn until he says what he wants; the round-4 drawing stays on the branch as it is.

**12-05, round 3 (Fable 5.2): his picks exported.** One script, [tasks/design/art1/export.js](../design/art1/export.js), reads
the same drawings the pages show and writes everything; nothing is edited by hand (`node tasks/design/art1/export.js`).

| What | Files | In the app today (`JbArt` looks them up by name) |
|---|---|---|
| Shelf icons, 16, Cut-out | `ic_jb_cat_<kind>.xml` | ✅ drop-in: replace the letter placeholders; the brush button too. **`ic_jb_cat_all` was added after his picks** (the emulator showed the shelf's All row still lettered): the kit standing in its pot, same tips, same style; he saw it 12-05: "All icon is Fantastic!" |
| Menu icons, 8, Cut-out | `ic_jb_group_<id>.xml` | ✅ drop-in |
| Chosen swash and dab, Loaded brush, 4 each | `jb_swash_1..4.xml` (160 x 32), `jb_dab_1..4.xml` (36 x 36) | ✅ drop-in masks (when the Look sheet's chosen style is the swash) |
| Colour button, "A dab of paint" | `ic_jb_palette.xml`, `ic_jb_palette_line.xml` (round 4) | ✅ drop-in; the outline is still the scaled copy until the builder draws the line drawable over the colour (builder note 3, round 4) |
| Water gauge, "Stepped, five levels" | `ic_jb_drop_fill.xml` (silhouette), `ic_jb_drop_line.xml` (outline + graduations at 20/40/60/80 %) | ⬜ needs wiring (builder note 1). **No `ic_jb_drop` on purpose**: today's code would fill the whole box with water behind an outline |
| Size wedge, upright | `ic_jb_wedge_up.xml` (16 x 22) | ⬜ needs wiring (builder note 2). **No `ic_jb_wedge` on purpose**: today's code would squash it into 22 x 14 and fill a triangle over it |
| Heading underline, "Tapered flick" | `jb_underline.xml` (96 x 6) | 🟡 drop-in but plain: today's code draws it untinted (white), not in the gradient (builder note 5) |

All in `joybrush-android/src/main/res/drawable/`; SVG masters of the same names in `art/joybrush-ui/` (redraw picks in
`art/joybrush-ui/redraws/`). The drawables are white, one colour, strokes kept as strokes (round ends), holes as even-odd fills.
**Checked:** all 37 compile with `aapt2` (build-tools 36.1.0); a check sheet drew every XML back at true size: icons 24 dp in a
36 dp disc off, zinc, chosen on the dab, inverted, and as the brush button on black, white, grey, yellow, red, green; menu icons
at 22 dp; swashes at 32 dp tall stretched to short and long words; the drop at 24, 20 and 18 dp at six levels; the wedge from
nearly empty to full. **In the app, cloud emulator run 47490735776** (12-05, `ff226871b`, `jbrand.sh`, phone, no crashes): the shelf shows the icons with the chosen one on its dab, the brush button shows its shelf's icon, the colour button is the dab of paint with its paper outline, Joybot's eight tiles show the menu icons, the brush editor's chosen chip sits on the swash; the gauge and the size button still show their placeholders, as intended until the wiring. That run was before `ic_jb_cat_all`. **Not on a phone.**

**For the builder (UI-JBRAND), replacing the four notes above:**
1. **Water gauge** (`WaterGaugeView.onDraw`): look for `ic_jb_drop_fill` and `ic_jb_drop_line` (not `ic_jb_drop`). Clip the water
   to the fill drawable (draw it into a layer and paint the water with `SRC_IN`, as `ChosenMark` does, or parse its one
   `pathData`), then draw the line drawable tinted over it. The drop spans the drawable top to bottom, so `level` 0..1 maps to
   the box as it does now.
2. **Size wedge** (`StripMarks.size`): use `ic_jb_wedge_up`: draw it at about 30 % ink, then again in full ink clipped from the
   **bottom** up to `wedgeFill(px)`, with the size number beside it (his note). Keep its 16 : 22 shape; do not stretch it.
3. **Colour button** (`StripMarks.palette`): works as it is. Nicer: outline with a 1.5 dp stroke round the same shape instead of
   the scaled copy, which lets a sliver of outline show inside the thumb hole.
4. **Swash**: leave about 6 dp more room after the words than before them; the tail is the right-hand end.
5. **Underline** (`BrushUnderline.draw`): treat `jb_underline` as a mask and fill it with the room gradient (as `ChosenMark`
   does); today it is drawn as it is, so it shows white.

**Redraws, for the icons lane:** [tasks/design/art1/redraw-picks.json](../design/art1/redraw-picks.json) holds his seven picks
as ready `"svg"` entries for [icons-build/picks.json](../design/icons-build/picks.json) (same drawable names; parts in paint
order; black cuts a hole, which is what `icons_to_android.py` reads). The check sheet drew each hand-over drawing beside the
page's drawing: they match. `ic_room_vislab` is not in it (he keeps today's). The icons lane swaps the seven entries in, runs
its converter and lands the seven drawables in `studiokit`; **this session did not touch `picks.json` or `studiokit`** (the
converter needs `skia-pathops`, which is not on this PC, and those files are the icons lane's).
**Done 12-05:** the icons lane built and landed the seven drawables (`dfffca7a7` on `joy-creator`). Checked here by drawing each
landed drawable beside its page drawing at 96 dp and at 24 dp off and chosen: all seven match, the radial ring's dots are round.
The builder merged the JoyBrush art into `claude/dazzling-poitras-7c7e21` and is wiring the drop, wedge and underline; the
art reaches `joy-creator` with that landing (this branch was not published there by itself).

**12-04, round 1 (Fable 5.2): the options page is built, nothing is in the app yet.**
[tasks/design/ART-1-art-options.html](../design/ART-1-art-options.html) (published artifact `MEzb3x5JeeLfBKujMgptai`), true size, one
scrolling picker beside live pieces, a copy-picks line. The drawings come from one source,
[tasks/design/art1/art.js](../design/art1/art.js), which the export to SVG masters and Android drawables will read too.

- **Brush icons, 15** (the app's real shelf kinds from `BrushShelf.Kind`: Mine, Pencils, Inks, Markers, Paint, Watercolour, Oils,
  Airbrush, Smudge, Fill, Erasers, Imported, Unibrush, plus Import and New), each in **four directions**: Line, Cut-out, Two-weight,
  Close-up. One idea ties them: the tip, tilted as held, over its mark, and every mark follows the same stroke (it dips under the
  tip and rises to the right). The big grid swaps single icons.
- **Menu icons, 8** (Brush, Pen, Tilt, Paint physics, Files, Layers, Screen, Look) in Line, Cut-out and Two-weight.
- **Chosen swash and dab**: four kinds (Dry brush, Loaded brush, Slanted pass, Knife scrape), four seeded variants each, as masks.
  Built from bristle bands, so the tail breaks up like paint; the middle stays solid under the words.
- **Colour button** (4 palettes), **water gauge** (4 drops, shown at the five steps at 24 and 18 dp and live), **size wedge** (4),
  **heading underline** (3).
- Shown: inverted on the dab, the brush button in black, white, grey, yellow, red and green with the contrast guard, on glass
  and on the paper.
- Checked by rendering (desktop width and 384 px wide). **Not checked on a phone**, and nothing is exported yet.

**For the builder (superseded by the 12-05 notes above):** three pieces need the art as a *mask*, not only as a tinted icon.
(1) Water gauge: today's code clips the water to the whole box once `ic_jb_drop` exists; it needs the drop's silhouette as the
clip (I will deliver `ic_jb_drop` as the outline and `ic_jb_drop_fill` as the silhouette). (2) Size wedge: the filled part should
be the art clipped from the left, not the built-in triangle. (3) Colour button: the paper-coloured outline reads best as a 1.5 dp
stroke round the same path; a scaled copy shifts the thumb hole. (4) Swash: leave about 6 dp more room after the words than
before them, because the tail is the ragged end.

**12-04, round 2 (Fable 5.2): the ICON-1 redraw bucket, as takes beside today's drawings.** The owner asked this session to
also take the icons lane's redraw list ([ICON-1](ICON-1_icons_rooms_tools_boards.md) §K "Redraw bucket for Fable 5.2"; the
"Icons" session was asked for it and had not answered, the card already carries it).
[tasks/design/ART-1-icon-redraws.html](../design/ART-1-icon-redraws.html) (published artifact `Xcoc4MKdWUCqgAqWYtaUD4`): each
of the eight icons at 24 dp off, 24 dp chosen (solid cyan tile, punched out), on paper and large, "Today" beside two or three
redraws, his picks shown together in place, a copy-picks line. Source:
[tasks/design/art1/redraw.js](../design/art1/redraw.js) (parts list per take: fills, strokes, cuts and dashes, ready for the
icons lane's flattener); today's drawings are copied in `art1/today.js` for the comparison only.

| Drawable | Brief (his note) | Takes |
|---|---|---|
| `ic_room_joybrush` | palette and brush combined | A Loading the brush · B Palette in front · C Brush first, small palette |
| `ic_room_studio` | film frame, top sprocket row as a clapper | A Clapper open · B Clapper shut · C Open, sprocket holes on the bar |
| `ic_room_vislab` | the eye, with a quarter-note stem | A Stem from the iris · B The eye as the note · C Short stem |
| `ic_make_paint` | Joybot, brush in hand; brush head has room | A Brush held high · B Peeking, big brush · C Painting a stroke |
| `ic_make_video` | the solid camera on three legs | A On three legs · B With a tripod head · C Tilted up |
| `ic_board_sprite` | hero plus expressions | A Hero beside his tiles · B Hero in his frame · C One sheet |
| `ic_board_animation` | cel stack, every frame and the peg line at one angle (today's drawable is the filmstrip) | A Cel stack, squared up · B Cels on the pegs, flat |
| `ic_tool_radial` | fewer lines between petals; one petal hollow; dotted ring; petal shapes unchanged | A Line only top and bottom · B Hollow petal, dotted ring · C One petal dotted |

The mini Joybot in these follows the owner's own flat face (`joybot_neutral`): egg body, ear pods, ring eyes, small smile,
belly port, hover rings. Checked by rendering (desktop and 384 px). **Not on a phone; nothing in `studiokit` touched; his
picks owed.** After his picks: SVG per pick for `tasks/design/icons-build/picks.json` and a rebuild by the icons lane's
converter (it needs `skia-pathops`, which runs in their cloud job, not on this PC).

Earlier:
First-pass drawings exist only on the options page (12-04, `64b170440`): 12 tip-and-mark icons, one long swash, one round dab, palette, drop, wedge. The owner: "Your icons are not bad", and wants a Fable 5.2 specialist for the real ones.

## Files and traps
- `tasks/design/JOYBRUSH-UI-options.html` (first pass); `joybrush-android/src/main/res/drawable/` (delivery).
- ICON-1 is the icons lane for rooms and tools: share one style; message it through `tasks/BOARD.md`.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- emulator screenshot pass of the JoyBrush tools and shelf ([shots](../screens/phone-sweep-20261208/rooms_1.jpg)): several previews on the **Unibrush** shelf are blank (Taper, Fade, Texture, Round, Chisel, Living). It may be the emulator's graphics; **check on the Note 9**.

**12-09 Note 9:** the Unibrush shelf draws every preview (Soft, Hard, Calligraphy, Taper, Fade, Texture, Round, Chisel, Living): [shot](../screens/phone-sweep-20261208/note9_unibrush_shelf.png). The blank ones on the emulator were its software GPU. Watercolour shelf: Water and Thirsty rows are blank by design of the brush ([shot](../screens/phone-sweep-20261208/note9_watercolour_shelf.png)); flag to the owner only if he expects a stroke there.

## 12-17 ART-c (jb-tools, 0bcab4b63)

The selection row's brush chip wears the shelf icon for the selected lines' brush kind (`ic_jb_cat_<kind>`, tinted with
the row's ink), as the strip's brush button does; the path icon stays the fallback. `SelectRowArtTest` (pixels, failing
first against a chip that still drew the path icon).
