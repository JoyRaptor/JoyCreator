# PREVIEW-1: a tiny preview beside every part, wherever one is listed or picked

**Milestone:** M1 (polish)  ·  **State:** 🔨 first four lists done, rest queued  ·  **Owner:** website lane (Sonnet), build queue job 7  ·  **Checked:** 2026-11-23 against `joy-creator`

## Why it matters (for the user)
The owner, 11-20, testing Avatar Studio: layer and part names from an artist's file are often unclear, so he orients by sight, not by
name. "It doesn't have to be big, just a small icon size... This should be something across the whole app. So anytime that I'm
picking a part, it should show me a little tiny preview of the part." A plain list of names is not acceptable.

## Done when
- [ ] Every list of layers, parts, pieces, looks or sprites, and every picker of one (masks, carried-by, pieces, looks), shows a small
      thumbnail to the left of the name, in every wing.
- [ ] A plain drop-down of part names anywhere becomes a sheet or chips with previews.
- [ ] A host check or test names each place so a new list cannot ship without a preview.
- [ ] STATE row (proof level, entry points); Joybot help: not needed (a look, not a feature).
- [ ] Looked at on the Note 9, one screenshot per room (the owner has not seen any of this).

## Where it stands (first look 11-23, to be verified room by room)
- **Avatar Studio web pilot:** the owner's source of the rule; `cards.mini(node, px)` and `cards.pickPart(...)` exist in `tools/avatarlab`.
  The phone room (AVA-1 slice 1) is a skeleton with no part lists yet: build its lists with previews from the start.
- **Studio timeline and layer rows:** `ui/faditor/layers/LayerRowRenderer` already draws thumbnails; check every kind (text, effect,
  adjustment, sprite, visualiser, PiP) really has one and not a blank square.
- **JoyBrush:** the layer column draws layer thumbnails (re-drawn after a stroke, `JoyBrushActivity`); board lists use
  `BoardRuntimeController.thumbnails`. Check the pickers: merge, mask target, copy-to-layer.
- **Studio pickers that name a layer or part** (`ObjectMenuSheet`, mask / carried-by choices, `TextAnimPickerPopover`, effect and look pickers):
  suspected plain lists; the effect picker's swatches are STU-6.
- **SpriteLab** cell and animation lists (`SpriteSheetEditorActivity`, `SequenceImportDialog`, `JoyBrushBoardImportActivity`): check for cell thumbnails.
- **VisLab and TextLab:** parts and looks lists; TextLab looks already have WebP previews (T14-T17); VisLab parts (`KnobPanel`, room parts library): check.
- **Library, Space and asset browser** already show thumbnails (`AssetBrowserAdapter`, `RecordsAdapter`); not part of this sweep unless a list lacks one.

## What is left
- [ ] Inventory: for each room, list every list or picker of parts, and mark has-preview, blank, or name-only. Put the table here.
- [ ] One shared helper (a small view or `SheetKit` row builder) so every place draws its preview the same way; reuse what Studio already has.
- [ ] Convert the name-only places, smallest first; one commit per room.
- [ ] Host check, then a cloud build and a Note 9 look (phone work belongs to the end of the job; no phone attached means leave it written up as owed).

## Specs, handoffs and evidence
- Owner rule 11-20 (memory `part-previews-everywhere`), related rule: every button gets a hover label ([HOVER-1](HOVER-1_hover_labels.md)).
- Queue: [BUILD_QUEUE](../BUILD_QUEUE.md) row 7.

## Files and traps
- Other lanes hold Avatar (`tools/avatarlab/**`, the avatar room), JoyBrush engine files and Studio's motion-blur files (BOARD): ask in the channel before touching.
- Thumbnails must be cheap: draw once, cache, never decode full-size media on the UI thread; keep the Note 9 smooth.

## 11-23 inventory (read-only scan of every room; file:line approximate) and first build

**Already have a preview:** Studio effect picker and effect cards (GL swatches), ease curves, text animation presets, image presets,
visualiser style carousel, lane items (video, image, sprite; **text lanes have none**), sprite palette chips, fonts (drawn in their own
face), SpriteLab cell film strip and animation presets, TextLab look chips, JoyBrush layer column, brush drawer, paper sheet, board frames.

