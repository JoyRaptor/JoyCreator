# UI-JBRAND: JoyBrush on brand (every drawer, sheet, menu and picker in the house look)

**Milestone:** M1  ·  **State:** 🟡 most surfaces built with art placeholders (12-04); owner's phone look, ART-1's art and the toast/dialog bridge owed  ·  **Owner:** "JoyBrush on brand" lane (Claude Opus 5.5, `claude/dazzling-poitras-7c7e21`); art from [ART-1](ART-1_fable_joybrush_art.md)  ·  **Checked:** 2026-12-04

## Why it matters (for the user)
JoyBrush is the part of Joy Creator people draw in for hours. Today it looks like a different app from the rest: see-through black boxes, system font, stock Android dialogs and toasts. This job makes it look like the same studio as the pop-ups he locked, without making the drawing any less loud.

## The owner's picks (2026-12-04, verbatim)
`JOYBRUSH-UI picks: look=mix; panels=glass; edge-line=none; lift=soft; corners=round; title=plain; title-colour=room; paper-tooth=off; chosen=swash; chosen-colour=mine; brush-shelf=list; brush-rows=dark; row-fill=none; row-icons=grey; headings=mono; one-hand=off; buttons=text; on-off=tick; colour-button=pal; size-button=num; brush-button=icon; peek=peek; strip=match; selection=kit; messages=banner; type=house; joybot-corner=top`

Options page: [tasks/design/JOYBRUSH-UI-options.html](../design/JOYBRUSH-UI-options.html) (published artifact `6WYWAv3ou7ZJkrgs6YwzJv`). It shows the page values. The phone decides: "Some of these choices we may have to go back and revise once we see it on the actual phone."

## §K: locked rules

