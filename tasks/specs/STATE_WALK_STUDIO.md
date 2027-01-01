# STATE walk: Studio (12-30)

The owner: "Whatever state says we have, the user should be able to do and have that feature work perfectly without interfering
with any other features." This page lists every Studio feature [STATE](../STATE.md) claims, so each can be walked by finger on the
cloud emulator: from its button to the film, then stacked with other things. Read from joy-creator `6fd3d8a2e6`. Nothing was run
for this page.

## How to read a line

- **STATE**: line number in `tasks/STATE.md` at that commit.
- **Way in**: the buttons as the code names them. `Strip` is the tool strip under the timeline, `Drawer` the object's drawer (tap an
  object to pick it, tap again or hold to open), `Ring` the box and pills on the picture, `Export` the sheet behind the top Export button.
- **Works**: what a person must see or hear.
- **Stacked with**: beside the **usual stack**, which every line gets: a layer over and one under it, a keyed move on it and on a
  neighbour, a cut and a length change, Undo and Redo, leave and reopen, then export and hold the film against the paused preview.
- **Test**: an emulator test that does the whole task through the UI: goes in by the button, judges the result with a verdict, and, when the
  feature reaches the film, makes the film too. Suites on the PC, bench probes and picture-only walks do not count. "none (near: X, lacks
  Y)" names the closest. **No test does the usual stack for any feature**; a test named here does the feature alone.
- A name ending in `Test` is a class in `app/src/androidTest`; the others are walks in `tools/cloud/emulator/scripts`.

## Findings: claimed, but no way in, or a way in that does nothing

1. **Bend on a main-track clip** (STATE 310, 313). MENDED 12-30 (STU-bendmain: a tap on a film clip now puts the handles on
   its picture, with the Bend pill; film and preview bend alike, `StudioBendMainTest`). As found: No way in: the main clip's box is made with `setBendAvailable(false)`
   (`enterSpineTransformMode`). STATE's title says "PiP + spine"; only the picture-in-picture half is there.
2. **Masks on sprites, visualizers, cards and documents** (STATE 289 says "Masks" with no limit). No way in: the Mask
   tab is built only for a picture layer, a title (12-30, walked: StateWalkMaskTitleTest), a main clip (12-31, walked:
   StateWalkMaskMainTest), a video overlay and an FX adjustment layer.
3. **Project menu, "Link selected" and "Unlink selected"** (title, then More). Both rows only show a line of words ("Pick target to link",
   "Unlinked"); nothing is linked or unlinked. The working door is the Link button. **Mended 12-30** (STU-linkmenu): both rows now do the work; test `StudioLinkMenuTest` (key `linkmenu`).

Doors that moved, so STATE sends people to the wrong place (the feature is still reachable):

4. **Studio Voice and Fix audio** (STATE 347, 424, 429) are said to be in the sound drawer's "Clean" tab. There is none: they are cards in **Effects**, under "Older
   clean-ups (kept to compare)", and Clean voice in the strip.
5. **Bold words in captions** (STATE 293) says "hold a word, Edit word, tick box". Nothing opens that box any more (`showWordEditDialog`
   has no caller); bold is the **B** chip in the word drawer.
6. **Gather, bundle out and bundle in** (STATE 979, 988) have one door: tap the project title, then More. The link button that also led there
   shows only when a file is missing.
7. **Not so: a mask on a picture does show while editing** (STATE 289). The mask walk (StateWalkMaskPictureTest, StateWalkMaskStackTest) proved
   that the preview shows it as the film does; the note that said otherwise is taken out. Stacks with an effect layer: STU-maskfx, STU-fxexport.
