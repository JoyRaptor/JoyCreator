# JB-maskselect: "Add mask" with paint selected

With paint selected, "Add mask" shows what is inside the selection and hides the rest. One Undo step, no new button, no
new words. With nothing selected it is as it was: the new mask shows everything.

## Way 1: a mark on the layer

A mask is saved as tiles, and a tile that is not there shows everything. "Hide the rest" therefore needs to say what a
missing tile means: `Layer.maskHides` (off: shows, on: hides). Tiles are written only where the selection has paint cover,
so the file stays small and the rest stays hidden when the page is made larger or someone draws far outside.

- The mark is written only when it is on, and only such a drawing is a version 19 file. Every other drawing stays what it
  is (18 or older), so an older app goes on opening it. When the last such mask goes, the version goes back to 18.
- Found while planning: `DOC_VERSION` is two things today, the newest file this app reads and the version every new
  drawing gets. Raised to 19 it would make EVERY new drawing unreadable for an older app. So `DOC_VERSION` stays 18 and a
  second number, `NEWEST_DOC_VERSION` = 19, says what can be read. Two landed tests name the newest one
  (`JbContentsStructureTest`, `ArchiveBoardCorpusTest`) and each need that one word changed.
- A version 19 file whose layers carry no mark is still opened; a mark in an older version, or without a mask, is refused.

## Every place that asks what a missing mask tile means

| Place | What changes |
|---|---|
| `core/doc/DocModel` | `Layer.maskHides`, `MASK_HIDES_DOC_VERSION`, `NEWEST_DOC_VERSION` |
| `core/doc/DocOps` | the checks above; `versionForWords` raises to 19 for a mark, and back to 18 without one |
| `core/doc/DocJson` | the newest version is what is not scanned for unknown keys |
| `core/layers/LayerStack` | `LayerState.maskHides`, `withMask(id, on, hides)`, `replay` |
| `core/paint/StepWords` | adding and deleting such a mask keep their words |
| `core/render/LayerMask` | `coverage` and `clipAlpha` take what a missing tile means |
| `core/render/RegionRenderer` | the mask of the layer and of the one it is clipped to (PNG, JPEG, WebP, PSD, ORA, SVG, Library picture, Studio) |
| `GlPaintEngine` | the store knows it; on the screen, merge down, flatten, the picture under a merge, clip bases; new tiles of a mask (stroke, fill, clear, board copies); its small picture; `applyStack`, `stack`, `documentForStack`, opening |
| `JbCanvasView` | `addMask` with the selection; opening and saving; a tap on paint; "the mask hides it here" before a paste |
| `CanvasSnapshot` | `withStack` and `merge` carry it |
| `FlattenPlan` | a flattened layer has neither mask nor mark |
| Duplicate | `LayerContentClone` copies the whole layer, and the engine's copy comes from the stack |
| The hairline of JB-maskaids | what lies round the tiles counts as hidden |

There is no "Invert mask" in the app, so nothing to do for it. "Clear" empties the layer, never the mask.

## Checks

Core: old drawings are written byte for byte as before; 19 only with the mark; refused when older or without a mask; the
older app's words for it. Renderer: the missing tile of a marked mask, of a layer and of a clip base. Emulator, by touch: a
band on a layer, a loop round part of it, "Add mask": the inside shows, the rest is hidden, one Undo and Redo; painting
light far outside shows the band there; every export equals the canvas; merge, flatten, duplicate, clip; left and opened
again; the page made larger; Earlier versions; the Library's picture.

## Settled with the coordinator

- Two numbers: `DOC_VERSION` stays 18 (what an ordinary drawing is written as), `NEWEST_DOC_VERSION` is 19 (what this app reads).
- "Add mask" ends the selection; one Undo takes the mask away and brings the selection back as it was.
- A drawing without such a mask is written byte for byte as before (`MaskHidesTest.aDrawingWithoutOneIsWrittenAsBefore`, the text
  taken from the app before this change). By nature only the zip's own times of saving differ.
- Deleting the mask, flattening or merging the layer makes the next save an 18 again; every earlier version and the copy for a
  restore keep the number of the save they are (`MaskHidesFileTest`).