**Name-only, ranked (the work list):**
1. Studio sprite sheet manager (`FaditorEditorActivity` ~43631): **done in this build.**
2. Avatar Studio part chips (`AvatarStudioActivity` `rebuildPartChips`): **done in this build.** Still name-only: add-part sheet list (~522), parent picker (~575), library avatars (~194) and the avatar manager (`FaditorEditorActivity` ~44513, wants the neutral bake).
3. VisLab sprite sheet chooser (`LookSheets.chooseSheet`): **done in this build.**
4. VisLab TextLab look chooser (`LookSheets.chooseTextLook`): **done in this build** (first frame from the TextLab preview cache).
5. VisLab look strip and Studio's VisLab style chips (`room/LookStrip`, `VisLabStyleTab`): colour dots only; want `StudioVis.previewFrame`. Not started.
6. VisLab parts shelf and layer rows (`KnobPanel` ~476, ~296): pills only. Not started.
7. Transition type and GL transition pickers (`FaditorEditorActivity` ~43388, ~43454): 26 transitions by name and category; wants a swatch like `FxSwatchRenderer`. Not started.
8. LUT and grade look pickers (`FilterBottomSheet`, `LutLibraryPanel`), built-in text styles (`TextStyleLibraryPanel`): not started.
9. Reactive and duck-under pickers (`FaditorEditorActivity` ~17469, ~17338): clip thumbnails exist in `LayerRowRenderer` providers. Not started.
10. JoyBrush Unibrush tip textures (`UnibrushHostController.kt` ~273): packaged grain PNGs exist; in JoyBrush's files, so left to its lane. Also text lanes in the Studio timeline, SpriteLab "other sheets" list (deliberately name-only), mask shape chips, blend modes, puppet pin chips, Avatar room stage tabs.

**Built (this branch, `claude/website-f86389`):** `ui/faditor/PartThumbs` (one place that draws the small square, 36 dp, cached, off the main
thread, blank placeholder so rows do not jump, stale rows ignored; `sheetCell`, `square`, `startOf`, `onRow`), used in four places above. Not
yet a host check naming each list. Cloud build run 45303840002 (defaultDebug, 11-23): green; the APK download was cut off, no phone attached. Not looked at on a phone.

**11-23 later:** the avatar library, add-part and parent pickers got previews too (`PartThumbs.listAdapter`), plus the host check
`tools/check_part_previews.py` (done files must keep using `PartThumbs`; the owed list is in the script and only shrinks). Cloud build
run 45309374777 on `0543b0c06`: green. Still owed: everything under "Not started" above, and one look on the Note 9 per room.

**11-23 night:** built-in text styles (drawn on "Aa") and the built-in transition type picker (a schematic glyph per type, `TransitionGlyphs`; the current type gets a tick) now have previews. Cloud build run 45313181581 on `0b74b1ad4`: green. **Left, with the reason each stays owed:** the 26 GL transitions (need a GPU render, like the effect swatches); LUT and grade pickers (need the `.cube` grade applied to a sample frame on the CPU; `LutManager.loadBitmap` layout untested, so not guessed); VisLab look strip and style chips, parts shelf and layer rows (`StudioVis` renders are GL-bound and keyed per item; the strip already shows five palette dots); reactive and duck-under pickers and text lanes (clip thumbnail providers live inside `EditorTimelineView`); Unibrush tips (JoyBrush's files); Avatar room stage tabs and the Studio avatar manager (the new room is another lane's). Phone look per room: owed (the Note 9 is held by the hover-labels lane).

**11-24:** colour grade swatches done: `effects/LutMath` (pure Java; the packed N x N*N layout `LutManager` makes), `effects/LutSwatches` (a fixed scene graded through the grade), wired into the grade chooser (`FilterBottomSheet`, a tick marks the grade in use) and the grades drawer list (`LutLibraryPanel`). A grade in a layout it does not know gets no picture rather than an ungraded one. Host test `tools/jvm-harness/run-lutmath.sh`: 8 pass, and 3 of them fail when the lattice order is deliberately swapped. Cloud build run 45366270340 on `95c86b1f7`: green. Looked at on a phone: owed. Still owed: the 26 GL transitions, VisLab looks and parts, reactive and duck-under pickers, text lanes, Unibrush tips, avatar manager, Avatar room tabs.

**11-24 (later):** the audio-reactive target picker (which overlay clip the keyframes drive) shows each overlay's picture or video first frame (`PartThumbs.mediaFrame`, off the main thread, cached). The duck-under lane picker lists audio lanes, so it has nothing to show and stays names. Cloud build run 45367247733 on `d24d28cf2`: green; phone look owed. **Still owed, hard:** the 26 GL transitions (GPU render), VisLab look strip / style chips / parts shelf / layer rows (GL-bound, keyed renders), text lanes in the timeline, Unibrush tips (JoyBrush files), avatar manager in Studio and Avatar room tabs (other lane).

