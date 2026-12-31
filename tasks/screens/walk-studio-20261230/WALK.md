# Studio walk by tasks/STATE.md, Note 9, 2026-12-30

State: masks and a video's own sound walked, on Note 9 build **e7d352d837** (Portal line). That build does not hold d90f395e37, so STU-cutframes and STU-fxencode are not run.

Walk list: tasks/specs/STATE_WALK_STUDIO.md. Order: masks (MASKS_PLAN.md), then a video clip's own sound, then the list in its order, five features per report.

| STATE feature | reachable | works alone | works stacked | preview = export | faults (step, screenshot) |
|---|---|---|---|---|---|
| Masks on a picture layer (289) | yes, but buried | yes | yes: under, over, blend, linked and not, split, undo/redo, reopen | yes (3 moments) | M1, M2, M9, M10, M20 |
| Layers draw in lane order (326) | yes | partly | new text and copies land underneath | yes | M14, M16 |
| Paint on a frame in JoyBrush (712) | buried | yes | yes | yes | M6, M7, M8 |
| Video overlay | **no** (asks for the whole phone) | not tested | not tested | not tested | M4 |
| A video's own sound (STU-w-ownsound) | yes | volume and mute yes | not stacked further | yes, measured | O1, O2 |

## Also owed when the phone is back (orchestrator, 12-30; rows STU-cutframes, STU-fxencode at d90f395e37)

Check first that the phone's build holds what these rows name; write its commit here.

