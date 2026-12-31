# STATE walk: JoyBrush (12-30)

The owner: "Whatever state says we have, the user should be able to do and have that feature work perfectly without interfering
with any other features." This page lists every JoyBrush feature [STATE](../STATE.md) claims, so each can be walked by finger on the
cloud emulator: from its button to the drawing and the exported picture, then stacked with other things. Read from joy-creator
`bb2d08bb2a`. Nothing was run for this page.

## How to read a line

- **STATE**: line number in `tasks/STATE.md` at that commit.
- **Way in**: the buttons as the code names them. `Strip` is the tool strip, `Drawer` the brush drawer (tap Brush, Smudge or Eraser
  again), `Joybot` the button top right (tap it: his chat, with the menu's eight tiles in it), `Tools` the guides button in the top bar,
  `Column` the layer column behind Layers, `Layer menu` a second tap on a layer, `Row` the actions over a selection, `More` the row's last
  button, `Export` is Joybot, Files, Export….
- **Works**: what a person must see.
- **Stacked with**: beside the **usual stack**, which every line gets: a painted layer over and one under it, the layer in Multiply and at
  half opacity, Undo and Redo, leave and reopen the drawing, then export the flat picture and hold it against the canvas.
- **Test**: an emulator test that does the whole task through the UI: goes in by the button, by finger, and judges the result with a
  verdict; when the task is a file, it checks the file too. Suites on the PC, bench runs (`jb_bench`, also on the emulator) and
  picture-only walks do not count. "none (near: X, lacks Y)" names the closest. **No test does the usual stack for any feature**; a test
  named here does the feature alone, and most judge the canvas only, not an export.
- A name ending in `Test` is a class in `app/src/androidTest`; the others are walks in `tools/cloud/emulator/scripts`.
- Pictures get into these walks by a debug door that stands in for the picker's answer. No walk picks a photo in the phone's own picker.

## Findings: claimed, but no way in

Since this was written (12-30): 1, 10 and 11 are mended and walked by `JoyBrushSmallFindsTest`, STATE says the right doors for 3 to 9,
and 2 stays as it is (the canvas always dims the rest; no switch).

1. **Open / Recent in JoyBrush's menu** (STATE 18, 737). No way in from the room: the menu's list of rows still names `files.recent`
   (`JbMenuGroups.kt:44`), but no such row is built. The drawings list is reached only from outside: the lobby, or by asking Joybot to go there
   (`LobbyFragment.java:3160`, `ChatPane.java:3855`).
2. **"Dim the rest while selecting" on or off** (STATE 742). No way in: the switch is never shown (`showDimRest` is false and nobody sets
   it, `SelectSettingsView.kt:38`). STATE says it waits until the canvas can dim. The canvas dims now, always, so the reason is out of date
   and a person cannot turn it off.

Doors that moved, so STATE sends people to the wrong place (the feature is still reachable). The ⋯ button is gone since 12-29:

3. **Watercolour: Wet sheet or In the layer** (STATE 728) is under Joybot, Look, Advanced.
4. **Paper fibres and Water detail** (STATE 729, 730) are under Joybot, Paint physics.
5. **Hidden layers on Flatten** (STATE 736) is under Joybot, Layers.
6. **Use this view as the Library picture** (STATE 738), **Open…** and the rest of the old headings (STATE 763) are under Joybot, Files.
7. **Pin parts for Avatar Studio** (STATE 713, "File menu") is now called **Puppet pins…**, under Joybot, Files.
8. **Pen buttons and Quick sketch** (STATE 781, 782) are under Joybot, Fingers and pen.
9. **Paper beside panels** on a tablet (STATE 824) is under Joybot, Screen.

Likely faults seen while reading (not run, so each needs a walk first):

10. **The paint bucket forgets its gradient after JoyBrush is reopened.** The saved choice is read only when the settings open or a gradient
    is laid (`JoyBrushActivity.kt:5938`, `5953`, `5972`). A tap on the bucket and the choice between plain and gradient look at the unread
    default, Solid (`JoyBrushActivity.kt:1656`, `6007`, `6009`). So a saved Linear fill lays plain colour until the bucket is held once.
    `jb_gradient` never reopens, so it cannot see this. The clone button does read its own first (`1673`).
11. **Flatten's question names a menu that is gone**: "change it later in the ⋯ menu" (`JoyBrushActivity.kt:2112`).

## Drawing, saving and coming back

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 16 | Draw, colour, erase, close, reopen | lobby, New drawing; Strip Brush, swatch, Eraser; Home | the drawing is as it was left | bucket, two layers | jbout_job_sketch; on three layers JoyBrushWalkPaintTest |
| 3, 1187, 1192 to 1194 | Autosave, and a crash or kill loses nothing | draw, then end the app | everything up to the last stroke is there | wet paint, a layer menu open | jbout_edges, jbmess_select; left right after a stroke JoyBrushWalkKeptTest |
| 383 | Saves big drawings without holding them in memory | many layers, Home | saved, reopened, same | 40 layers, lines | none (near: jb_bigline_big, bench) |
| 778 | Large drawings open in small steps | drawings list, a big one | paper first, then the picture; no freeze | photo page, many layers | none (near: jbout_huge, opens and paints, no wait measured) |
| 985 | A drawing that will not open is never lost | open a damaged one | Try again, New drawing, Close | a good drawing open before | none |
| 739 | Says in plain words why it would not open or save | full phone, damaged file | one sentence, no codes | leaving, coming back | none (near: jbout_full, a full phone only) |
| 1427 | Comes back at the same place after Android ends it | Home, app ended, back | same spot and zoom, same picture | cropped page, open selection | none (near: jbout_collage, no zoom check) |
| 297, 1427 | Earlier versions of a drawing | Joybot, Earlier versions… | the picked version is back | a kill in a stroke | none (near: jb_versions, does not judge the picture that comes back) |
| 18, 737 | Open / Recent inside JoyBrush | no way in (finding 1) | the list, newest first | paper pictures, lines | none |
| 737, 738 | Library picture of a drawing | Joybot, Files, Use this view as the Library picture | the list shows that view on its paper | zoomed in, dark paper | none |
| 763 | Open a file as a new drawing | Joybot, Files, Open… | a new drawing; the old one kept | a file that is no drawing | none |
| 763 | A rename reaches the file | drawings list, Rename | name in list, Library and file agree | the drawing is open | none (near: sharein_real_drawing) |
| 696 | New drawing from the lobby | lobby, New row, Drawing | an empty page at screen size | hold for sizes | none (near: jb_new_big_export, not from the lobby) |
| 1410 | New drawing at a size | Joybot, Files, New at size…; hold New | the page has that size | export has that size | none (near: jb_new_big_export, shows the sizes, picks none) |
| 1421 | "Draw, or start from a photo" | the words on an empty page | a tap opens photos; a stroke goes through | Undo to empty, Kids | jbstart (leaves the photos without one) |
| 1424 | Open a screen drawing | Joybot, Files, Open a screen drawing… | a copy with its layers and pages | damaged and big ones | ScreenDrawingInJoyBrushTest |
| 710 | A shared drawing opens | another app, Share, Open in JoyBrush | filed by its name and open | same one twice | sharein_real_drawing |
| 1410 | A shared picture is painted | another app, Share, Paint in JoyBrush | the picture on a page | leave by Home, recents | jbout_share_paint |
| 782 | Quick sketch from the lock screen | phone's note shortcut; Joybot, Fingers and pen | draws over the lock, stays locked | screen off | jb_lock_sketch |
| 787 | The screen stays on | draw, wait | no dimming | recording | none |
| 1097, 1348 | Zoom readout | pinch; tap the pill | percent shown; a tap gives 100% | turned page | jb_day1 |
| 1425 | A quick pinch shows the whole page | two fingers, quick | whole page, again: back | turned page, boards | jb_day1 |

## Brushes

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 764, 1211 | Curated and wish-list brushes | Drawer, Watercolour, Oils, Pencils, Unibrush | every brush paints its own mark | every shelf, small and huge | none (near: jb_hunt_*, bench) |
| 1215 | Webs and Chrome | Drawer, Unibrush | threads link near points | symmetry, SVG leaves them out and says so | none |
| 727, 732, 1195 | Watercolour, oil, pencil; water catches up; large washes | Drawer, stroke | paint shows at once, settles, no refusal | leave while wet | none (near: jb_hunt_kill, bench) |
| 728 | Wet sheet or In the layer | Joybot, Look, Advanced | both paint; the choice stays | an old drawing | none (near: jb_brd_wet) |
| 729 | Paper fibres | Joybot, Paint physics | water runs along the fibres | rough and smooth paper | none |
| 730, 1205 | Water detail and Paint detail, Fast | Joybot, Paint physics | quicker, same place and colour | switch in mid drawing | none |
| 1206 | Drip detail: Coarse while running | Joybot, Paint physics | tilted water runs quicker, settles the same | tilt pad, Undo while it runs | none |
| 731, 1201 | Painting on when the paint room is full | many realistic strokes | goes on; old paint keeps its look | Undo past the full point | none (near: jb_hunt_room, bench) |
| 135 | A pencil or oil is ready when picked | Drawer, pick, stroke | the first stroke starts at once | quick switching | none |
| 750, 786 | Oil crossings; palette knives 1, 2, 3 | Drawer, Oils | wet colour is pulled; knives lay and scrape | dry paint below | none (near: jb_hunt_paste0, bench) |
| 765 | Covers, Carries, Leans | hold an oil brush | each slider changes the stroke | Reset | none |
| 1216, 1218 | Oil picks up colour underneath | hold an oil brush, tick box | the stroke carries the ink's colour | off again; another layer below | none |
| 1217, 1218 | Keeps its water | hold a watercolour, tick box | the next stroke is drier; the drop refills | another brush between | none |
| 182 | Thinned oil on the settings stage | hold an oil brush, Thinner | the stage shows it wet | - | none |
| 751 | Pencils draw in any colour | Drawer, Pencils; swatch | the pencil is that colour | dark paper | none (near: jbout_job_sketch, one pencil) |
| 180 | Sponge | Drawer, Paint | pores build up | symmetry | none |
| 1366 | Realistic brushes on a mask | Layer menu, Add mask; paint | paint hides and shows | delete the mask | none (near: jbout_reorder, mask not judged) |
| 741 | Any brush on any layer | hide a layer, paint on it | the layer shows and takes the paint | mask, lock | none (near: jbout_edges, only noted) |
| 749 | Unibrush families | Drawer, Unibrush | stamps and picture lines paint | fast strokes | none |
| 128 | Push, Pinch, Bloat | Drawer, Smudge | paint is dragged, drawn in, swollen | a photo, a line | none (near: jb_everyday_collage, Push only) |
| 1425 | Highlighter | Drawer, Markers | words under it stay dark; black offers yellow | dark paper | jb_day2 |
| 733 | Hold Brush, Smudge or Eraser for settings | hold the button | that brush's settings | a drawer open | none (near: brush_drag, pictures only) |
| 777 | Drag the brush button | drag up, down; sideways onto the page | size live; the eyedropper takes a colour | strip at either edge | none (near: brush_drag, pictures only) |
| 735, 753, 754 | One brush editor | hold a brush in the Drawer | sliders change the test stroke; Reset; ✕ | leave and reopen | none (near: brush_editor, pictures only) |
| 752, 785 | The live test stroke | hold a brush | it redraws for each slider | every kind of brush | none |
| 734 | Hover outline | hover the pen | size and lean show | zoom | none (the emulator's pen walks do not hover) |
| 740 | Bring in brushes | Drawer, Import… | on the Imported shelf, once | sets of 200, a kill | jb_brush_import_picker |
| 740 | Find, star and remove imported brushes | Drawer, Find a brush, ★, trash | found, in Mine, gone, back by Undo | 500 brushes | jb_arrive_find, jb_arrive_hunt |
| 1394 | A picture is said not to be a brush | Import…, a photo | plain words, nothing added | - | none (near: jb_brush_import_picker, the words are not read) |
| 710 | A brush from a pack | install the pack; Drawer | on the shelf, and paints | remove the pack | jbout_pack_brush |
| 175 | A line is kept when a palm lands | draw, rest the hand | whole line, cuts exact | very fast lines | none (near: jb_hand_bench, bench) |
| 177 | A resting hand | write with the hand down | no letter lost, page stays | Present, Kids | none (near: jb_rest_bench, bench) |
| 178 | Hold to make a clean shape | hold still at a stroke's end | clean line, circle, box; Undo gives the stroke | every kind of brush | none (near: jb_shape_hold, bench; jb_arrow is the arrow only) |
| 1425 | An arrow held becomes a clean one | draw it, hold | even head; Undo gives the hand's | lines off | jb_arrow |

## Colour, fill, clone and words

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 16 | The colour picked is the colour painted | recent colours; drag the swatch for the eyedropper | same number on the page and in the export | dark, light, see-through layer | jbout_colour (recent colours, eyedropper); JoyBrushWalkColourTest (full picker, Cancel, wheel, eyedropper) |
| 701 | Colour sets | swatch, New colour set, +, hold a colour | made, filled, renamed, deleted, Undo | a set shared in | jbout_palette |
| 700 | Palettes from a folder or a pack | swatch, More colours… | the row is there and picks | pack removed | none (near: pack_paper_palette, no verdict) |
| 1366 | Paint bucket | Strip Bucket, tap in a shape | only the shape fills | gaps, soft edges, lines | jbout_job_sketch |
| 129 | Gradient fill | hold Bucket: Linear, Radial | runs along the drag; one Undo | close and reopen (finding 10); a selection | jb_gradient |
| 132 | Clone, Heal, Spot heal | Strip stamp; hold for settings | copies from the marked place; the spot goes | source on another layer | none (near: jb_clone, no Heal) |
| 133 | Words that stay editable | Strip T; again on that layer | words change in place, one Undo | resized, Flatten text | jb_text_edit |
| 779 | Words in a TitleScreen look | Strip T, a look, Place | the look's picture on its own layer | long words, reopen | none (near: jb_words, pictures only) |
| 780 | Own drawing as the letters | select paint, More, Text look…, Dress | the drawing wears the look; one Undo | several layers (refused in words) | none |

## Selection and editing

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 171, 742 | Select lines, move, delete | Strip Select, loop | box, moves, Undo brings back selected | off the page, a kill | jbmess_select |
| 742 | Resize, Nudge, Duplicate, Flip | Row | each does its one thing, one Undo | small screen, Column open | none (near: jb_action_row, flip only) |
| 171, 784 | Cut, Copy, Paste lines | More; Select settings, Paste | the same lines, also in another drawing | groups | none (near: select_bench, bench) |
| 171 | Bend | More, Bend | the net bends it | flip, then bend | none (near: jb_everyday_collage, a picture, not lines) |
| 742 | Dim the rest, on or off | no way in (finding 2) | the rest is full or faded | every layer | none (near: jb_day8 sees it faded) |
| 172 | Join, Smooth, Move to layer | More | one line; smooth to straight; on that layer | closed loops, locked layer | none |
| 176 | Hurried editing, groups | Select all lines; More, Group | back as it was after Undo | group in a group | none (near: jbmess_lines, no group) |
| 755 | Line erasers: Whole, Trim, Part | Drawer, Erasers | line, to the crossing, or the part goes | paint under it | none |
| 748 | Smudge only the touched piece; Slice | Smudge over a line; Drawer, Erasers | ends stay lines | Undo | none |
| 756 | Same colour, Same brush | More | all alike lines are picked | locked lines | none |
| 783 | Swap the brush of lines | Row, Brush | they redraw with it | brushes that make paint | none (near: jbmess_lines) |
| 183 | Edit a very large soft line | select a page-wide airbrush line, recolour | no refusal | move, resize | none |
| 743, 190, 777 | Brush makes lines | hold a brush; Joybot, Brush | strokes are lines or paint as set | each brush remembers | none |
| 757 | The lines mark | look at Strip and Column | the mark tells the truth | switch the setting | none |
| 181 | Fill pen makes lines | Drawer, Fill | tap inside picks it, recolours | holes | none |
| 191, 744, 1196 to 1198 | Watercolour lines | Drawer, Watercolour, lines on | edited line keeps its wash | move, recolour | none (near: jb_hunt_erase, bench) |
| 136, 745 | Pencil and oil among lines | lines, then pencil, on one layer | order kept, lines editable | erase, reopen | none |
| 173, 1425 | Select paint, move, delete, over several layers | Select, loop, Every layer | moves together, one Undo | hidden layer | jb_day8 (two photos); JoyBrushWalkSelectTest (painted marks moved and turned) |
| 173, 1425 | Add to, cut from, turn round a paint selection | Add +, Cut −; More, Select the rest | exactly those pieces | Delete, Fill | jb_day3 |
| 1425 | Select by colour | Select settings, A tap selects by colour | that colour, as close as set | photo, every layer | jb_day3 |
| 173, 174 | Cut, Copy, Paste paint, to layer or drawing | More; Paste paint | lands to the pixel where it was | hidden, locked, clipped layer | none (near: jb_moves_bench, bench) |
| 174 | Drop a picture from another app | split screen, drag in | a new layer with it | - | none |
| 1425 | A tap picks up a picture; its own row | Select, tap a photo | right photo, row has Colour, Distort, Bend | two that overlap | jb_day1 |
| 1425 | A picture's copy on its own layer | Row, Duplicate | new layer, one Undo | setting off | jb_day1 |
| 130 | Photo adjustments | Row, Colour; More, Adjust colour | live, stays, Undo | paint selection, a layer | jb_adjust_distort |
| 1425 | Blur, Sharpen, Soft edge | the same panel | shows here and in the export | then Distort | none |
| 131 | Distort | Row or More, Distort corners | one corner moves, others stay | bend, a kill with the box open | jb_adjust_distort, jbout_collage |

## Layers, pictures and paper

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 736 | Hide, Lock, Clear | Layer menu | hidden, refuses paint in words, empty | Undo each | none (near: jbmess_lines, jbout_edges, parts) |
| 736 | Duplicate, Delete, Freeze, Flatten Lower | Layer menu | picture unchanged but for Delete | mask, clip | none (near: jbmess_layers, no Freeze or Flatten Lower verdict) |
| 736 | Flatten, asking about hidden layers | Layer menu, Flatten | keep or throw away as picked; Undo | Remember my choice (finding 11) | none |
| 736 | Clip to layer below | Layer menu | shows only on the paint below | reorder, merge | jbout_collage |
| 736 | A layer's Opacity | Layer menu, the Opacity slider | that layer is so faint, the rest as it was; one Undo | another order, merge, export | JoyBrushWalkStackTest |
| 736 | Reorder layers | Column, hold and drag | new order, Undo, reopen | clip, mask, while playing | jbout_reorder (the order); JoyBrushWalkStackTest (what covers what, export) |
| 127 | Merging keeps the picture | Layer menu, Merge down | same picture, or it asks first | all 27 blend modes | JoyBrushDailyMergeTest (whole layers); JoyBrushWalkStackTest (a see-through one). All 27 blend modes: merge_look, no UI |
| 126, 1410 | Bring in pictures | Joybot, Files; hold + in the Column | each on its layer, sharp | many, huge, sideways | none (near: jb_import_pictures, picker skipped) |
| 1410 | Paste a picture | Joybot, Files; hold + | on a new layer | empty clipboard | none (near: jb_import_pictures, by the debug door) |
| 1425 | From photos, or the camera | hold + | the photo on its layer | sideways photo | none (near: jb_day2, opens the picker and leaves) |
| 1425 | Crop or resize the page | Joybot, Files | smaller page, one Undo | boards, export size | none (near: jb_day2, crop only) |
| 758, 189, 774 | Papers, surfaces, tint | Column, Paper | page looks and feels it; export with or without | reopen, dark paper | none (near: jb_paper_decode, bench) |
| 758 | Flag a paper | Paper sheet, Keep | Only flagged shows them; kept | share my picks | none (near: paper_flags, no verdict) |
| 700 | Papers from a folder or pack | Paper sheet, at the end | paints, exports, found again | pack removed | none (near: pack_paper_palette, no verdict) |
| 824 | Tablet layer column and brush panel | wide screen, pull the Column out | names, opacity, buttons; panel stays | turn the tablet | none (near: jbwide_tab, panel only) |

## Guides and boards

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 761 | Grid, perspective, ruler, snap | Tools | the guide shows, strokes catch it, not exported | move, clear, zoom | none (near: jbrand, pictures only) |
| 766, 1210 | Symmetry and radial, also the Dry brush | Tools | every copy paints; one Undo | layers, lines, media brushes | none (near: jb_symmetry_pill, pictures only) |
| 1350, 1397 | Moving the symmetry line is one Undo | drag the line | one step | a stroke meanwhile | none (near: jb_leftovers, no verdict) |
| 184, 767 | Boards: make, size, move, lock | Tools, a board | stands where dragged; kept | overlap, turn, kill in a resize | jbout_boards |
| 185, 768 | Board previews, held layers, onion skin | onion button; hold a layer | only this board's frames | two boards | none |
| 186, 769 | Tile board | Tools, Tile board | strokes wrap; repeats show | lines, export | none (near: jb_hidden_taps, on and off) |
| 187, 770 | Sprite board, roll and swap | Tools, Sprite board | cells roll; swap once armed | Undo a swap | none (near: jb_boards_sweep, pictures only) |
| 707 | Document board | Tools, Document board | the page shows and scrolls; links work | file changed outside | jb_hidden_hold_doc |
| 762 | JoyBrush opens with a board ready | Joybot in the lobby, Create something | the right board and shape | each kind | none (near: bot7_create_tree) |
| 825 | A clip animates only its layer | Tools, Animation board, on another's layer | refused with the clip's name | two layers | none |
| 826 | When it ends: Loop, Ping-pong, Hold, Blank | the board's end chips | plays so, saved | Play all, GIF | none |
| 827 | Play all, Stop all | the board's play-all button; Boards… | each on its own clock; one tap stops | three clips that overlap | none |
| 828 | Overlapping clips, taps cycle | tap the overlap | the next clip is picked; pen still paints | locked clip | none |
| 829, 834 | Combine clips | board menu, Combine with… | one clip, retimed as it says; one Undo | different speeds | none |
| 830 | Flatten overlapping clips; merge on a frame | Layer menu, Flatten, Merge down | plain frames; other frames kept | playing (it must refuse) | none (near: merge_look, no UI) |
| 831 | Drag a clip by its edge | drag the edge | all drawings move; one Undo | locked clip | none |
| 832 | One drawing in two clips stays one | Boards, Frames…; frame menu, Link | an edit shows in both | move, reopen | none |
| 747 | Duplicate a frame, lines stay lines | hold +, Duplicate | the copy's lines can be edited | tween | none |
| 192, 746 | Tween to the next frame | frame menu, Tween to next frame | lines slide, also in GIF and Studio | recolour, hold | none |
| 1425 | Play only while held | board menu; hide the buttons | plays under the finger | lift, quick tap | jb_hidden_hold_doc |

## Export, sharing and other rooms

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 18, 788 | Flat picture as PNG | Export, Whole drawing, Flat picture | the file is the canvas | paper in or out | JoyBrushDailyExportTest (photo, words); JoyBrushWalkKeptTest (paint, rubbed, see-through, hidden; every kind of file) |
| 105, 788 | JPEG and WebP | Export, Export as JPEG or WebP | right kind, clear parts white | photo-size page | jb_jpeg_webp |
| 788, 1386 | Photoshop file | Export, Export as Photoshop (PSD) | layers, names, blends open elsewhere | masks, clip, words | none (near: jb_exp_plain, only that a file is there) |
| 788 | SVG of the lines | Export, Export as SVG | lines as drawn; what is left out is said | Webs, blends | none (near: jb_exports, bench) |
| 788 | Layered file (OpenRaster) | Export, Layered file | layers open elsewhere | hidden layers | none |
| 1410 | Into the Joy Creator folder | Export, Save into the Joy Creator folder | there with no save screen; Look, Show in Library | unticked | jb_folder_export |
| 105, 1427 | A cut-off export is cleared and said | end the app while it exports | cut file gone, told; whole one stays | same name twice | jb_export_killed |
| 188, 771 | Board, range or frame: GIF, PNG frames, sheet | the board's export button | right frames, order, timing | tween, clear paper | none (near: jb_small_board, opens the sheet) |
| 833 | Export Play all: Longest or Full loop | Boards…, Export Play all | all clips together; says when cut at 600 frames | ping-pong, hold | none |
| 104 | Share a picture | Joybot, Files, Share a picture… | the share sheet gets the picture | paper, big page | none (near: JoyBrushSendOutTest, by the room's own call) |
| 16 | Save a copy | Joybot, Files, Save a copy… | a file that opens the same | over an old copy | none |
| 773 | A board into an existing project | board export, Send to Studio, the project | one more layer there | the same twice | none (near: send_to_studio, no verdict) |
| 709 | A re-sent picture lands on its layer | Send to Studio again | same place, new picture | moved in Studio | none |
| 772 | Takes its paper only when nothing is under it | Send to Studio | paper in a new film, none over a film | Show or Hide the paper | none (near: jb_paper, pictures only) |
| 992 | A short animation is a film | Send to Studio, New project | plays at least 3 s | ping-pong | none (near: StudioShortAnimTest, no taps in JoyBrush) |
| 102 | Paint on a Studio frame and back | Studio Add image, Paint on this frame; Export, Back to Studio | new layer exactly over the frame | paint past the edge | none (near: paint_roundtrip, no verdict) |
| 712 | Paint a Studio picture and back | the picture's Paint tab; Export, Back to Studio | same place and size; one Undo | see-through, keyed moves | jb_looks_p026_p029 |
| 160, 1219 | Edit an Avatar part and back | Avatar, Edit in JoyBrush; Export, Back to Avatar | the part is the painting; one Undo | blank page | none (near: AvatarPartRoundTripTest, by the rooms' own calls) |
| 713 | A drawing becomes a character | Joybot, Files, Puppet pins… | opens in Avatar Studio; Menu goes back | sent twice, pins moved | jb_looks_p026_p029 |
| 713 | Other boards as mouths and face buttons | Puppet pins…, the board's chips | mouths and button work there | three boards | jb_character_board |
| 126, 1425 | Record a lecture, pause it | Joybot, Files, Record the screen… | pill with time; film in the Library with pen and voice | full phone, a call | none (near: jb_record_lecture, stops at Android's own question) |

## The room itself

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 1420 | Draw, Present, Kids | Joybot, Fingers and pen | each finger does as said; one Undo | every kind of brush, a pen | jbfinger, jbfinger_kids |
| 781 | Pen side button and remote | Joybot, Fingers and pen, Pen buttons | the picked trick happens | no clip picked | none (near: jb_pen_buttons, bench) |
| 134 | Hover labels on the canvas | pen or mouse over a box corner | says what it does | symmetry line, boards | none |
| 775 | Tilt pad and water drop | Joybot, Tilt; a watercolour in hand | there with paint that runs, away with ink | Phone or Manual | none (near: jb_edge, there and away, not the tilt) |
| 776 | Joybot's chat over the drawing | Joybot, on a wide screen | you can draw beside it; Back closes it first | turn the tablet | none (near: jbwide_tab) |

## Joybot in JoyBrush

He needs an AI service for most of these; a test uses a pretend one (`pretend_ai.py`) or his computer bridge, which is not a finger.

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 179 | He makes and tunes a brush | ask in JoyBrush | in the Drawer and in hand; Reset undoes | reopen | none (near: joybot_jb_hands, by the bridge) |
| 936 | He draws | ask for a layer and a circle | there, one Undo | your own strokes meanwhile | JoybotProductionTest (as part of a whole production) |
| 939 | Undo, guides, paper, Select, trace, Send to Studio | ask | the same as by hand | a selection up | none (near: joybot_jb_hands, by the bridge) |
| 942 | Vector logos | ask for a logo | lines you can reshape | SVG | none |
| 943 | Cut out a person | ask, with a photo | see-through person, photo unchanged | hearts round them | none (near: joybot_person, by the bridge) |
| 945 | Pictures in and out of a drawing | ask | the part saved; the picture on its layer | selection | none (near: joybot_jb_hands, by the bridge) |
| 946 | Send an animation on | ask | plays in Studio | tween | none (near: joybot_jb_hands, by the bridge) |
| 1341 | A picture from your drawing | picture request, Make it from my drawing | result on a new layer, one Undo | you kept drawing | none |
| 950 | He holds a step when the drawing changed | change a layer while he works | says so, does not overwrite | - | none (near: bot3c_jb_guard, asked by the debug door) |
| 889 | A stopped job carries on | end the app while he works | he offers to go on | - | none |

## Left out, and why

Tools, speed and fault notes with nothing to press: 143, 759, 760, 789 to 805, 835, 1186, 1188 to 1191, 1202 to 1204, 1207 to 1209, 1220 to
1223, and the capability table at 1246 to 1252 (its lines are above). Rooms of their own (Studio, MusicScape, TitleScreen, Sprite Lab,
Avatar, Capture, Library, Portal), except where they hand something to JoyBrush or take it back.
