# Avatar Studio on the real phone (Note 9 sandbox), 11-28

Tip installed: joy-creator `ececb1d81` (cloud build, `install -r`, update time changed 21:48 -> 22:52). Launched with `am start`
(never monkey); app data kept; rotation lock left as it was; phone lock `jb-phone.lock` held and released. Battery temperature
30.0 C before, 30.4 during, 31.7 C at the end (no throttling noticed). Camera released at the end (no active camera client).
Shots are halved JPEGs of the 1080x2220 screen.

| | Check | Result | Shots |
|---|---|---|---|
| a | Lobby Avatar door, **New**: Perform opens on Topps; only the character on the stage (no cyan box, head coloured like the body); take bar whole ("No take yet. Tap the red dot."); chip row Mic, Voice file, Face, Joystick, Walk settings; mood row fits | PASS | `a-perform-topps`, `a-take-bar`, `a-chip-rows` |
| b | Face on from the Front camera: chip becomes "Face: always", Face settings chip appears, camera ID 1 (front) held by the app, Face sheet opens (Face camera Front, Body camera Front, Shoulders) | PARTLY: camera and tracker start; **head turn, nod and tilt NOT proven**: nobody was in front of the camera (preview box blank, head stayed centred). Needs a person; the emulator face-replay test is the only proof of the head moving so far. | `b-face-on-chip-row`, `b-face-sheet` |
| c | Mic on, record 6.7 s, stop: the saved character file (`Joy Creator/Topps.character.json`) has `take.voice` = 24 kHz, 160000 samples = 6.67 s, exactly the take's length (P17). **Take back** removes the whole take: no `take` in the file afterwards | PASS | `c-mic-take-recorded`, `c-take-bar-recorded`, `c-take-back` |
| d | New scene on Meadow, Topps and Pip added, Joystick drags Pip right across the meadow (it ends behind Topps); Export -> **Send to Studio** opens Studio "Character video" with Topps, Pip and Meadow as their own layers, the Meadow lowest and both characters above it | PASS | `d-scene-two-characters`, `d-scene-after-walk`, `d-export-dialog`, `d-send-to-studio-layers` |

## Seen on the way (not fixed: not blocking the owner's look, or not mine to touch)
- The scene's set picker, "Who comes in?", and the export choice are plain grey Android dialogs, not Studio-style sheets (SceneRoom, scenes session).
- "Who comes in?" lists Topps twice (the built-in and the saved copy in the Joy Creator folder).
- The scene card still says "Playing and recording inside a scene comes next." (`avatar_sc_perform_hint`) although walking in a scene works.
- Send to Studio sent the scene as set up (Pip at its starting place), not where the walk left Pip: no take was recorded, so that may be as designed.
- The lobby's Avatar **Open** button opens the old avatar editor and, on opening, made an empty "Avatar" character item in the library (left there; nothing deleted). **New** is the way into the new room.
- Left on the phone: `Topps.character.json` in the Joy Creator folder (saved by the room's autosave), a Studio project "Character video", and the empty "Avatar" item.