1. STU-cutframes: `colours_and_sound.mp4` (picture changes every frame), split twice, export. Step the file frame by frame with ffmpeg: right after each cut, does the first picture stand still (about four pictures missing)? Pass or fault, with frames.
2. STU-fxencode: stained_glass, led_board, flag_wave, steamed_glass, one at a time on a clip, export each. Does it finish, and does the film show the effect? Pass or fault, with pictures.
- M1. Film made from 'TEST walk colours' (8 s, with sound). The strip's 'Image' button goes straight to Android's 'Complete action using' box; no Library or make-one. FAULT. Closed with Back. ([m04-add](m04-add.jpg))
- M2. Add > Add image offers Generate, Paint in JoyBrush, Paste, Files: no pick from the app's own Library. UNCLEAR. ([m07-addimg](m07-addimg.jpg))
- M3. Top pin 'Media browser' opens Android's folder access screen asking to allow access to the phone's first folder, not a browser of my pictures. UNCLEAR. Nothing allowed; closed with Back. (No picture: it shows the owner's name.)
- M4. Add > Video overlay (and so any video on top) also opens Android's folder access screen for the whole phone, while 'Add, Video clip' and New project use the app's own list. FAULT: no video overlay can be added without granting the whole phone. Closed with Back; nothing granted.
- M5. Add image > Paint on this frame in JoyBrush: the frame is there; a paint bucket tap made a yellow shape on a new layer. OK. ([m20-fill](m20-fill.jpg))
- M6. Pressed Android Back in JoyBrush: Studio returns with no new layer and no word; the painting is not brought in. (Checked again after 10 s.) FAULT unless another button does it. ([m21-back](m21-back.jpg))
- M7. The way back from JoyBrush is Joybot > Files > scroll > Export… > 'Back to Studio' at the bottom of the export list. FAULT (buried; nothing on the paint screen says Studio is waiting; Android Back throws the painting's way home away without a word). ([m33-export](m33-export.jpg))
- M8. Back to Studio: a new 'IMG' layer, 5 s, one undo step. FAULT: the layer is the whole frozen video frame with the paint on it, not just my paint, so it hides the moving film under it. ([m34-studio](m34-studio.jpg))
- M9. Picture drawer (tap the picture again): the Mask tab is off the right of the tab row; you must swipe the little icons sideways, and they have no names. UNCLEAR. ([m36-tabs](m36-tabs.jpg))
- M10. '+' adds a shape; by default it CUTS A HOLE (UNCLEAR: a mask is expected to show the inside). The open drawer reaches down over Undo and Play. The text at the top says the preview shows the whole image, yet the preview already shows the hole. FAULT (the text is wrong). ([m38-add](m38-add.jpg))
- M11. Ticked 'Show only inside the box', made the box tall, closed: the preview shows the picture only inside the box and the moving film around it. OK (preview does show a picture's mask). ([m41-close](m41-close.jpg))
- M12. Not linked: dragged the picture right; the picture moves, the mask stays where it was, things under keep playing. OK. ([m42-unlinked](m42-unlinked.jpg))
- M13. Linked ('Move with the object'): dragging the picture takes the mask with it. OK. Undo takes the drag back in one step. The drawer reopens on Transform, not on Mask. ([m48-linked](m48-linked.jpg))
- M14. 'Text' added a text layer BELOW the picture layer: the new words are hidden behind it, with no word of why. FAULT. ([m53-tabs](m53-tabs.jpg))
- M15. Held the text lane's head > 'Move up': the words are now over the masked picture and show. OK. Text has no Blend mode tab, so a second picture is used for blend. ([m56-up](m56-up.jpg))
- M16. Duplicate put the copy UNDER the original, where it cannot be seen. FAULT (same as the text). ([m58-dup](m58-dup.jpg))
- M17. Blend 'Difference' on the copy above: inside the box the two identical pictures go black, outside untouched, text above unaffected: blend over a mask works. A notice 'Old layer order here, in the file too: a picture with a blend, mask or effect…' runs off the screen's width. UNCLEAR. ([m72-close](m72-close.jpg))
- M18. Split the masked picture at 2.1 s: two pieces, 2.1 s + 2.9 s; film still 8 s; other items unchanged; preview unchanged. OK. ([m77-split](m77-split.jpg))
- M19. Undo joined the pieces, Redo split them again. Left to the lobby, 'Carry on': all layers, split, mask, link and blend are there; the notice now fits: 'Old layer order here, in the file too: a picture with a blend, mask or effect.' OK. (The new-project film is named 'Untitled 21'.) ([m84-reopen](m84-reopen.jpg))
- M20. Export (8 s). Frames at 0, 2.1 and 3.5 s against the paused preview: the same (mean difference 2 to 3 levels of 255, the handles aside). Left preview, right film: mask-preview-vs-export.jpg. OK.
- M21. The video's own sound is in the film at the source's levels at six moments (within 0.3 dB). OK.
- O1. Video clip's own sound: Volume button on the film strip, slider to 53%. Export: every moment is 5.6 dB quieter (what 53% should be). OK. (Two exports of one film: 'Untitled 21.mp4' and 'Untitled 21 2.mp4'.) ([o03-half](o03-half.jpg))
- O2. Speaker button in Volume: 'Muted'. Export: the sound track is silent (-91 dB), 8 s. OK. (Fade, extract and replace of a video's own sound: not tested.) ([q05](q05.jpg))

## Faults, worst first

1. A video overlay cannot be added without giving the app the whole phone (M4).
2. A new text layer, and a duplicated layer, land under what is there and are invisible (M14, M16).
3. Painting a frame in JoyBrush brings back the whole frozen frame, which hides the moving film (M8).
4. The way back from that painting is Joybot > Files > Export > Back to Studio; Android Back drops it without a word (M6, M7).
5. 'Image' on the strip goes straight to an Android system box; no picture from the app's own Library (M1, M2).
6. The Mask tab says the preview shows the whole image; it does not, it shows the mask (M10, M11).
7. Mask tab is off the edge of an unnamed icon row, and the drawer forgets it (M9, M13).
8. A new mask cuts a hole until a box is ticked (M10); the open drawer covers Undo and Play (M10).
9. 'Media browser' opens Android's folder access screen (M3). A long notice runs off the screen (M17).

## Not run
Video overlay mask and FX layer mask; keyed mask; keyed moves on the neighbours; fade/extract/replace of a video's own sound; STU-cutframes; STU-fxencode; the rest of the list.

## Left on the phone
'TEST walk colours.mp4' (pushed by this walk), film 'Untitled 21' and its three exports, two 'Frame from Untitled 21' drawings. Media volume was found at 8 and set to 0.
- Build 7816ebe7f8 (own cloud build, without the Portal line) installed over the old app, 12-30 21:35.
- C1. STU-cutframes: film clip split at 2.5 and 5.0 s, exported: 240 frames, none repeated, and each frame after both cuts is the source's frame of the same number. PASS (nothing stands still, nothing missing).
- C2. STU-fxencode: Stained Glass, LED Board, Flag Wave, Steamed Glass, one at a time on the film clip: every export finished, 8 s, 240 frames, the effect in the film (four-effects-exported.jpg). PASS. Steamed Glass's drops sit in a visibly regular grid: a look for the art eye.
- D1. Drag up on the Volume tool: 140 %, one Undo step, All tools did not open. OK. The film clip's Volume panel has no Fade in / Fade out (only the slider). ([s04](s04.jpg))
- D2. Fade in and Fade out sliders in a sound's Volume panel (1.09 s each) on the demo song: the film fades up over the first second and down over the last. OK. ([s33](s33.jpg))
- D3. 'Replace' on the song opens our own chooser; a test click sound took its place with the same length and both fades; export holds the clicks, fading in and out; one Undo brought the song back. OK. ([s40](s40.jpg))
- D4. Tap just beside a cut: about 0.4 s right of it chooses the later clip, playhead at the tap, picture and chosen clip agree. OK. Within a finger's width of the cut (20-30 px) while the other clip is chosen nothing happens: its end handle takes the tap. UNCLEAR. ([s57](s57.jpg))
- D5. FX adjustment layer (Pixelate) over the masked, blended, split pictures and text: it landed UNDER the pictures (moved up by hand, three times); then preview = export at 0 and 3.3 s (mean difference 2 of 255; effect-over-mask-preview-vs-export.jpg). OK apart from where it lands.
- D6. Drag DOWN on the Opacity tool: picture to 84 %, one Undo step, All tools did not open, film the same as the preview (1-3 levels of 255). OK. (Dragging up at 100 % does nothing, as it should.) After the drag a white line lies across the top of the FILM row although the picture is what was changed: UNCLEAR. ([u05](u05.jpg))
- V1. 'Extract audio' on the film clip: the video's sound gets its own lane ('Extract from video'), the film is silenced, export level as the source (-12.7 dB both), not doubled. OK. ([v24](v24.jpg))
- V2. Fade in and out (1.09 s) on the extracted sound: the film fades up and down, the middle as the source. OK. A video's own sound gets fades only this way, after Extract audio; the film clip's Volume panel has none and does not say so: UNCLEAR. ([v30](v30.jpg))
- V3. 'Replace' on the extracted sound: our chooser; the demo song took its place. The extracted sound now shows under Your sounds as 'audio_1798690156301': UNCLEAR name. ([v38](v38.jpg))
- V4. 'Replace' on the film clip itself: tapped twice, waited 8 s, nothing opens and nothing is said. FAULT. ([v45](v45.jpg))
- V5. 'Extract audio' is still offered on the already-extracted (muted) clip and makes a second, muted copy on a new lane. FAULT (small). The first lane also kept the name 'Extract from video' after its sound was replaced by the demo song. UNCLEAR. ([v47](v47.jpg))
- L1 (row 77). Add > Video clip opens our own chooser; two films tapped are numbered 1, 2 and land in that order; 'Add 2 films'; one Undo step. OK. They went in BEFORE the film already there although the playhead stood 2 s into it (note). ([f9](f9.jpg))
- L2 (row 285). Held the first film clip and dragged it after the second: order changed, the exported 24 s film shows the new order, one Undo and Redo. OK. (A hold enters 'picked' mode, the drag moves it.)
- L3 (row 285). Dragged the first clip's end 2 s in: 6 s, the rest moved up, 22 s in all. OK. But the preview kept showing the first clip's picture with the playhead 0.17 s INTO the second clip, until the timeline was scrubbed (trim-stale-preview.jpg). FAULT (small).
- L4 (row 302). Speed 2x on the second clip: 8 s became 4 s, the film 22 -> 18 s, the clips after it moved up. OK. Again the preview kept the old picture until scrubbed. FAULT (same as L3).
- L5 (row 322). Split inside the sped-up clip: 1.8 s + 2.2 s, the film still 18 s. OK.
- L6 (row 302). Crop 1:1 on one clip: square in the preview, the same square in the film at 10.9 s (difference 1.6 of 255); film stays 18 s. OK. The tool then reads 'Free' although 1:1 was chosen: UNCLEAR. ([i8](i8.jpg))
