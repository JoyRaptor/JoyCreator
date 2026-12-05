# ART-1: JoyBrush's art (brush-category icons, the chosen swash, strip shapes), drawn by a Fable 5.2 specialist

**Milestone:** M1  ·  **State:** 🟨 options page built 12-04; the owner's picks owed  ·  **Owner:** "JoyBrush art" (Claude Fable 5.2, `claude/zealous-kilby-c28641`)  ·  **Checked:** 2026-12-04 against `b6b3f5a72`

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
- [ ] Owner picks a direction for each family on the options page (his picks line in this card). **Page built 12-04; picks owed.**
- [ ] Vector drawables committed, named as above, each checked at 24 dp (icons) and at 32 dp tall (swash) in both normal and inverted states.
- [ ] UI-JBRAND card links them; STATE.md row when they ship in the app.

## Where it stands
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

**For the builder (UI-JBRAND), when the drawables land:** three pieces need the art as a *mask*, not only as a tinted icon.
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
