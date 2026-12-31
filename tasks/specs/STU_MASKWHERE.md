# STU-maskwhere: masks on the kinds that have none (2026-12-30)

Read from the code on joy-creator 9c194c652b, not run. Nothing here is built.

## Where masks are today

| Kind | Mask tab | Film | Preview |
|---|---|---|---|
| Picture | yes | the shader of `ImageBlendGlEffect` (a masked picture always goes there: `TextOverlayItem.wantsGlExport`) | the same shape maths in `FxPreviewTextureView` |
| Video overlay | yes | `PipFrameOverlay`, a Canvas clip (`MaskPathBuilder.beginMask` / `endMask`) | `OverlayVideoPreviewView`, the same Canvas clip |
| FX layer | yes | `AdjustmentLayerGlEffect`, the shader (limits where the effect lands) | `FxPreviewTextureView`, the same |

So two ways of cutting exist, and each is already used on both sides:

- **The Canvas clip** (`MaskPathBuilder`): for anything drawn with Android's Canvas.
- **The shader shape** (`MaskSdf`): for anything drawn by the GPU chain.

A mask lives in the frame, not in the object (`beginMask(canvas, spec, linkPose, time, frameW, frameH, 0, 0)`), with
"Move with the object" as an option. That is why one cut around a draw call is enough for any kind.

The mask tab's note on a picture ("applied when you export") was untrue and is out (32a7b19416); `StudioMaskNoteTest`
(key `masknote`) holds it out.

## What each missing kind takes, smallest first

### 1. Titles, documents and cards: one mechanism, the data is already there

All three are a `TextOverlayItem`, which already stores a mask (`getCompositing()`), saves it and puts it in Undo.
`hasExportMask()` only counts it for a picture.

- **Film:** all three are drawn by one method, `CompositeExportOverlay.drawTextItem` (it branches to `drawDocItem` and
  to the card's frame). One Canvas clip around that method cuts all three.
- **Preview:** all three are child views of one layer, `overlay/TextOverlayLayer` (`TextBoxView`, `DocBoxView`, the
  card's frame view). One Canvas clip in that layer's `drawChild`, for a child whose object has a mask, cuts all three.
- **The tab:** the Mask tab of a picture's drawer, offered for these too (the drawer is the same one,
  `showTextOverlayEditor`).
- **Two places to watch:** a title that is drawn inside the GPU chain instead of as a view (a title under a blended
  object: `RigidTitleRaster`, and a title with motion blur) is made into a bitmap first; the clip goes around that
  drawing too, or such a title loses its mask in the preview. "Move with the object" stays off, as on a picture: a
  title's keys run on its own clock and a mask's on the film's.
- **Proof:** one test through the Mask tab for each of the three, alone and with a blend above, preview against film.

This is the smallest piece and gives three kinds at once.

**Built 12-30 (titles walked, documents and cards cut but not yet offered).** The cut is in the film
(`CompositeExportOverlay.drawTextItem`) and the editor (`TextOverlayLayer.drawChild`) for all three. A title that is
drawn in its lane as a quad (true layer order: `FxLivePreviewController.addTitleMotion`, the film's
`GlImageOverlayEffect.drawOrderedTitle`) takes its mask in the frame, as a picture's quad does, so what lies under a
masked title stays under it; a masked title under a blend in the old order is cut in `buildBelowBlendBitmap`. A masked
title is drawn sharp (no motion-blur tile). "Move with the object" works (the tab is the picture's own). The Mask tab is
in the title's drawer; one Undo step a drawer visit. Proof: `com.fadcam.looks.StateWalkMaskTitleTest` (cloud:
`avatar-emu <ref> com.fadcam.looks.StateWalkMaskTitleTest`), 2 of 2: alone, going along with the title, and in a stack
(a moving picture under, a Multiply picture over), masked preview as it should be and film against preview under 1%;
it failed before ("the drawer has no Mask"). **Left of this piece:** the Mask tab in a document's and a card's drawer
(`overlayMaskTab` is ready; two lines each in `showDocumentDrawer` and `showCardDrawer`) with a walk of their own.

### 2. Sprites and visualizers: the same Canvas clip, but they cannot store a mask yet

`SpriteOverlayItem` and `WaveformOverlayInstance` have no mask field.

- **Data first:** a mask on each (the same `CompositingSpec`), saved and read with the film, copied on duplicate, in
  the Undo snapshot of each.
- **Film:** both are drawn on the Canvas pass of `CompositeExportOverlay`; one clip around each draw. A blended sprite
  or visualizer leaves that pass for `SpriteBlendGlEffect` / `VisualizerBlendGlEffect`. The sprite one draws the
  sprite into a bitmap with a Canvas before the GPU blends it, so the clip goes around that drawing and no shader
  changes; the visualizer one is believed to do the same and is to be read before starting.
- **Preview:** `SpriteOverlayView.onDraw` and `WaveformOverlayView.onDraw`, the same clip; and the same for their
  blended form inside the GPU chain.
- **The tab:** a Mask tab in each drawer.
- **Proof:** as above, plus one saved-and-reopened check each, since the data is new.

About twice piece 1 for two kinds, most of it the storing.

### 3. Main clips: the shader, and the preview half waits for a file

A `Clip` already stores a mask (a video overlay is a `Clip`), so nothing new is saved.

- **Film:** a new step in `ClipPicture.effects`, after the clip's effect cards and before its place on the canvas, that
  makes the clip see-through outside the shape with `MaskSdf` (the shader text an FX layer already uses). Because
  `ClipPicture` is one list for the film, for transitions in the film and for transitions in the editor, those follow.
- **Preview:** the same step in the main-clip part of `FxPreviewTextureView`, and a line in
  `FxLivePreviewController` so a film with a masked main clip is drawn by the GPU chain at all (as a placed clip is).
  That file is held by another lane today.
- **The tab:** a Mask tab in the main clip's drawer.
- **What the person sees:** nothing lies under the main track, so a masked main clip shows black around the shape.
  It only pays off with "clip in front" or as a shaped frame. Worth asking the owner before building.

### Not in the list but the same answer

A timer is a `TextOverlayItem` and comes with piece 1. A Wikipedia card's parts are ordinary titles and pictures: the
pictures have masks today, the titles get them with piece 1.

**Built 12-31 (the owner, 12-30: go, black where the clip is cut away).** Film: `export/ClipMaskExportEffect`, one step
of `ClipPicture.effects` after the clip's place and before its fade. Editor: `FxPreviewTextureView.drawSpineMask` in the
same slot. The tab: Mask, after Sound, in the clip's drawer (`showMasterFxDrawer`); no "Move with the object" (the clip's
place keys run on its own clock, a mask's on the film's). Proof: `com.fadcam.looks.StateWalkMaskMainTest`, by the
drawer's own buttons: cut in the paused preview at three moments 0.0% wrong, one Undo step, film against preview 0.0%.
Not checked: a masked main clip inside a transition, with a crop, bent, or set in front of layers.

