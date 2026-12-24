# What Joybot still can't do, room by room (2026-12-24)

Every room's own buttons were read against Joybot's tools, and his help against the code. The gaps come from **reading the
code**; only what is under "Built today" was also tested. Points use the scale in [POINTS.md](../POINTS.md). They are
proposals: nothing here is in the ship countdown until the project lead puts it there.

## Built today

| Room | Joybot can now | His Undo |
|---|---|---|
| Studio | delete or split any piece on the timeline (sound, title, picture, sprite, visualizer, floating video, adjustment layer), copy a clip, add an adjustment layer, set volume, mute and speed on sounds and floating videos, cut silences in one go | one step each |
| Sprite Lab | rename or delete an animation, change its frames, speed and loop, hide cells, nudge, size and turn cells, rename a sheet | one step each |
| MusicScape | undo and redo by words; change what every layer has (reactivity, softness, place, size, turn, spin) | the room's own |
| TitleScreen | undo and redo by words; new words now show when a drawing stood in for the letters | the room's own |
| Avatar Studio | undo and redo by words (scenes too); move a whole part in front or behind as the room's buttons do; name layers with no part | the room's own |
| Story Board | open it from anywhere; move, take off, note, tag and untag cards | one step a request |
| Player | play, pause, start over, jump, skip, sound on | jumps go back |

| Studio, later the same day (R-ST1, R-ST2) | effect cards on clips, floating videos, titles, pictures, sprites, adjustment layers, sounds and sound groups: read, add, skip, order, strength, blend, numbers, keys, take off; clean up the sound of a film clip, cut the quiet parts of a sound, tones and noise, sound groups, pan and channels (film clips too), cross-fade, markers on the beats, line up two recordings | one step a request, each by its name |

**"Undo that" (owner's rule, 12-23).** In every room Joybot takes back only his own last change at once, and names it. When
the last change is the person's, he says what it is and asks first; a yes in a later message, or "Take it back" on the card,
counts for that one change only. JoyBrush's steps have no names yet (that needs `JoybotHands.kt`, by its owner).

Put right as well: a shape chosen by words now reaches the export (old projects too); "remove" in JoyBrush asks first, as
"delete" does; a line that did nothing in TitleScreen, Avatar Studio or on a Story Board with no board is no longer told as
done; a frame or sound saved from the player says it comes from the original when edits are on; a look chosen for the
floating visualiser no longer starts it; 18 help answers and 5 tips that said something untrue.

## Left, with points

### Studio: 24
| ID | What | Points |
|---|---|---|
| R-ST3 | Sound close-up and words: clean, quiet or bleep a stretch, strike and restore words, who speaks, versions of a transcript, pasted transcripts | 5 |
| R-ST4 | Captions: tracks, saved styles, style of single words | 3 |
| R-ST5 | Filters: looks (LUTs), save as preset, copy to all; opacity keys on a main clip | 3 |
| R-ST6 | Masks | 3 |
| R-ST7 | Rows and order: hide, lock, solo and move a row, new row, tidy rows, gap mode, true order | 3 |
| R-ST8 | Export choices: name, clean audio, 5.1, loudness, sound only, separate sounds, one frame | 3 |
| R-ST9 | Marks: rename, colour, move, delete, stretches, chapters | 2 |
| R-ST10 | Small ones: rename the project, colour clip, fit or fill, picture moves (Ken Burns), text wrap, timers, heal a split, unlink a pair, snapping | 2 |

### JoyBrush: 21 (all but the last need a pass in `JoybotHands.kt`, by its owner)
| ID | What | Points |
|---|---|---|
| R-JB1 | Layers: blend modes, merge down, clip to the one below, masks, clear, flatten | 3 |
| R-JB2 | Paint: bucket and gradient, select all paint, fill, move and flip it, adjust colour | 5 |
| R-JB3 | Animation: speed, hold, what happens at the end, tween, move a frame, play, onion skin | 3 |
| R-JB4 | Boards: image, sprite, tile and document boards; rename, size, lock, copy, remove | 3 |
| R-JB5 | Words on the page: add, change, flatten | 2 |
| R-JB6 | Export: SVG, PSD, JPEG, WebP, GIF, frames, sprite sheet | 2 |
| R-JB7 | Brush: smoothing, brush makes lines, reset, star; water settings; colour sets | 2 |
| R-JB8 | A new drawing at a size; rename or delete a drawing | 1 |

### Avatar Studio: 12
| ID | What | Points |
|---|---|---|
| R-AV1 | A part's settings: rename, remove, what it is, size, turn, swing, blink, breathing, limbs, follows | 5 |
| R-AV2 | Scenes: open, make, bring someone in, size, set, wind and haze, shots, play | 3 |
| R-AV3 | Stances, colour sets, looks | 2 |
| R-AV4 | Record, play, take back and clear a take; export (filming only on the person's own words) | 2 |

### MusicScape: 5
| ID | What | Points |
|---|---|---|
| R-MS1 | Copy a layer, the parts shelf, save as a part, a words layer's own words and font | 3 |
| R-MS2 | Pause and play, demo song, microphone (own words only), send to Studio | 2 |

### TitleScreen: 4
| ID | What | Points |
|---|---|---|
| R-TS1 | Join the letters, the look's own background and material, rename, delete, back to the original, light, play the arrival | 2 |
| R-TS2 | Send to Studio, export, own fonts | 2 |

### Sprite Lab: 5
| ID | What | Points |
|---|---|---|
| R-SP1 | Find the grid by itself, renumber with a yes, swap and move cells, copy names or alignment to others | 2 |
| R-SP2 | Remove and put back a sheet, bake several sheets, frames as files, build a rig | 3 |
| | Known limit: when he reads a sheet he doesn't yet see which cells are hidden, their alignment or the key colour (in R-SP1) | |

### Capture: 8
| ID | What | Points |
|---|---|---|
| R-CA1 | Photo, switch camera, torch, lens, zoom, brightness, focus and light holds, mirror, show or hide the picture | 3 |
| R-CA2 | Voice recorder: record, pause, stop, bookmark (own words only) | 2 |
| R-CA3 | Teleprompter: script, start, faster, slower, look | 2 |
| R-CA4 | Camera and watermark pages (never turns on place, weather or the microphone by himself) | 1 |

### Library, Trash and the player: 6
| ID | What | Points |
|---|---|---|
| R-LI1 | Rename, move, trash (asks first) and pin a thing by its name, one or several | 3 |
| R-LI2 | Save to gallery, tags, earlier copies, sort | 2 |
| R-LI3 | The player: rename and move straight to a given name or folder; save a frame or sound with the edits on | 1 |

### Settings
Another session is building the settings talk; not counted here.

**Left in all: 85 points** (95 before R-ST1 and R-ST2 were built).

## Never for Joybot
Lock and privacy, AI keys, pairing codes, trusting a Wi-Fi. Cameras, the microphone, Remote and detection start only on the
person's own words. Choosing a file or an app in Android's own windows stays the person's tap, and so does anything that
needs a finger to place (pins, landmarks, posing).