| Part | Rule |
|---|---|
| Panels | Graffiti on frosted glass (the pop-up wallpaper), the same on every drawer, sheet, menu, picker and card. No edge line. Corners round as today (card 14 dp, sheet 16 dp). |
| Lift | A soft shadow, very subtle (page: 3 dp down, 6 dp blur, 30 % black), drawn **outside** the panel only so it never darkens the glass. He spotted this in another app's brush menu and liked it. |
| Title | Plain words, house type (Archivo). No title tab in JoyBrush. |
| Type | Archivo + IBM Plex Sans + Plex Mono, as the rest of the app. |
| Headings | Mono caps (Plex Mono, wide tracking) by default. "Words on a brush underline" is a **Look setting** so he can see it on the phone. |
| Chosen | A **brush swash** behind the chosen item (chips, round group buttons, brush rows, shelf icons). The swash is an ART-1 asset. **Fallback:** a gradient pill with the words punched out, the locked pop-up kit's "chosen". Both are in the Look setting "Chosen style", so if the swash looks bad on the phone it is one tap to the gradient. |
| Chosen colour | His pick was "your brush colour", with a worry: "often the color selected is black or white". So: **the brush button** carries your colour (rule below). **Every other chosen thing** (chips, sliders, group buttons, swash) uses the JoyBrush gradient, indigo to blue, by default. "Your colour everywhere" is a Look setting marked trial, with the contrast guard below. It becomes a default only if the page's colour test (or the phone) shows it working. |
| Contrast guard | The same rule as the inverted icons up top. If the colour is too dark or too light for its icon or words, the icon/words invert (white on dark, black on light; WCAG contrast ≥ 3:1 for icons, 4.5:1 for words). If the colour is too close to the strip or panel behind it (contrast < 1.5:1, e.g. black on the dark strip), it gets a 1 dp drawer-ink ring so the shape still shows. For "your colour everywhere": a colour with little saturation (greys, black, white) falls back to the JoyBrush gradient for sliders and the swash, because a grey slider fill reads as switched off. |
| Brush shelf | Icons with names in a column. **Only the icon inverts** when chosen (in a disc), never the word. Icons are ART-1's: each shows the tool's tip, tilted as in use, over the mark it leaves. |
| Brush rows | A light stroke on the panel; the chosen row inverts to a light card with a dark stroke. |
| Menu rows | No fill, grey icons. (The pop-up kit's grey pills stay in the pop-up kit; JoyBrush menus are icon + words.) |
| Buttons | Plain words (his pick). Primary actions still read as primary: Done/Keep in the JoyBrush gradient as text colour. |
| On / off | Cyan tick box (house rule). |
| Colour button | A palette shape that takes the colour, with a paper-coloured outline so black and greys still read. |
| Size button | **A number** by default. **The wedge** (fills up as the size grows) is a Look setting he may make the default. |
| Brush button | **The brush's category icon** (ART-1), not a live stroke ("a preview that small will be nearly unreadable"). It sits on a disc of your current colour, with the contrast guard. When the brush changes category, the icon swaps. |
| Water gauge (watercolour) | The paint drop from the page becomes a **water gauge**, shown only while a watercolour brush is in hand, in the **top-right corner of the tilt pad**. The water inside the drop is the brush's water now: it sits at the brush's **Water** setting (dry, damp, wet, loaded, runny; `media.wetness`), and on brushes that give water up as they paint (**Water out**, `media.wet.waterPerMm`) it **goes down live during the stroke**, so you watch the brush dry. **Scrub it:** put a finger on the drop and drag down for a drier brush, up for a wetter one ("if I want to play with a dry brush, I would tap and drag down on it until it's at the level that I like"). The drag moves smoothly through the five steps and shows the step's name while you drag. Same drag feel as the size and opacity buttons. **Pen up refills it** to the set level (as the engine does today: every stroke starts at the set level), with a short rise so you see it happen. On the way, the drop leaves a **faint tick at the lowest point the stroke reached** for about two seconds, so you can read "that stroke looked good down to here" and scrub the start level to match (the owner's way of working, 12-04). Carry-over between strokes was evaluated and parked: [WATER-CARRY](WATER-CARRY_brush_water_between_strokes.md). |
| Tilt pad | **A soft rest circle** in the middle of the pad, the size of the puck and faint (a ring at about 20 % drawer ink), so you can line the puck up with level without it getting in the way. It replaces today's 1.5 dp dot; the half-way ring stays faint. **A discreet toggle on the pad** (small round button at its lower edge, label on hover/hold) switches between two modes. **It starts in Phone mode** (owner, 12-04). If the phone has no gravity sensor or gyro, it starts in **Manual** instead, and the toggle shows the kit's hatched "switched off for now" state with the hover label "This phone can't feel tilt". **Manual** (toggle on, cyan with the icon punched out): the white puck is where you put it and stays there; double-tap levels it (as today). **Phone** (toggle off, outlined): the puck **shows the phone's tilt** live, so it moves as you tip the phone. **Put a finger on the puck to override** the phone for as long as you hold it; **let go and the puck glides back** to where the phone's tilt puts it (a short ease, about 200 ms). This is the existing phone-tilt reading (`PaperTiltController`, "Flat is level" / "My hold is level") shown on the pad. While Phone mode is on, the screen does not turn (existing rule). The ⋯ menu's "Tilt pad" row still shows or hides the whole pad. With the pad hidden, "Tilt with phone" works as today without a readout. |
| Peek | While a finger is on a slider in brush settings, the sheet fades to the one slider so the drawing shows behind it. |
| Tool strip + layer column | **Very dark by default** (owner, 12-04): the panel glass at its darkest see-through, so the strip reads as near-black but the drawing still shows faintly. A **Look setting "Strip + layers backing"** offers **Glass** (the panels' frosted glass with the print), **Invisible** (no backing at all: each icon and word inverts black or white against whatever drawing is under it, as Concepts does and as JoyBrush's top icons already do; the chosen item keeps its swash or disc so it still reads) and **Pure black** (solid). |
| Edge line | None, and **no keyline anywhere**, pop-ups included (owner, 12-04). "Light-catch" (a glass edge lit from above) stays only as a Look setting at a **super subtle** strength ("I would really have to see it really super subtle, if at all"). Removable if it doesn't earn its place. |
| Selection pills | The same glass as the panels (replaces the paper-coloured pills). |
| Messages | Joybot's banner from the pop-up kit with a black-pill Undo, replacing the stock Android toast (about 48 calls in the module). |
| Stock dialogs | The seven stock AlertDialogs move into the pop-up kit (UI-DIALOGS), Joybot under the buttons. |
| Joybot's corner | Joybot takes the top-right corner. Tapping him from JoyBrush opens his panel with **the menu on top** and the chat under it with the ask box, so one tap gives both. The ⋯ button goes away; every ⋯ row is reachable from his panel. |
| Menu groups | The groups get **small descriptive icons** (ART-1) and clearer homes. Today's "Pen" holds only the tilt pad, which has nothing to do with the pen, and "Water" and "Drawing" don't say what's inside. The groups show as **icon tiles with a word under each, 4 to a row** (the chosen tile inverts, same rule as the shelf). **Brush** (brush icon): this brush's settings…, Brush makes lines. **Pen** (nib with a steadying wave): Stabilizer…, Smoothing, and the pen's pressure/tilt hearing when it moves here. **Tilt** (a tipped sheet with a drip): Tilt pad, Tilt with phone (flat / my hold is level). **Paint physics** (drop over a swirl; the owner kept the word, 12-04: "it sounds impressive and it is"): how paint behaves. Dry the wash now, Wash, Wash lifts, Paper grain in washes, Paper fibres, Water detail, and oil's and pencil's own behaviour rows as they arrive. **Files**: Save a copy…, Open…, Recent drawings…, Export…. **Layers**: Hidden layers on Flatten. **Screen** (panels icon): Paper beside panels. **Look**: the Look sheet below, with **Advanced** (engine switches) at its foot. Every row keeps its hover label. |
| X, Cancel and Done | **One rule** (owner's yes, 12-04). A **live** panel (changes apply as you make them: brush settings, Unibrush, paper, layer options) has **no Cancel** and closes with a **✓** at top right, never an ✕, because nothing is thrown away (Undo still takes changes back). A **draft** editor (changes wait for a decision: the falloff point editor, a new brush name) has **Cancel / Done** at the bottom and **no ✕ at all**. Tapping outside a draft editor counts as Cancel, and a toast offers Undo. The pop-up kit's bare ✕ (only where there is no No/Cancel) is unchanged. |

### Look settings (his playground, decided on the phone)
He wants every choice he is unsure about available as a setting, so he can live with it and drop any that turn out terrible: "if one setting is just absolutely terrible, we can remove it or hide it from the at launch." They go in one **Look** sheet reached from Joybot's menu (Advanced, beside the engine switches). Defaults first:

| Setting | Choices (default first) |
|---|---|
| Headings | Mono caps · Words on a brush underline |
| Chosen style | Brush swash · Gradient pill (fallback) |
| Chosen colour | JoyBrush gradient · Your brush colour everywhere (trial, guarded) |
| Size button | Number · Wedge |
| Strip + layers backing | Very dark · Glass · Invisible (icons invert against the drawing) · Pure black |
| Edge | None · Light-catch, super subtle (trial) |

Keep the old behaviour selectable where a rework replaces something he knew (house rule). Each setting is one row and needs no restart.

## Done when
- [ ] Every JoyBrush panel listed in the 12-04 inventory (34 surfaces) wears the glass, soft shadow, house type and chosen rules above, checked on the cloud emulator and seen by the owner on the Note 20.
- [ ] Joybot is in the top-right corner, and his panel opens with the menu on top and the chat under it; no ⋯ button left.
- [ ] Brush shelf, brush button and watercolour drop use ART-1's icons; the swash falls back to the gradient pill from the Look sheet.
- [x] Contrast guard proven with black, white, mid grey, yellow and two hues on the brush button (and on "your colour everywhere"). (`ContrastGuardTest`, 12-04; phone look owed.)
- [ ] X / Cancel / Done rule applied in every JoyBrush panel; no panel has ✕ and Cancel together.
- [x] Look sheet with the six settings, all live without restart. (12-04; owner pass owed.)
- [x] Stock toasts and stock dialogs gone from the JoyBrush module (UI-DIALOGS bridge, 12-05; `JbPopupsRoutingTest` guards it; the stock stand-in remains only for tests without the app).
- [ ] STATE.md row added (proof level + help mapping).

## Where it stands
Design only, 12-04. Options page round 2 (side picker, separate rows, new edges, icon shelf, colour/size buttons, new ideas) at `64b170440`; owner's picks above. The JoyBrush code today: `JbColors`/`jb_tokens`, `ChromeKit`, `Popovers` (card 14, sheet 16), `DrawerFill` (50 % see-through), `ToolStripView` (size dot, colour swatch, opacity gauge), `TiltPadView`, `BrushEditorHeader` (✕ = close, changes kept), 7 stock AlertDialogs and about 48 stock toasts.

## What is left
- [ ] 1. ART-1 delivers the brush-category icons, the menu-group icons, the swash (and round dab), the palette and drop shapes (Fable 5.2 session). **Drop them in by the names below: no code change needed.**
- [x] 2. Panel skin (12-04): `GlassPanel` (the shared see-through fill, the pop-up kit's graffiti at 30 %, a soft shadow 3 dp down / 6 dp blur / 30 % black drawn outside only, no keyline) on every `kit.surface` panel and the two wide-window docks; Popovers drop the elevation shadow; house type (`JbType`: Archivo titles, Plex Sans words, Plex Mono numbers); mono-caps headings or the brush underline; strip + layer column backing from the Look sheet (Very dark default, Glass, Invisible, Pure black). **Owed:** Invisible draws no backing but the strip's icons do not yet invert against the drawing (they keep drawer ink); Frost blur behind panels is unchanged.
- [x] 3. Chosen rules: `ChosenMark` (swash mask from ART-1, gradient pill / disc fallback, JoyBrush gradient or the guarded brush colour), `ContrastGuard` (white/black ink, 1 dp ring under 1.5:1, greys fall back to the gradient), used on the editor's group buttons, the shelf discs, Joybot's tiles and the brush button; sliders (`JbSlider`: brush settings, Unibrush, Paper) and Unibrush chips wear the chosen fill too (12-04, `JbSliderTest`). Live readings and focus rings stay cyan (state, not chosen).
- [x] 4. Brush drawer: the shelf is an icon column (icon over its name; only the icon inverts, in a disc); the chosen brush row inverts to a light card with a dark stroke (paper pictures keep their paper).
- [x] 5. Tool strip: the brush button is the category icon on a disc of your colour (guarded, ringed on the dark strip); size is a number (wedge in the Look sheet); the colour button is a palette with a paper-coloured outline and a thumb hole.
- [x] 6. Tilt pad: soft rest circle (20 % ink, puck size), Phone ⇄ Manual toggle at its lower edge (starts Phone; Manual and hatched "This phone can't feel tilt" without a sensor; Phone shows the phone's tilt; a finger overrides; release glides back in 200 ms; screen does not turn while Phone listens); water gauge in its top-right corner while a watercolour brush is in hand (sits at the Water step, falls live during the stroke from a read-only `MediaCanvas.liveWater`, refills on pen up with a 300 ms rise and a 2 s tick at the lowest point, scrub down drier / up wetter through the five steps with the step's name shown). **Owed:** Note 9 feel check (pen, tilt, live water fall): the phone was offline 12-04.
- [~] 7. X / Cancel / Done: live panels close with ✓ (brush editor and Unibrush header, brush dock on wide windows, Paper sheet); the falloff point editor is a draft with Cancel / Done and no ✕. A tap outside the point editor cancels it and the room's message bar offers Undo, which reopens it with the thrown-away edits (12-04; the bar moves to the dialog kit's banner with its bridge). Layer options: tick, no cross, checked on the Note 9 12-22 (757527cfc).
- [x] 8. Joybot's corner: Joybot is the top-right button; a tap opens his panel with eight icon tiles (Brush, Pen, Tilt, Paint physics, Files, Layers, Screen, Look; four a row; the chosen one inverts; the last one is remembered), the chosen group's rows under them, and an ask box at the foot that opens his chat with the words ready. The ⋯ button is gone; hold Joybot for the pen diagnostics. **12-10 (JBR-d, jb-tools):** his real chat now opens inside JoyBrush on a wide window (the app's RoomChat, a see-through panel over the drawing; Back closes it first); an upright phone keeps his own screen (K7). Device check passed: Note 9 queue 90, tablet queue 93 (91 found the Android 13 Back bug, fixed). **12-10 (JB-POPBACK):** the same bug held for every JoyBrush menu, panel and sheet (Back ended JoyBrush on Android 13+, which can lose an unsaved drawing); one `chrome/BackWatch` now holds Back for the chat and Popovers while one is open (PopoversBackTest failed first on 9ad27e10d; jb-android 817/0 on e9760ad24). Tablet check passed: queue 95 (Joybot's panel, then the Layers menu, each closed by Back with JoyBrush staying; with nothing open Back leaves).
- [x] 9. (12-05, dialog kit round 3) Messages and stock dialogs through the UI-DIALOGS kit via `chrome/JbPopups` (app side `ui/dialogkit/JoyBrushPopups`). JoyBrush's popovers and the export sheet stay tool panels in this card's glass. New JoyBrush code: `JbPopups.note(...)` / `JbPopups.ask(...)`, never `Toast` or `AlertDialog`.
- [~] 10. Look sheet (Joybot → Look → Look…): all six settings, one tap each to the next choice, live with no restart. **Owed:** owner phone pass; trim any setting he rules out. **Peek** built (12-04, `Peek`, `PeekTest`): holding a slider in brush settings or Unibrush fades the sheet to that row, which borrows the sheet's glass. On the Invisible strip backing the strip's marks now read the picture, black or white, as the top icons do (the layer column's cards keep their own backing).

### Art placeholders (ART-1 drops in by these names; looked up by name at run time in `JbArt`)
| Asset | Name(s) | Placeholder until then |
|---|---|---|
| Brush-category icons (shelf, brush button) | `ic_jb_cat_<kind>`: pencils, inks, markers, paint, watercolour, oils, airbrush, smudge, fill, erasers, imported, unibrush, plus `mine`, `import`, `new` (the app's real shelf kinds, `BrushShelf.Kind`) | the kind's first letter in Plex Mono (shelf); the plain brush icon (brush button) |
| Menu-group icons (Joybot's tiles) | `ic_jb_group_brush`, `_pen`, `_tilt`, `_paint`, `_files`, `_layers`, `_screen`, `_look` | one or two letters in Plex Mono |
| Chosen swash / dab (masks) | `jb_swash_1`..`jb_swash_4`, `jb_dab_1`..`jb_dab_4` | the gradient pill / gradient disc (also the Look sheet's fallback) |
| Palette colour button | `ic_jb_palette` | a drawn oval palette with a bite and a thumb hole |
| Water drop | `ic_jb_drop_fill` (the water is drawn through it) + `ic_jb_drop_line` (outline and graduations over it) | a drawn drop |
| Size wedge | `ic_jb_wedge_up` (upright, beside the number; Look: Size button → Wedge) | the same upright wedge drawn |
| Heading underline (trial) | `jb_underline` (a mask filled with the gradient) | a tapered gradient stroke |

**ART-1 delivered 12-05** (the owner's picks; [ART-1](ART-1_fable_joybrush_art.md) "round 3" has the table, the checks and the
five builder notes). In `joybrush-android/src/main/res/drawable/`, masters in `art/joybrush-ui/`:
- **Drop-in, no code change:** `ic_jb_cat_*` (16, with `all`), `ic_jb_group_*` (8), `jb_swash_1..4`, `jb_dab_1..4`, `ic_jb_palette`.
- **Need wiring, so they came under names today's code does not look up:** the water gauge as `ic_jb_drop_fill` (the
  water's clip) + `ic_jb_drop_line` (outline and graduations), and the size wedge as `ic_jb_wedge_up` (the owner's upright
  wedge: fills from the bottom, the number beside it). `ic_jb_drop` and `ic_jb_wedge` are deliberately absent, so the drawn
  placeholders stay until the wiring lands.
- **Drop-in but plain:** `jb_underline` shows white until `BrushUnderline` fills it with the gradient as a mask.
- **Owner, 12-05 (after seeing it in the app):** the strip's **Eraser and Smudge buttons take the new art** (`ic_jb_cat_erasers`, `ic_jb_cat_smudge`) instead of the `JbIcon` paths; the **colour button's hole must read as a hole**: `ic_jb_palette` has a bigger hole, and `ic_jb_palette_line` (outer outline only) is drawn over the colour in the same bounds instead of the scaled copy. **Select tool: he picked C, the rope lasso (12-05)**: `ic_jb_tool_select` on the strip in place of `JbIcon.SELECT`, old path kept as fallback and old choice. He then set the colour button's hole aside ("wasn't quite what I had in mind, so we'll just forget about that for now"): no more palette work until he says.
- **Wired 12-05** (`ArtWiringTest`, failing first on the old drawing): the water drawn through `ic_jb_drop_fill` under
  `ic_jb_drop_line`; the Look's Wedge is `ic_jb_wedge_up` at 30 % ink, full ink from the bottom up to the size, the number
  beside it (Number stays the default, so both readings of his words are one tap apart); `jb_underline` filled with the
  gradient through `JbArt.through`; the colour button is `ic_jb_palette` with a 1.5 dp paper ring round the shape; `ic_jb_palette_line`
  is not used (owner 12-05: the hole question is set aside until he says what he wants); chosen chips end their words at 80 % of the swash's width (`ChosenMark.BODY`; 6 dp let the last letter
  sit on the tail); the strip's Smudge, Eraser and Select wear `ic_jb_cat_smudge` / `ic_jb_cat_erasers` /
  `ic_jb_tool_select` (the rope lasso, his pick C), the path icons kept as the fallback. Left for the Select lane:
  the selection row's brush icon (`brushIcon`) is still a path icon.

## Specs, handoffs and evidence
- Build branch `claude/dazzling-poitras-7c7e21` (12-04); tests: `ContrastGuardTest`, `JbLookTest`, `TiltPadModelTest`, `WaterGaugeModelTest`, `JbMenuGroupsTest`, `StripMarksTest`; emulator script `tools/cloud/emulator/scripts/jbrand.sh`.
- Emulator run 47465696202 (12-04, 919ceccc4, phone + tablet): no crashes; phone upright and sideways: Joybot's panel (tiles + ask box), every group, Look sheet, strip backings, shelf, editor ✓, tilt pad Phone → Manual, gauge scrub. The chrome layer now keeps clear of the navigation bar even while it is hidden (before, sideways Joybot and the pad's toggle sat under it and took no taps). Tablet: panels and shelf fine; the script's tilt-pad steps go astray because the brush drawer stays docked there (script, not app).
- Note 9, 12-04 22:38-22:44 (b6b3f5a72, agent check, not the owner's look): lobby → JoyBrush → new drawing fine; Joybot's panel and Tilt group open; tilt pad Phone mode rests in the middle with the phone flat; a finger drag glides back on release; Manual (cyan toggle) keeps the puck where it was put, rest circle showing; brush shelf icon column and light chosen card as designed; watercolour shows the drop, and dragging it down set a drier step. Found: with the layer column open, the column showed through Joybot's see-through panel; panels now open beside the open column (4effa7e94). Temps: battery 31.0 → 30.5 °C, chip 34-37 → 38-43 °C.
- Still owed (needs a hand on the phone): Phone mode following a real tilt of the phone, and the drop falling during an S Pen watercolour stroke and refilling with the tick (a finger does not paint in this room).
- Options page: [tasks/design/JOYBRUSH-UI-options.html](../design/JOYBRUSH-UI-options.html).
- The pop-up kit it follows: [UI-DIALOGS](UI-DIALOGS_joybot_dialogs.md) §K.
- Art: [ART-1](ART-1_fable_joybrush_art.md).

## Files and traps
- `joybrush-android/.../chrome/` (ChromeKit, Popovers, ToolStripView, TiltPadView, BrushDrawerView, BrushSettingsView, UnibrushSettingsView, PaperSheetView, LayerColumnView, BrushEditorHeader) and `JoyBrushActivity.kt` (⋯ menu, tilt pad wiring, toasts). JoyBrush Lead and Codex hold the engine: check `tasks/BOARD.md` before touching these files.
- Blur costs: frosted glass needs API 31+; older Android gets the solid fallback with the art fading at the edge (locked in UI-DIALOGS).
- Drawers stay see-through, never opaque (standing ruling); the darkness slider's "pure black" end is the user's own choice.
- Media brushes: a chrome change must not drop media tiles mid-stroke. Run all 22 brushes against same-hour main after any change near the canvas window.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- emulator screenshot pass of canvas, shelf and Joybot panel ([shots](../screens/phone-sweep-20261208/rooms_1.jpg)): draws on brand; see ART-1 for the blank Unibrush previews. Note 9 still owed.