## Film, cuts and time

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 77 | Add a film with our own chooser | Strip Add, Video clip | the chosen films land in the tapped order | long and tall films | file_pick (choosing and adding) |
| 285 | Split, trim, reorder | Strip Split; drag a clip's end; hold a clip and drag | pieces meet, nothing lost, order as dropped | transitions, sounds, titles | StateWalkCutsTest: green |
| 97 | Every frame up to a cut is kept | Strip Split, then Export | the last frame before the cut shows, paused and in the film | speed, B-frame films | StateWalkCutFramesTest: the frames before a cut are all there; red after it, the film holds the first picture of each clip for 0.17 s and drops the next four (cloud emulator; a phone not looked at) |
| 286 | A tap exactly on a cut shows the later clip | tap the timeline on the cut | picture, chosen clip and film agree | transitions | StateWalkCutTapTest: green |
| 322 | Splits and saved trims keep the length | Strip Split on a sped-up clip | the project's length does not change | speed, loop | StateWalkSpeedCutTest: green, also for a film that is shorter than the project noted |
| 302 | Speed | Strip 1x | clip plays faster, gets shorter, film the same | sound, titles over it, loop | StateWalkSpeedTest: green |
| 302 | Zoom (crop to a part) and crop | Strip Crop, shape chips, Done | only the kept part shows, here and in the film | rotate, filters | StateWalkCropTest: green (a cropped clip, turned, showed a narrower part: STU-croprot) |
| 302 | Flip and rotate | Strip Flip, Strip Rotate | mirrored or turned, here and in the film | crop, corner pin | StateWalkTurnTest: green (Flip on a clip turned on its side mirrored the other way: STU-flipturn) |
| 373 | Loop, ping-pong, still | Strip Loop | the return leg plays backwards, also in the film | speed, motion blur, sound | StateWalkLoopTest, StateWalkPingPongTest, StateWalkStillTest: green (layers during a Still, and the frame it holds: STU-stilllayers). StateWalkStillPlayTest, StateWalkStillPauseTest: green (play goes on through a Still's hold, and can be paused inside it: STU-stillplay). StateWalkStillFirstTest: green (so does the first frame held before a clip: STU-stillfirst) |
| 1371 | A tap on a sped-up clip lands where pointed | tap the clip | the picture is the playhead's | loop | StateWalkFastTapTest: green |
| 99 | One line says what a length change moved | trim, speed, loop or delete | "Moved 1 layer...", Leave them, one Undo | every layer kind | StateWalkMovedLineTest, StateWalkPreviewAfterEditTest: green (the preview after a trim, a loop or a new speed left the playhead's frame: STU-prevblack) |
| 411 | Layers stay on their footage | any length change; Relink media | layers after it move with their footage | keys, groups | none (near: StudioEditBracketTest, by the editor's methods) |
| 367 | Landing line for trims and reorders | drag an end, drag a clip | the purple line stands where it will land | zoomed timeline | none (near: owed_captions_seam, owed_drag_seam) |
| 295, 1387 | Fade or trim many at once | Strip Select, pick, More, Fade selected or Trim selected | all change, one Undo | mixed kinds, locked lane | none (near: owed_studio_batch, menu only) |
| 360 | Fade several objects at once | the same | the same | pictures, sprites, sounds | none (near: owed_studio_batch) |
| 404 | Pick several and move them as one | Strip Select, tap or box; or hold | all move, one Undo | groups, a cut in the film | ux_grp_pick |
| 404 | Push everything after the playhead | the arrow tab beside the playhead's time | all later things move | sounds, marks | ux_grp_push_pile |
| 404 | Reach what is behind | hold a spot on the picture where things overlap | a list; the picked one is chosen | hidden and locked layers | ux_grp_push_pile |
| 404 | Keep things together, stitch a sound | drag one onto another; Together; tap the stitch | they move as one, nothing jumps | cuts, copies | ux_grp_drop, ux_grp_together (no film needed) |
| 398 | A pause holds | play button | clock and picture stand still | three sounds, loop | stu8_pause_holds (not a tap while play is starting) |
| 400 | A pause inside a transition holds | play button in a blend | stops part-way, goes on from there | shader blends | none (near: stu8_blend_pause) |
| 399 | The frame you pause on is the frame you get | play button; Export single frame | picture, playhead and saved frame are one | slow phone | StateWalkFrameTest: green in the middle of a clip; red just past a cut (5 of 6 pauses, cloud emulator run 52953494272): the earlier clip's picture stays while the playhead stands in the next clip |
| 401 | Exact frames while scrubbing | drag the timeline slowly | the exact frame shows | overlays, transitions | stu8_scrub_frame |
| 402 | Single frames by deep zoom | pinch the timeline in | each frame its own slice | speed | none (near: StudioFrameZoomTest, zooms by code) |
| 95 | Paused, every layer shows the playhead's moment | scrub, Undo, jump | small pictures and looks follow | past the film's end | none (near: StudioPausedPictureTest) |
| 998 | A paused film stays on its frame | add a title; Home and back | the same frame | blend, speed | none (near: studio_undo_frame, studio_home_frame) |
| 390 | Undo puts the preview on the right clip | Undo, Redo | right clip, playhead inside the film | slides | none (near: studio_cut_undo_frame, StudioUndoPreviewTest) |
| 393 | An edit made while paused shows at once | any drawer slider | the picture changes without a scrub | every tab | none |
| 995 | Go to time | Strip Move, the time box | 5, .5, 0:12.5, 90f all work; nonsense does nothing | - | studio_go_to_time |
| 375 | Preview timing equals export; one way of snapping | magnet (tap; hold for Snapping) | things catch edges, beats, each other | zoom, turned objects | none |
| 101 | A project of pictures only has a length | Add image in an empty project | black under it, length shown, plays | sound-only | none (near: picture_only, no verdict) |
| 711 | Picture-only films export in the picture's shape | Export | film has the preview's shape | photos of two shapes | nofilm_export |
| 320 | A sound-only project opens again | reopen it | opens, plays, keeps the change | - | none (near: StudioSoundOnlyTest) |
| 992 | A short animation arrives as a film | JoyBrush, Send to Studio, new project | plays at least 3 s, can be longer | ping-pong | none (near: StudioShortAnimTest, no film) |
| 993 | Start a film from photos | lobby Project, Start new project, Browse device | a photo stands 5 s on the main strip | photos and films | StudioNewFromPictureTest |
| 1404 | Shared files start a project | another app, Share to Joy Creator | files on their lanes | several kinds | none |
| 405 | A first film in few touches | lobby, new film | a shared film | song, title, trim | stfirst_beginner, stfirst_pro, stfirst_twomin |
| 970 | Start from a template | Start one, Start from a template | a new project with its own copies | twice the same | none (near: templates, no verdict) |
| 92, 999 | Long and in-pieces recordings open whole | Add, Video clip | opens without a freeze, full length | cuts | studio_fmp4_length (length); none for the freeze |
| 98 | A film the video chip refused comes back | scrub over the cut, Play | Play works again | 4K beside small | none (needs a real chip; StudioChipFullTest is for a phone) |
| 378 | An old screen recording is put right | add it; Fix a copy | in step; one Undo | edits already on it | none (OldRecordingTest is for a phone: ARM code) |
| 501 | Solid colour clip | Add, Solid colour | a one-colour clip fills the frame | chroma key over it | none |

## Transitions

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 300 | Transitions (built-in and shader) | Strip Transitions, a card; More effects | the blend plays the same here and in the film | titles, sound, speed | StateWalkTransitionTest, StateWalkTransitionEffectTest: green |
| 300 | Slide or squeeze, direction | double-tap the transition, its chips | in place, or squeezed | push, wipe | StateWalkTransitionTest: green |
| 301 | Own .glsl transitions from a folder | pin button, choose the folder; Strip Transitions, More effects | they stand at the end of the row and work in the film | broken file in the folder | none |
| 100 | Clips overlap at a transition | Strip Transitions; Settings, Clips overlap at transitions | shorter by the blend, layers keep their footage | older projects | SoundWalkTransitionTest: green for one crossfade of 1 s and a sound on a lane (the switch in Settings and older projects not walked; near: overlap_switch, seeded) |
| 321 | Sound, fades and length stay in step after transitions | Export | beep and picture together at the end | nine transitions, music | SoundWalkTransitionTest: green for one transition, each clip with its own pitch: length, no hole in the sound, the lane in step (nine transitions not walked; near: sound_sync, seeded) |
| 1351 | A blend keeps volume curve and fades | Strip Transitions between clips with keys | the curve is heard under the blend | muted clip | SoundWalkTransitionTest: red (STU-transfade), the second clip is silent for the whole blend, so its fade in is not heard; the first clip's level and fade out, and a muted clip, are right (volume keys not walked) |

## Layers, pictures and video overlays

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 287, 306 | Many layers, never two on one spot | Add; hold a lane's head, Move up, Move down | a new thing takes a free lane | full lanes | none (near: stu8g_lane_rule, seeded titles) |
| 326 | Layers draw in lane order | Strip Film shape, True layer order | preview and film in the same order | blend, mask, effect layer | none (near: MotionOrderParityTest, by code) |
| 403 | One Move tab: lane, time, line-up | Drawer, Move | up, down, Start here, End here, Line up; one Undo each | locked clip, several | stu8v_time_lineup, stu8v_line_up_many, p011_move_tabs |
| 1334 | Slide sprites, sounds and overlays in time | Drawer, Move | they slide, length kept | neighbours | stu8v_time_lineup (title and sound; not sprite or overlay) |
| 289 | **Masks** | Drawer of a picture, video overlay or FX layer, Mask, "+" | only the masked part shows; below shows through | blend, key, linked and not, keys | none (walked first: `surface/state-walk-masks`) |
| 290 | Chroma key | Drawer, Chroma key, on; Key colour | the colour is gone, below shows | mask, blend, solid colour | none (near: StateWalkStillKeyTest, a still on a layer, the key seeded, preview and film: STU-stillkey) |
| 291, 1361 | Luma key (Dark, Bright) | the same tab, Dark or Bright | dark or bright parts see-through | mask | none (near: luma_key_pip, no film) |
| 336 | Blend mode | Drawer, Blend | mixes with what is under it | mask, effects, order | none |
| 408 | Masked and blended overlays in true order | Drawer, Mask, Blend; Move | they keep their place in the stack | visualizer between | none |
| 323 | A video overlay exports as the editor shows it | Add, Video overlay; Export | same size, speed, brightness | after a transition, fps mix | StateWalkPipTest: green for place, size and picture; SoundWalkOverlaySoundTest: green for its sound, also after a transition (fps mix not walked) |
| 392 | Cutting an overlay or a sound keeps the right part | pick it, Strip Split; drag its ends | both pieces stay | volume keys | none (near: stu8_pip_cut, no film) |
| 372, 356 | Overlay sound; every overlay heard | Drawer, Include audio; Strip Sound | heard here as in the film | three overlays | SoundWalkOverlaySoundTest: green for one overlay in the film: as it came, half as loud, off by its drawer's button (three overlays and the preview's sound not walked) |
| 355 | Cleaned sound stays lined up; overlay sound follows fades | overlay's fade handles | sound fades with the picture | clean-up | SoundWalkOverlaySoundTest: green for both fades of its sound, by the drawer's Sound tab (clean-up and the fades of its picture not walked) |
| 315, 169 | Move, size, turn, pivot | Ring handles; Drawer, Transform | same place in the film | link, keys | StateWalkPipTest: green for a video overlay by hand (pivot not walked) |
| 334 | A turn by hand does not spin keys | Ring dial with keys on | turns the short way | typed 720 | none |
| 307 | Bend a picture | Ring, Bend pill | bends the same in the film | mask, effects | none (near: bend_shown, opens only) |
| 308, 489 | Bend a sprite | Ring, Bend pill | the same | frame changes, flip | none |
| 309, 1365 | Bend a title | Ring, Bend pill | the same | effects, corner pin | none (near: StateRowsLooksTest, bent by code) |
| 313 | Bend a video overlay | Ring, Bend pill | the same | mask; key says why not | none (near: PipBendGlTest, bench) |
| 310 | Bend a main clip | Tap the clip, Bend pill on its box (12-30) | bends the same in the film | placed clip; not yet: crop, transition, true layer order | StudioBendMainTest (emulator, by finger) |
| 312, 314, 1409 | Corner pin and box on sprites | Ring, hold a corner, Free | the corner follows the finger; film the same | flip, turn | none |
| 311 | Corner-pinned title with effects | the same on a title; Drawer, Effects | pinned in the film too | animation | none |
| 288, 407 | Keyframes and easing; keys stay put | the diamond; hold it for the curve | moves as keyed; a cut changes nothing | cut, trim, speed, Undo | StateWalkKeysTest: green (red before STU-splitjoin: near a cut of the film Split joined the film and left the chosen picture whole; StateWalkSplitLayersTest does it with a title, a picture, a video overlay and a sound); StateWalkMotionsTest: green for eleven more curves |
| 325 | Motion blur | Strip Motion blur; Drawer, Effects | fast things smear, here and in the film | ping-pong, layers | none (near: Motion...Test classes, by code) |
| 305 | FX adjustment layer | Add, FX adjustment layer | changes what is under it only | mask, blend, order | none |
| 328, 646 | Effects by picture; TitleScreen and MusicScape effects | Drawer or Strip Adjust, Add effect | the card's look shows, same in the film | several cards | StateWalkClipEffectTest: green for Invert and Duotone on a clip (TitleScreen and MusicScape effects not walked) |
| 338 | An effect shows while paused | Drawer, Effects, a slider | at once | key, blend | StateWalkClipEffectTest: green |
| 365 | An effect knob follows an object | effect card, follows, An object | the knob moves with it | keys | none (near: knobfollow_more, seeded, no film) |
| 648 | An effect slider follows the music | effect card, music row | flashes on the drum | no music there | none |
| 302 | Speed | Strip 1x | clip plays faster, gets shorter, film the same | sound, titles over it, loop | StateWalkSpeedTest: green | | 302 | Zoom (crop to a part) and crop | Strip Crop, shape chips, Done | only the kept part shows, here and in the film | rotate, filters | StateWalkCropTest: green (a cropped clip, turned, showed a narrower part: STU-croprot) | | 302 | Flip and rotate | Strip Flip, Strip Rotate | mirrored or turned, here and in the film | crop, corner pin | StateWalkTurnTest: green (Flip on a clip turned on its side mirrored the other way: STU-flipturn) | | 302 | Filters and colour | Strip Filter | the look shows, same in the film | copy to all, own preset | StateWalkFilterTest: green since STU-lookprev (d916d7e23b, run 53035282327). The other looks: paused, scrubbed and in the film, StateWalkLookTablesTest; playing, StateWalkLookPlayTest (a look that comes before its picture is counted there, not red: STU-looklag); cropped, a still, half strength, effect cards, StateWalkLookShapesTest; with the sliders, StateWalkLookOrderTest. After leaving and reopening: the sheet, StateWalkFilterAgainTest; the film, StateWalkFilterReopenTest | | 302 | Extract audio | Strip Extract audio | sound on its lane, clip quiet, in step | speed, cut | none (near: extract_audio_hand, no film) |
| 406 | Link by name | Link button, tap the parent, or Names | it follows; nothing jumps | groups, loops, cut | none (near: StudioNamesTest, no film) |
| 333 | Link to a pin of a bent sprite | the same, choose a pin | rides the pin | bend keys | none |
| 712 | Paint on a picture in JoyBrush | Drawer, Paint, Paint in JoyBrush, Back to Studio | the painting takes its place | mask, turn, blend | none |
| 102 | Paint on this frame | Add, Add image, Paint on this frame in JoyBrush | comes back as a layer that fits | crop, effects | none (near: paint_roundtrip, no verdict) |
| 1403, 1367 | Add image: Generate, Paste, Files | Add, Add image | a new layer at the playhead, one Undo | several files | none (near: studio_lanes, pictures only) |
| 397, 1362, 1405, 1408 | Name an item | Drawer's name or Rename | the name is on the timeline, one Undo | copy, relink list | none (near: StateRowsLooksTest, sound only) |
| 359, 340, 361 | Tap, hold, double-tap for the drawer | the object, on tape or picture | opens; a second double-tap closes | overlapping things | w1p009_double_tap |
| 395 | Tiles and drawer follow what you tap | tap another clip | its own values show | playing on | stu8_drawer_follow, stu8_small_drawers |
| 335 | Drawer switches are one Undo each | Drawer's header | one step | bypass | none (near: StudioDrawerToggleUndoTest, no picture judged) |
| 336 | Drawer edits are one Undo each | Mask, Chroma key, Blend | one step a visit | leaving mid-drag | none (near: StudioCompDrawerUndoTest, StudioVizSliderUndoTest) |

## Titles, cards, documents and slides

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 303, 167 | Titles and their animation, counters, timers | Strip Text; its motion button | moves the same in the film | links, keys, cut | StateWalkTitleMotionTest and StateWalkMotionsTest (eight more motions): green; StateWalkTimerTest and StateWalkTimerHandTest: green since STU-timerhand (run 53043305882): the title's drawer, tab Text, makes it a timer or counter; one that is there counts right in the preview, after a cut, reopened and in the film |
| 382 | Fit to width, letter case | Drawer, Text, the width and case chips | follows the box | long words | StateWalkTitleFitTest, StateWalkSmallCapsTest |
| 366, 1003 | Saved looks for text | Drawer, Text, Save look; tap it on another | whole look carried, one Undo | TitleScreen look | none (near: owed_look_apply, studio_saved_looks, no film) |
| 682, 716 | A title wears a TitleScreen look | Drawer, Text, the Look row | the look shows, same in the film | effects, animation | none |
| 370 | Look sliders on a title | Look row, Look sliders | redraws as it moves, one Undo a grab | - | none |
| 687 | Edit a title's look in TitleScreen | Look row, Edit in TitleScreen | the title wears the change | - | none |
| 1406 | A look in my own font | Look row, Letters, My font | the look with that font | missing font | none |
| 371 | A look with effects exports | as above, with Effects | film as preview | bend, pin | none |
| 409 | TitleScreen titles never flash plain words | play, scrub | never plain | cut | none |
| 972 | A title's style survives reopening | Text tab, leave, reopen | bold, case, shadow kept | Undo after | none |
| 990 | Arabic and Hebrew read right | Strip Text, Strip Captions | joined, right to left, same in the film | word by word | none (near: StudioCaptionsTest, by code) |
| 914, 915 | AI slides, copy a prompt and paste back | Add, AI slide, Copy slide prompt, Paste slide HTML | the slide plays in the film | cut, speed | none (near: hyg5b_rows, no film) |
| 368 | A slide as an object on top | the same, "An object on top" | moves and keys like an object | layers | none (near: owed_slide_assets, no film) |
| 80 | A card from an HTML file | double-tap a slide, the file icon | the page is the card after Apply | large file | none (near: StudioHtmlFileTest, no film) |
| 1430 | A card on top, changed by hand | tap, tap again, Card | words, style, picture, font; one Undo each | web pictures | none (near: StudioCardOnTopTest, no film) |
| 1431 | One tap picks a title or picture, the second opens its drawer | tap it, tap it again | the drawer opens, also on a small one and on its corner; a corner pulled still makes it bigger; a double tap changes nothing, and brings up a title's keyboard | double tap | StateWalkSmallTapTest: green (red before STU-smalltap: the handles took the tap, a slider in the drawer the second touch) |
| 79 | My online library | Slide code, My online library | picture, style, font on the card | offline film | none (near: StudioOnlineLibraryTest, film by code) |
| 708 | A document on the video | Add, Document | scrolls by its keys, same in the film | looks, links | none (near: doc_studio, a probe, not the film) |

## Captions and words

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 442, 443, 444, 445 | Speech to words on the phone | Strip Transcript, pick an engine | the spoken words, in time | two versions | none (engines are ARM; needs a phone) |
| 446 | Filler words found and struck | transcript, Clean fillers, Take out | they leave the film | captions, sounds | none |
| 447 | Struck words and silences leave the video | transcript, hold and drag words; tap a yellow gap | picture and sounds jump over it | titles, second sound | none |
| 448 | Word timing | tap a word, the word drawer | the word lights at its sound | speed | none (near: studio_captions_look) |
| 449, 168 | Captions in animated styles | Strip Captions, a style | words move the same in the film | two tracks, fades | StateWalkCaptionTest: green |
| 384 | A caption style is one Undo | the same | one step | sound clip | StateWalkCaptionTest: green |
| 293 | Bold words | word drawer, B | bold here and in the film | wrapped lines | StateWalkCaptionTest: green |
| 96, 991 | Captions fade and look as in the film | Strip Captions, Export | same strength, place, words | overlaps, two languages | StateWalkCaptionTest: green (one language) |

## Sound

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 420 | Waves on the timeline | Add, Music or sound | loud is tall, silence flat | zoom, speed | none (near: hyg5b_looks, seeded) |
| 352 | One sound drawer; pan and channels | a sound's Drawer, Sound; a clip's, Sound | heard here and in the film | keys, stereo | none (near: aud1_drawer, no sound judged) |
| 430, 434 | Fades and volume curve | Drawer, Sound, Fade in, Fade out, the diamond | heard; mute is mute | stereo, 5.1 | none |
| 937 | Cross-fade between two lanes | overlap two sounds, the pill between | one fades into the other | speed | none |
| 410 | A sound's own speed | pick a sound, Strip 1x | faster, shorter, same pitch | cut, next sound | none |
| 432 | Duck music under a voice | hold the music lane's head, Duck under | music drops under words | - | none |
| 344 | Music steps back by itself | add music under a voice | drops while somebody talks | voice moved or cut | none (near: StudioSoundDeskTest, no film) |
| 421 | Find beats, snap to them | Strip Beats, Find beats | marks on the beats, kept tomorrow | speed | none |
| 937 | Align two recordings by a clap | Strip Align | the claps meet | not the same sound | none |
| 422, 341 | Clean: cut the quiet gaps | pick a clip or sound, Strip Clean, Cut gaps | gaps gone, closed up, one Undo | music over it | none |
| 342 | Sound close-up: pick, cut, tidy | Strip Close-up; lobby New, Sound | cut and tapped back, one Undo | pictures along | none (near: StudioSoundDeskTest, no film) |
| 343 | Clean, silence or bleep one bit | Close-up, sweep, Clean, Quiet or Bleep | only that bit | cut through it | none (near: StudioSoundDeskTest) |
| 346 | A quiet guest as loud as the host | Close-up, Voices | both as loud | named people | none (near: StudioSoundDeskTest) |
| 345 | Send just the sound | Close-up, Send | a playable file, right loudness | long talk | none (near: StudioSoundDeskTest) |
| 425, 426, 424, 347, 429 | Voice clean-up, echo, Studio Voice, Fix audio | Drawer, Effects, Clean up; Strip Clean voice | clearer; Revert gives the first back | cut after it | none (ARM code; near: vox1_buttons, buttons only) |
| 380 | Enhance voice | Drawer, Effects, Live voice polish | clearer in rain | - | none |
| 350, 353 | Sound cards: echo, reverb, EQ, tones, pitch, bleep | Drawer, Effects, Add effect | heard the same in the film | several cards, bypass | none |
| 351 | Sound groups | Drawer, Sound, GROUP, New group | volume and mute act on all | lane moved | none |
| 431 | Record a voice over the film | Add, Record voiceover; the microphone | lands where you spoke, one Undo | film's own sound, long take | none (near: StudioVoiceTakeTest, no film) |
| 296 | Voice from text | Add, Voice from text | the words are spoken | speeds | none |
| 376, 379 | Sound stays with the picture however much you cut | play; Export; Settings, Preview in step | in step at the end | 25 pieces a lane | none (near: sound_sync, sound_hear, seeded) |
| 302 | Extract audio | Strip Extract audio | sound on its lane, clip quiet, in step | speed, cut | none (near: extract_audio_hand, no film) |

## Marks and regions

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 329, 164, 1401 | Bookmarks and regions; loop a region | tap the playhead's time; hold it for Marks | mark, name, band, loop, kept | cut before it | StateWalkRegionTest: red (STU-w6small), after Play and Pause the playhead's top reads 44 ms early and a bookmark lands there; a region made by hand, the arrows, loop, Undo and reopening green (after a cut before it a region stays at its old time) |
| 1402 | Scrubbing catches a bookmark | drag past it | parks on it | zoom | none |
| 1330, 1332 | Loud moments, moments Detect found | Marks, the two "+" chips | marks on the loud bits | speed | none (near: marks_moments, seeded) |
| 1331 | Chapters from bookmarks | Marks, Chapters from my bookmarks | regions, one Undo | regions there already | none (near: StateRowsLooksTest) |
| 983 | Marks survive an uninstall | restore from the folder | marks are there | - | none |

## Sprites, characters and puppets

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 460, 465, 464 | Sheets, cells and saved animations | Strip Sprites, Load sprite sheet, a chip | plays its loop, same in the film | speed, link | none |
| 142 | A GIF as a sprite | Strip Sprites, Load sprite sheet, a GIF | its frames in its time | - | none |
| 461 | From Sprite Lab to Studio | Sprite Lab, Use in Studio | the sprite moves in the film | existing project | none |
| 486 | A sheet from another project | Strip Sprites, sheet list, From another project | the sheet is here too | same name | none |
| 487, 488 | Cell names; key cells while playing | sprite's chips, tap while it plays | a key at each tap | Undo | none |
| 466 | Split and copy keep the animation | pick it, Strip Split, Strip Duplicate | carries on from the cut | recorded moves | none |
| 374 | Effects on a sprite | Drawer, Effects | shown, same in the film | bend | none (near: sprite_fx_tab, pictures only) |
| 490 | Dope sheet | Strip Sprites, Dope sheet | keys move in time | - | none (near: hyg5b_rows, opens only) |
| 498 | Avatar Studio characters in Studio | Add, Character | performs, same in the film | scene camera | none |
| 292, 505 | Lip sync in one tap | pick a character, the lips chip | mouth follows the voice, also when moved | two voices | none (near: p003_lips, no film) |
| 299, 498 | Perform live; act from a video | pick a character, Perform; Act from a video | the take plays as played, one Undo | second take | none (near: live_take, a puppet) |
| 510, 514, 517 | Puppet: pins, bones, dangle, takes | Drawer, Puppet, place pins, drag | bends, replays, same in the film | cut, longer | none (near: puppet_proof, no verdict) |
| 511, 512, 513 | Mesh without slivers; holes; depth | Puppet, Character, Mesh; pin's Depth | smooth, hole stays open, hand in front | - | none (near: puppet_donut) |
| 482, 519 | Easing out of a pose key | Puppet, Selected, the ease row | the chosen curve | - | none |
| 515 | A pin follows a voice | Puppet, Selected, Follow voice | moves with the loudness | voice moved | none |
| 518 | Slide, stretch, retime a performance | drag its long diamonds on the tape | keys kept in order | cut | none |
| 313 | Pins on a video overlay | overlay's Drawer, Puppet | bends the video, film too | key, mask | none (near: pip_pins, no film) |
| 516, 520, 521, 522, 523, 524 | Puppet knobs, strip on the picture, badge, Start over, turned picture | Puppet tab; the strip and badge on the picture | each does what it says, one Undo | turned, flipped | none |
| 428, 1389 | Puppet tools do not cover the work | Puppet tab, upright and sideways | picture and rows in sight | tablet | none (near: puppet_scopes, pictures only) |

## Music looks

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 630, 170 | A look on the film; which look when | Strip Visualizer; Drawer, Style | moves with the sound, same in the film | cut in the song | none (near: stu8_vislook_export, seeded) |
| 412, 994 | The same moment gives the same picture | scrub, play, Export | equal | trails, jumps | none (near: stu8_vislook_export, StudioManyLooksTest) |
| 634, 1407 | React, Fade, Speed; the look's own knobs | Drawer, Style, sliders and diamonds | as keyed | - | none |
| 635 | Lyrics looks show the clip's words | Style, a lyrics look | the spoken words | edited words | none |
| 636 | Blend on a visualizer | Drawer, Blend | mixes, same in the film | overlay over it | none |
| 408 | In front of or behind anything | hold its lane's head, Move up; Drawer, Move | drawn there, film too | masked overlay | none |
| 647 | Move, size, spin a visualizer | Ring | as other objects | keys, link | none |
| 649, 650, 651, 643 | A look follows or shows a Studio item, a video, a sprite | Style, Edit, a part's rows | follows or shows it | item cut or deleted | none |
| 652, 653 | Looks in an export are whole | Export | from first frame to last | slow look | stu8_vislook_export (seeded, film judged) |
| 304 | A look that is gone says so | open such a project | the chip on it | pack removed | none |
| 462 | Send to Studio from MusicScape and TitleScreen | their top bar, Send to Studio | a project with the look | existing project | room_send_buttons |

## Export

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 318 | Export | top Export, Export now | the film is what the preview showed | every layer kind | none (near: stfirst_pro, film not held against the preview) |
| 324 | Single frame | Export, Export single frame | the playhead's picture | second clip | StateWalkFrameTest: green, also from the second clip and at the film's end; StateWalkTimeBoxesTest: a time typed on the number pad |
| 103 | Part of the film | Export, Range chips | that part, that long | regions | StateWalkRangeTest, and StateWalkTimeBoxesTest on the pad's own keys; the films themselves need a phone, not run; StateWalkRegionTest: a region is offered as a range, green |
| 329 | Regions only | Marks, Export | one film each, named | - | StateWalkRegionTest#itsFilm: written for one region, needs a phone, not run (near: marks_full) |
| 332 | The typed name is the file's name | Export, the name box | so named in the Library | odd letters | none |
| 982 | Never over a finished film | export twice, same name | "name 2" | - | none |
| 381 | Sound only | Export, Export audio only | an .m4a of the whole length | silent video | none |
| 348, 349 | 5.1 sound; stems | Export, the two tick boxes | six channels; a file a lane | groups | surround_stems |
| 423 | Loudness target | Export, Loudness target | the number it promises | quiet take | none (ARM code) |
| 94 | Film size in pixels | Strip Film shape, Crop, Export size | the same true numbers | clip larger than film | studio_film_size |
| 1388 | Low quality plays anywhere | Export, Low or Draft | a smaller, simpler film | - | none |
| 319 | Exports fail safely; Cancel | Export, Cancel | no half film, plain words | long film | none (near: ExportSnapshotFailTest) |
| 93, 391 | A killed export carries on, or offers Retry | leave while it runs | one whole film | phone full | export_killed, export_killed_thrice, export_fills_up |
| 396 | The film says what was left out | Export with a missing look | the finished screen names it | - | none (near: SlideFilmLeftOutTest) |
| 995 | Export says why it cannot start | Export with a missing file; full phone | plain words, relink opens | - | studio_export_says |
| 1370 | A failure report to copy | failed export, Details, Copy | the report, no names in it | - | none (near: ExportSnapshotFailTest) |
| 1000, 1002, 409 | Time left, animation, named steps | Export | one true line; the drawing moves | short film | export_time_left (time left) |
| 145, 327 | Back leads to the editor; the screen says where the film is | finished screen | editor again; Watch, Share, Show in Library | turned | export_buttons (buttons); none for Back (near: studio_back_export, no verdict) |
| 354 | Films land in the folder with no copy | Export with a folder chosen | there at once | full card | none (near: stu5e_direct_equality) |

## The project and the screen

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 316, 427 | One press, one Undo | Undo, Redo | exactly as before | every kind of edit | edge_studio_undo_mix |
| 317 | Undo after reopening | leave, reopen, Undo | the last steps come back | killed app | none |
| 971, 973, 974, 975 | Projects save whole, never over newer work | leave Studio; Library | all there again | killed mid-save | none (near: studio_real_loss, safe1_bringback) |
| 297 | Earlier versions | Library, a project, Earlier versions | a copy comes beside it | renamed | safe1_bringback |
| 979, 987 | Gather into one folder | project title, More, Gather or Consolidate | plays with the first files gone | same names, fonts | none |
| 988 | Bundle out and in | project title, More, Export bundle, Import bundle | the same film on another phone | missing file | none (near: bak_backup, by debug doors) |
| 989, 986, 1004 | Missing files: one relink finds all | missing sign, Media catalog, Relink | all back, one Undo | on a layer | none (near: StudioRelinkTest) |
| 1001 | A clip taken from the folder comes back | save again | whole again | moved file | folder_clip_gone |
| 997 | The app answers while a big file is copied | edit at once | no freeze | leaving | none (near: folder_held_copy, a probe) |
| 357 | Rename the project | tap its title | new name everywhere | - | none |
| 358 | Arrange the tool strip | Edit at its end, drag, Done | stays so | pinned tool | none |
| 331 | Editor settings | Strip Settings; ask Joybot | each switch acts | - | none (near: studio_settings, two verdicts) |
| 362, 1005 | Media browser, pinned folders | the pin button, the star | files at hand, a tap adds one | renamed folder | owed_slide_assets (pins only) |
| 283, 1385 | Drawers beside the picture on wide screens | open a drawer, its place button | picture whole, drawer beside | sideways phone | stwide_tab_drawers, stwide_side_drawers |
| 91 | Top buttons in the play row | turn the phone; tablet | all five there and work | - | none (near: topbar_orient, no verdict) |
| 282 | Joybot's chat beside the work | Joybot's button | scrub and edit while it is open | drawer open | none (near: joybot_beside) |
| 363, 330, 337, 339, 387 | One slider, drawer, dialog and label manner | any drawer, sheet, box | snaps, hover names, house look | large text | none (near: p008_sliders, pictures only) |
| 386, 385, 1422 | Read aloud; 12 languages; large text | the phone's own settings | named, reachable, not cut off | right to left | StudioReaderTest (reading and working the timeline) |
| 388, 394 | Small fixes: mini-map colours, cut line, reorder pictures | look, Split, reorder | as the line in STATE says | - | none |

## Joybot in Studio

He needs an AI service for most of these; a test uses a pretend one (`pretend_ai.py`).

| STATE | Feature | Way in | Works | Stacked with | Test |
|---|---|---|---|---|---|
| 882, 938 | Joybot does what the buttons do | Joybot's button, ask | the same as by hand, one Undo | selection, playing | none (near: JoybotReachTest, tools by code) |
| 885 | "Cut that out" really cuts | ask | gone, closed up, film too | layers after it | none |
| 298 | Edit a talk in one tap | on a clip over 5 minutes, "Edit this as a talk" | ums and pauses out, captions, titles, one Undo | music | none |
| 913, 364 | Proposal cards | ask for a new order | nothing before Apply; one Undo | a sound clip | hyg5b_ai (no film) |
| 916 | He sees this frame | chat, This frame | the picture is sent | - | hyg5b_ai |
| 917, 1006 | B-roll tags and suggestions | ask; no button of its own | cutaways where he says | sound project | hyg5b_ai (no film) |
| 369 | He drops a mark | ask | mark there, one Undo | no Studio on screen | bot1d_marker_upright |
| 906 | Before and After pictures | a change by Joybot | two pictures on the card | - | none |

## Left out, and why

Engine or tool rows with nothing to press: 294, 389, 502, 503, 506, 509, 918, 919. Rooms of their own (MusicScape, TitleScreen, Sprite Lab, Avatar,
JoyBrush, Capture, Library, Portal), except where they hand something to Studio. 377 is the recorders'. 507 (bake rig) does not say which
bake it means. 508 is "Act from a video" above. Section 9 of STATE lists faults, not features.
