# Library previews audit (2026-12-02, job 14)

Code read: `LibraryThumbs`, `LibraryCardView`, `FolderReader`, `WorkReader`, `PartsReader`, `SupplyReader`, `CaptureReader`.
Rule: previews are made on demand and kept in memory or the app cache, never as files beside the user's work.

| Kind | Shows today | Should show | Still / moving | Source | State |
|---|---|---|---|---|---|
| Studio projects | Main video's frame (`WorkReader`) | Same | Still | Video frame via Glide | Done before |
| JoyBrush drawings | Drawing's thumb file | Same | Still | `thumbPath` | Done before |
| Sprite sheets (project, folder) | Loops frames (`SheetDrawable`) when the name has a grid, else still | Loop | Moving | Sheet bitmap | Done before |
| Sprite clips (sequences) | Loops up to 8 frames at the clip's fps (max 12) | Loop the frames | Moving | `frameUris` | Built by cloud job 20 run 47179100287, phone check owed |
| Avatar characters / bundles | First part sheet, still | Gentle idle | Moving | Rig parts | NOT done |
| Avatar scenes (.scene.json) | Glyph | Posed picture | Still | Scene render | NOT done |
| VisLab looks / TextLab looks | Glyph (TextLab keeps its own WebP previews elsewhere) | Rendered look with slow shimmer | Moving | TextLabPreviews | NOT done |
| Images | Glide thumbnail, sized to the tile | Same | Still | The file | Done before |
| Videos / recordings / exports | Frame at 1 s | Poster, plus a muted scrub loop on focus | Still now | Video | Poster done; loop NOT done |
| Audio | Glyph only | Waveform with a soft sweeping light | Moving | `AudioExtractor.generateWaveform` (disk-cached) + in-memory cache | **Built this job** |
| Fonts | "Aa" in the font | Font name in itself plus sample line | Still | Font file | **Improved this job** |
| Brushes | Glyph | Sample stroke on a paper | Still | Brush JSON | NOT done |
| Papers | Glyph | The paper texture/colour | Still | Paper JSON | NOT done |
| Packs / palettes / plugins | Glyph | Swatches / glyph | Still | Palette JSON | NOT done |
| Documents / other | Glyph | Glyph is fine | Still | - | n/a |

## No-clutter design
`LibraryPreviewPlan` (pure Java, tested): keys = hash of path + modified time + size + tile size, so a changed file gets a new key;
`evict` drops entries older than a maximum age, then least-recently-used until under a byte budget. Animation runs only while a
tile is visible (the drawable starts/stops with `setVisible`); reduced motion (animations off in system settings) slows the
sweep to a third and never leaves a tile blank.