**11-24 (avatar manager):** Studio's avatar manager (project avatars and library avatars to insert) shows each avatar's neutral pose beside its name: `AvatarNeutralBaker.bakeNeutralPng` at 192 px to a cache file, run on the main thread because it builds a view, then decoded and deleted. Cloud build run 45369139584 on `b3dd866dd`: green; phone look owed. **Left:** the 26 GL transitions (GPU), VisLab look strip, style chips, parts shelf and layer rows (GL-bound), text lanes in the timeline, Unibrush tips (JoyBrush's files), the Avatar room's stage tabs (another lane's new room). Each needs either a GPU render or another lane's files.

**11-24 (GL transitions):** the 26-transition picker shows the real effect half way, taken from the middle frame of `GlTransitionCardBaker`'s strip (the same headless GL render the transition cards use; it needed no new GPU code). A row waits up to 30 s for its strip, since the baker is one queue. Cloud build run 45372434114 on `136fd70c4`: green; phone look owed (first open will bake the strips, so the pictures arrive a few at a time). **Left:** VisLab look strip, style chips, parts shelf and layer rows; text lanes in the timeline; Unibrush tips (JoyBrush's files); the Avatar room's stage tabs (another lane's new room).

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- emulator screenshot pass ([shots](../screens/phone-sweep-20261208/rooms_1.jpg)): TextLab, VisLab strip and Avatar draw. Studio's own pickers were not captured. Blank previews on JoyBrush's Unibrush shelf: see ART-1.

**12-10 (PRV-a, room-sweep worker, branch `claude/prv-a`):**
- **Studio text lanes:** a text item now shows the first one or two letters of its title, in the title's own typeface and colour, in a
  small square beside the T badge (`LayerRowRenderer.drawTextSample`). It rides the left edge on scroll like an image thumbnail and the
  label starts after it; dark letters get a light square. Nothing is allocated on the draw path.
- **VisLab look strip:** each look card shows a still of the look (40 dp tall, above its name; the colour stops stay). Stills are drawn
  one at a time through one StudioVis preview key (`LookStripPictures`), so the strip never holds a renderer per look, and are cached
  by the look's text. A look that does not answer in 5 s keeps its swatch.
- **Avatar room stage tabs:** already drew the waiting character's picture (`SceneRoom.castPic`, Avatar lane); the owed list was stale.
- **Unibrush tips:** JoyBrush's files, left to that lane. Studio's VisLab style chips still show colour dots (stays owed).
- Host check: `tools/check_part_previews.py` names the three new places by the call that draws them; owed 6 -> 4.
- **Owed after the rush:** a Note 9 look at a Studio project with two titles in different fonts, and at the VisLab strip (the strip is
  about 46 dp taller, which comes out of the look picture above it: judge whether that is too much).

**12-11 (VisLab + SpriteLab worker, 69bf80fa6):** Studio's VisLab **style chips** (the visualiser's Style tab) show a
still of each look, drawn by `LookStripPictures` (the strip's one shared renderer and cache), the name across the bottom
and a cyan ring on the chosen look; Classic stays a word. `tools/check_part_previews.py`: DONE (fails on the old file),
owed 4 -> 3. Emulator `vislab_knobfollow` now checks the stills (run 48834967641: 13 drawn, picture
`08_look_picked.png`). **Caution:** an earlier run of the same chip code (48831095122) got no stills at all and the
cause is not known (no log then; `LookStripPictures` now logs each still's outcome). Owed: the Note 9 look (PRV-a).

**12-11 later (VisLab + SpriteLab worker): real devices.** Note 9 queue 1036 and the Tab S8 (prv-a-previews-look2-any), from a TEST project the debug route `ExportDebugActivity --ez prv_look_fixture true --ez fixture_only true` makes and opens in Studio: VisLab's strip shows a still per look; the two title lanes show their first letters in their own font; the visualiser's Style chips show look stills (48 and 46 drawn, none failed). The drawer can open collapsed at MORE; the entry taps the grip, as the emulator script does. Open: the owner's call on whether the strip's extra height is too much; the Unibrush tips (JoyBrush lane).

**12-24 (jb-tools, 16d2803574): Unibrush tips.** The Unibrush editor and the settings of a brush that was brought in show the pictures
the brush is made of (tip, second tip, texture) as it prints them ([picture](../screens/second-tips-20261224/before_after.jpg)). PRV-a closed. Still the owner's to say: whether
VisLab's look strip, about 46 dp taller with its stills, takes too much from the picture above it.