## The owner's rulings of 12-30, for every mask in Studio (built 12-31)

1. **A new mask shows only what is inside it.** The first shape added in the Mask tab ticks "Show only inside the
   box"; the hole is that one tick away. A saved mask keeps what it is. (Joybot's mask action already did this.)
2. **Outline** while the Mask tab is open: a white hairline (1 dp) edged in black along the mask's shape, so one of
   the two shows on anything. The owner's idea was a "difference" line; a Canvas blend cannot see the picture under
   it here (the GPU view is a surface of its own) and came out as a dim line, so this stands in for it.
3. **Hidden part, faint** while the Mask tab is open: what the mask hides is seen at a third of its strength.
4. Both are tick boxes in the tab with hover labels, on from the start, remembered across projects
   (`faditor_ui`: `mask_outline`, `mask_faint`). Neither is in the film or on screen once the tab is gone: the
   film never reads `tools/MaskAids`, and the faint floor is a uniform only the editor's own drawing writes.
5. Masks on main clips: see piece 3.

One class holds the aids, `tools/MaskAids`; the Mask tab switches them on and off as its view comes and goes.
Proof: `com.fadcam.looks.StateWalkMaskAidsTest` (red before): the default, both ticks, the faint part read from the
editor's picture, the outline read from the layer it is drawn on (100% of the rim ticked, 0% unticked), remembered,
gone with the drawer closed and in the film; a saved hole stays a hole and shows its inside faintly.
**Limits:** an effect layer has the outline only (its mask hides an effect, not an object). The faint part is not yet
drawn for a video overlay or a picture that the editor draws without the GPU chain (`OverlayVideoPreviewView`), nor for
a title under a blend in the old layer order; those show the outline alone.

## Order proposed

1 (titles, documents, cards), then 2 (sprites, visualizers), then ask about 3. Until 1 to 3 are built, STATE's row on
masks should name the three kinds that have them.
