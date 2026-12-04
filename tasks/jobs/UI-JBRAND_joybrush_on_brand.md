# UI-JBRAND: JoyBrush on brand (every drawer, sheet, menu and picker in the house look)

**Milestone:** M1  ·  **State:** ⬜ spec locked, nothing built  ·  **Owner:** open (JoyBrush lanes build; art from [ART-1](ART-1_fable_joybrush_art.md))  ·  **Checked:** 2026-12-04 against `5c40ca93a`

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
| Watercolour drop | The paint drop from the page is repurposed. When a watercolour brush is active, a drop sits in the **top-right corner of the tilt pad**. It fills and empties with the brush's wetness (the brush's existing Wet value). Drag it up or down to make the brush wetter or drier, as the size and opacity buttons drag. It is hidden for every other brush. |
| Tilt pad toggle | The tilt pad (M5.6) can optionally steer which way the paint runs. It gets a **discreet toggle** on the pad itself (small, beside the puck, label on hover/hold "Steer the run"). When off, the pad stays visible but its puck rests and the paper is level. The ⋯ menu's "Tilt pad" row still shows or hides the whole pad. |
| Peek | While a finger is on a slider in brush settings, the sheet fades to the one slider so the drawing shows behind it. |
| Tool strip + layer column | The same glass as the panels, with a **Look setting for darkness**: one slider from pure black (solid) to dark see-through to glass with the print. Default is glass. |
| Edge line | None. "Light-catch" (a glass edge lit from above) stays only as a Look setting at a **super subtle** strength ("I would really have to see it really super subtle, if at all"). Removable if it doesn't earn its place. |
| Selection pills | The same glass as the panels (replaces the paper-coloured pills). |
| Messages | Joybot's banner from the pop-up kit with a black-pill Undo, replacing the stock Android toast (about 48 calls in the module). |
| Stock dialogs | The seven stock AlertDialogs move into the pop-up kit (UI-DIALOGS), Joybot under the buttons. |
| Joybot's corner | Joybot takes the top-right corner. Tapping him from JoyBrush opens his panel with **the menu on top** (the menu's groups as a slanted row, that group's rows) and the chat under it with the ask box. One tap gives both. The ⋯ button goes away; every ⋯ row is reachable from his panel. |
| X, Cancel and Done | **One rule.** A **live** panel (changes apply as you make them: brush settings, Unibrush, paper, layer options) has **no Cancel** and closes with a **✓** at top right, never an ✕, because nothing is thrown away (Undo still takes changes back). A **draft** editor (changes wait for a decision: the falloff point editor, a new brush name) has **Cancel / Done** at the bottom and **no ✕ at all**. Tapping outside a draft editor counts as Cancel, and a toast offers Undo. The pop-up kit's bare ✕ (only where there is no No/Cancel) is unchanged. |

### Look settings (his playground, decided on the phone)
He wants every choice he is unsure about available as a setting, so he can live with it and drop any that turn out terrible: "if one setting is just absolutely terrible, we can remove it or hide it from the at launch." They go in one **Look** sheet reached from Joybot's menu (Advanced, beside the engine switches). Defaults first:

| Setting | Choices (default first) |
|---|---|
| Headings | Mono caps · Words on a brush underline |
| Chosen style | Brush swash · Gradient pill (fallback) |
| Chosen colour | JoyBrush gradient · Your brush colour everywhere (trial, guarded) |
| Size button | Number · Wedge |
| Strip + layers darkness | slider: Glass with the print … dark see-through … pure black |
| Edge | None · Light-catch, super subtle (trial) |

Keep the old behaviour selectable where a rework replaces something he knew (house rule). Each setting is one row and needs no restart.

## Done when
- [ ] Every JoyBrush panel listed in the 12-04 inventory (34 surfaces) wears the glass, soft shadow, house type and chosen rules above, checked on the cloud emulator and seen by the owner on the Note 20.
- [ ] Joybot is in the top-right corner, and his panel opens with the menu on top and the chat under it; no ⋯ button left.
- [ ] Brush shelf, brush button and watercolour drop use ART-1's icons; the swash falls back to the gradient pill from the Look sheet.
- [ ] Contrast guard proven with black, white, mid grey, yellow and two hues on the brush button (and on "your colour everywhere").
- [ ] X / Cancel / Done rule applied in every JoyBrush panel; no panel has ✕ and Cancel together.
- [ ] Look sheet with the six settings, all live without restart.
- [ ] Stock toasts and stock dialogs gone from the JoyBrush module (UI-DIALOGS bridge).
- [ ] STATE.md row added (proof level + help mapping).

## Where it stands
Design only, 12-04. Options page round 2 (side picker, separate rows, new edges, icon shelf, colour/size buttons, new ideas) at `64b170440`; owner's picks above. The JoyBrush code today: `JbColors`/`jb_tokens`, `ChromeKit`, `Popovers` (card 14, sheet 16), `DrawerFill` (50 % see-through), `ToolStripView` (size dot, colour swatch, opacity gauge), `TiltPadView`, `BrushEditorHeader` (✕ = close, changes kept), 7 stock AlertDialogs and about 48 stock toasts.

## What is left
- [ ] 1. ART-1 delivers the brush-category icons, the swash (and round dab), the palette and drop shapes (Fable 5.2 session).
- [ ] 2. Panel skin in `ChromeKit`/`Popovers`: glass + wallpaper + soft outside shadow, house type, mono headings; strip/column darkness setting.
- [ ] 3. Chosen rules: swash with the gradient fallback, the contrast guard, and the brush button on your colour.
- [ ] 4. Brush drawer: icon column shelf, inverted dark brush rows.
- [ ] 5. Tool strip: palette colour button, number size button (wedge setting), category-icon brush button.
- [ ] 6. Tilt pad: watercolour drop (fill = wetness, drag to change) and the discreet "steer the run" toggle.
- [ ] 7. X / Cancel / Done rule across the panels.
- [ ] 8. Joybot's corner: his panel with the menu on top (with the Joybot panel lanes; BOT-4/BOT-6 own his chat).
- [ ] 9. Messages and stock dialogs through the UI-DIALOGS kit (its JoyBrush bridge).
- [ ] 10. Look sheet; owner phone pass; trim any setting he rules out.

## Specs, handoffs and evidence
- Options page: [tasks/design/JOYBRUSH-UI-options.html](../design/JOYBRUSH-UI-options.html).
- The pop-up kit it follows: [UI-DIALOGS](UI-DIALOGS_joybot_dialogs.md) §K.
- Art: [ART-1](ART-1_fable_joybrush_art.md).

## Files and traps
- `joybrush-android/.../chrome/` (ChromeKit, Popovers, ToolStripView, TiltPadView, BrushDrawerView, BrushSettingsView, UnibrushSettingsView, PaperSheetView, LayerColumnView, BrushEditorHeader) and `JoyBrushActivity.kt` (⋯ menu, tilt pad wiring, toasts). JoyBrush Lead and Codex hold the engine: check `tasks/BOARD.md` before touching these files.
- Blur costs: frosted glass needs API 31+; older Android gets the solid fallback with the art fading at the edge (locked in UI-DIALOGS).
- Drawers stay see-through, never opaque (standing ruling); the darkness slider's "pure black" end is the user's own choice.
- Media brushes: a chrome change must not drop media tiles mid-stroke. Run all 22 brushes against same-hour main after any change near the canvas window.
