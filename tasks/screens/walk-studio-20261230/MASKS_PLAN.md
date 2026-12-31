# Masks by hand on the Note 9: the stacked walk, step by step

List: `tasks/specs/STATE_WALK_STUDIO.md` (rows STATE 289, 408; findings 2 and 7). The owner's case: the layer below shows through; layers above and blend modes still behave; timing unchanged; export matches preview; mask and picture move together when linked, apart when not; things over and under still move.
Emulator walk of the same by another session: `origin/surface/state-walk-masks` (7 test files). This one is by finger.

## The film (name it TEST mask walk)
A plain test video as the film. Three pictures on their own lanes, bottom to top: **under** (one colour, left of centre), **middle** (another colour, large; it gets the mask), **over** (small, overlapping the mask's edge). About 4 s.

## Steps
1. Build the stack. Note the film's length and each item's start and end.
2. Key a move on **under** and on **over** (two keys each). Play: both move.
3. Pick **middle**, open its drawer (tap, tap again), Mask tab, **Add a mask shape**. Note what a first-time person sees: does it cut a hole or show only the inside? Tick **Show only inside the box**.
4. Set Centre X, Centre Y, Width, Height. Judge the paused preview: is the mask visible while editing? (It should be: the emulator walk, StateWalkMaskPictureTest, proved that the preview shows a picture's mask as the film does.)
5. Put a blend mode on **over**. It must still mix with what is under it, inside and outside the mask.
6. Linked: turn **Move with the object** on; drag **middle**; the mask goes with it.
7. Not linked: turn it off; drag the picture (mask stays); then move the mask alone (picture stays).
8. **Key this shape at the playhead** at two times: the mask moves over the picture; under and over keep their own moves.
9. Play through. Then split **middle** and shorten one end. Film length and every other item's times unchanged; mask still right on both pieces.
10. Undo once, Redo once; say what each took back.
11. Leave to projects, reopen: mask, link setting, keys, blend still there.
12. Export. Screenshot the paused preview at about 0.5 s, 2 s, 3.5 s; take the film's frames at the same times on the PC; set side by side.

## Then the same short version on
A video overlay (double-tap opens its drawer), and an FX adjustment layer (pick it on its lane, then Adjust).

## Known gaps to confirm by hand, not to assume
No Mask tab for titles, sprites, visualizers, cards, documents or the main film's clips (finding 2).

## Test clip for the video's own sound (row STU-w-ownsound, after masks)
`app/src/androidTest/assets/player/colours_and_sound.mp4` (640x360, 8 s, has sound). Push it to `/sdcard/Joy Creator/` when the phone is back.
