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

## Built 2026-12-25

Every row below was found missing on 12-24. "Undo" is one step of the room, or a button in his chat that says what it takes back
("Undo Joybot's new name for “Beach”"). Proof is the cloud emulator unless it says otherwise; no person has judged it yet.

| Row | Joybot can now | Test |
|---|---|---|
| R-ST3 to R-ST9 | Studio: clean, quiet or bleep a stretch, strike and restore words, speakers, transcript versions and pasted transcripts; captions; filters and opacity keys; masks; rows and order; export choices; marks and chapters | the bench's `--rows` (325 checks), `JoybotReachTest` |
| R-ST10 | rename the project, colour clip, fit or fill, picture moves, text wrap, timers, heal a split, unlink a pair, snapping | the same |
| R-AV1 to R-AV4 | Avatar Studio: a part's settings, scenes, stances, colour sets, looks, takes, sending to Studio | `JoybotAvatarMoreTest` |
| R-MS1, R-MS2, R-TS1, R-TS2 | MusicScape and TitleScreen: copies and parts, a words layer's own words and font, demo song, sending to Studio, export, own fonts, rename, delete, original | `JoybotTitleScreenMusicTest` |
| R-SP1, R-SP2 | Sprite Lab: find the grid, renumber with a yes, swap and move cells, take off and put back a sheet, bake, frames as files, a rig | `JoybotReachTest` |
| R-CA1 to R-CA4 | Capture: photo, camera, torch, lens, zoom, light and focus holds, mirror, voice recorder, teleprompter, camera and watermark pages | `JoybotCaptureTest` |
| R-LI1 to R-LI3 | Library and player: rename, move, Trash, pin, gallery, tags, earlier copies, sort; a player file renamed or moved to a given place, a frame or sound with the edits on (the last needs a phone's FFmpeg) | `JoybotLibraryTest`, `JoybotPlayerFileTest` |

**P109, a whole production from one request:** he writes a plan with a room for each part, and after one yes goes from room to
room by himself; a strip on the screen says where he is and has Stop; Carry on goes on where he stopped; each thing made has
its own Undo by name (`Production`, `ProductionStrip`, `JoybotProductionTest` with a pretend AI; never tried with a live one).

## Left, with points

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

### Settings
Another session is building the settings talk; not counted here.

**Left in all: 21 points** (JoyBrush; 85 on the morning of 12-25).

## Never for Joybot
Lock and privacy, AI keys, pairing codes, trusting a Wi-Fi. Cameras, the microphone, Remote and detection start only on the
person's own words. Choosing a file or an app in Android's own windows stays the person's tap, and so does anything that
needs a finger to place (pins, landmarks, posing).
