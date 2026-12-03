# Reachability audit: can a person get to every new feature? (2026-12-03, cloud job 23)

**What this is.** Every feature marked built or landed from 2026-11-20 onward (rows in `tasks/STATE.md` and the
cloud-job result notes in `tasks/cloud-jobs/results/`), with the taps that reach it starting from the Lobby (the app's
home). It doubles as JoyRaptor's phone test map.

**How to read it.** "Door" is what you tap, in order, separated by →. "Reachable":
- **yes**: a normal button, menu, tile or gesture reaches it. "(automatic)" means there is nothing to tap; it just
  happens when you do the ordinary thing.
- **NO DOOR**: nothing in the app reaches it (engine only, a hidden switch, or only through an old screen). The notes at the end say
  where the door belongs.
- **fixed (job 23)**: this door used to open the classic Avatar Studio and now opens the new Avatar room.
- **not in the app**: built for the PC or the web pilot, not for the phone.

Checked by reading today's code (branch `cloud-job/23-every-door-opens-the-new-*`), not on a phone. The launch hide list
(`app/src/main/assets/launch/hidden_features.json`) is empty today, so nothing is hidden by it.

## Avatar Studio

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Lobby Avatar tile opens the new room | job 23 | Lobby → Avatar tile | fixed (job 23) |
| Floor word / Joybot route "avatar" | job 23 | Lobby → ask Joybot "open avatar", or the avatar route | fixed (job 23) |
| Joybot "open avatar" | job 23 | Joybot chat → "open avatar studio" | fixed (job 23) |
| A saved character from the Library | job 23 | Lobby → Library → tap a character (classic ones are copied once into your Joy Creator folder) | fixed (job 23) |
| Studio home's Avatar Studio button | job 23 | Lobby → Studio tile → Avatar Studio button | fixed (job 23) |
| Studio project → insert character / rig | job 23 | Lobby → Studio tile → open a project → insert character | fixed (job 23) |
| Classic Avatar Studio and its characters | job 23 | Lobby → Avatar tile → Menu (top left) → Classic Avatar Studio; classic characters are the cards marked "classic" in the same Menu | yes |
| The new room itself (slice 1 onward) | STATE "Avatar Studio on the phone, slice 1" (11-23) | Lobby → Avatar tile → New | fixed (job 23) |
| Room sizes match the web pilot (first pass) | `avatar.look-parity-pass1`; 08-avatar-look-parity | Lobby → Avatar tile → open a character → look at the top bar, chips, sliders | yes |
| Eyelids (Add eyelids, reach, blink by lids, remove) | `avatar.eyelids`; 09-avatar-face-rows | Lobby → Avatar tile → open a character → Set up → pick an eye → Add eyelids | yes |
| Limb card (numbered drawings, Resting pose, Flip, Copy this arm, Move the whole arm, In its hand) | `avatar.limb-card`; 10-avatar-limb-rows | Lobby → Avatar tile → open a character → Set up → pick an arm or leg | yes |
| Limb motion (Showing now strip, Mend its pins) | `avatar.limb-card`; 10-avatar-limb-rows | … → Motion → pick an arm or leg | yes |
| Part cards: In front / Behind / Half, hand comes in front, Masks, Mirror | `avatar.arrange-part`; 11-avatar-arrange-rows | Lobby → Avatar tile → open a character → Arrange → pick a part | yes |
| Part cards: Carried by, Its looks (usual look, Change its picture) | `avatar.arrange-part`; 11-avatar-arrange-rows | … → Set up → pick a part → Carried by / Its looks | yes |
| Colour sets (From a picture, by hand, Becomes, Reaches, How it arrives, See it) | `avatar.colour-sets`; 12-avatar-motion-perform-rows | Lobby → Avatar tile → open a character → Set up → pick any part → Colour sets | yes |
| Face drives the character (Face: always / while talking / off), Re-centre, Mirror | STATE "Face capture in the new Avatar room" (11-27); "Face capture engine" (11-22) | Lobby → Avatar tile → open a character → Perform → Face | yes |
| Walk with your face; walking toward the camera | STATE "Face capture in the new Avatar room" (11-27) | … → Perform → Face on (a character that walks) → Walk with your face | yes |
| Shoulder shrugs from the camera | STATE "Shoulder shrugs" (11-22, phone room 11-27) | … → Perform → Face on → Shoulders tick box; tune in Motion → Shrug | yes |
| Face pins (a point of your face pulls a pin) | STATE "Face pins" (11-22) | … → Set up → pick a head or face part → Your face section | yes |
| Face test bench (guided direction check, neutral) | STATE "MediaPipe face tracking", "Face capture engine" (11-22) | Lobby → Avatar tile → Menu (top left) → Face test (still also in Classic Avatar Studio) | fixed (job 23: door added) |
| Room export (Joy Creator file, One frame, Video) | STATE "Avatar Studio characters inside Video Studio" (11-27) | Lobby → Avatar tile → open a character → top bar Export | yes |
| Mic in Perform shares the voiceover microphone | STATE "Voiceover recorder gives its sound to others" (11-27) | … → Perform → Mic (or Studio character → Perform → Mic) | yes |
| A face mask on every drawing of a head | STATE "A face mask on every drawing of a head" (11-27) | Web pilot only; nothing on the phone | not in the app |
| Round 10 audit before the Android port | STATE "Avatar Studio round 10 audit" (11-28) | Documents only | not in the app |

## Studio

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Export a range (playhead to end, start to playhead, a region, From/To) | `studio.export-range`; 05-studio-export-range | Lobby → Studio tile → open a project → top bar Export → Range row | yes |
| Regions always show as bands; "End region here" chip; jump to marks | `studio.regions-always-visible`; 06-studio-bookmarks-regions-flow | … open a project → hold the time ruler above the timeline → Start region → scrub → End region here (chip) | yes |
| Moments Detect found, as timeline marks | STATE "Moments Detect found" (11-24) | … open a project → hold the time ruler → ＋ Moments Detect found → Add marks | yes |
| Top-bar controls move into the play row on a tablet / sideways phone | `studio.top-bar-play-row` (11-28) | … open a project → turn the phone sideways | yes |
| Character from Avatar Studio in a project | STATE "Avatar Studio characters inside Video Studio" (11-27) | … open a project → Add (toolbar) → Character (Avatar Studio) | yes |
| Character Perform over the timeline; Act from a video | same row | … tap the character's layer → its panel → Perform chip / Act from a video chip | yes |
| Solid colour clip (key colour / backdrop) | STATE "Solid colour clip" (11-27) | … open a project → Add (toolbar) → Solid colour (key colour / backdrop) | yes |
| Picture-in-picture sound (Include audio, Volume acts on the PiP) | STATE "Picture-in-picture sound" (11-28) | … hold a PiP on the timeline → its drawer → speaker (Include audio) → Volume | yes |
| Ping-pong return leg plays backwards | STATE "Ping-pong clips" (11-27/28) | … tap a clip → Loop → Ping-pong → Extend | yes |
| Audio-only export with a silent main clip | STATE "Audio-only export" (11-27) | … top bar Export → audio only | yes |
| Text: Fit to width, case cycle, one-step toggles | STATE "Studio text: Fit to width" (11-27/28) | … tap a title → text drawer → width chip (cycles to Fit to width) | yes |
| TextLab title with its own effects exports from the GPU | STATE "A TextLab title with its own effects" (11-27) | … a title wearing a TextLab look → top bar Export (automatic) | yes (automatic) |
| Voice in Audio → Clean (quiet selection cached) | STATE "Studio Voice in Audio → Clean" (11-21) | … tap a clip → Audio → Clean → Voice | yes |
| One press = one undo step (undo sweep) | STATE "One press = one undo step" (11-24 to 11-26) | Any edit → Undo | yes (automatic) |
| Rigid motion blur on/off / Export only | STATE "Studio rigid motion blur" (11-28) | … tap a clip or picture → its effects → Motion Blur tile → tap the card's icon / Export only chip | yes |
| A lone Dangle pin swings | `avatar.dangle-lone-pin`; 02-dangle-pin-swing | … tap a picture on the timeline → Puppet tab → put a Dangle pin on a tail tip → live take | yes |
| Puppet tool column over the drawer | STATE "Puppet tool column and the drawer" (11-27) | … tap a picture → Puppet tab → the floating column (colour, hand, diamond, Z) | yes |
| Pictures drawn as touching pieces no longer collapse | STATE "Puppeteering — a PNG bends" (11-28 fix) | … tap a picture → Puppet tab → live take (automatic) | yes (automatic) |
| Two PiPs with sound mixed, not end to end | STATE section 9 row 14 (fixed 11-28) | … two PiPs with Include audio → Export (automatic) | yes (automatic) |
| Animated GIFs as sprite clips (read, timing) | `studio.gif-engine`; 15-studio-gif-clips | Lobby → Studio → open a project → Add → Sprite → pick a GIF: every frame lands on the sheet and a clip called "GIF" keeps its timing (loops if the GIF loops) | fixed (job 23: door added). Still no door: the drawer's Loop / Ping-pong / frame-rate lock controls and Export as GIF (job 15's follow-up) |
| Export sheet parts shared with Avatar's sheet | STATE "Export sheet parts shared" (11-27) | Engine only; seen as Studio's Export and the Avatar room's Export | yes (automatic) |

## JoyBrush

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Make editable lines replaces the paint in one undo step | 03-trace-one-step-replace; STATE Select row | Lobby → JoyBrush tile → Select → select some paint → More → Make editable lines | yes |
| Line erasers: Whole lines, Trim to crossing, Part of a line | STATE "Line erasers" (11-27) | Lobby → JoyBrush tile → brush drawer → Erasers shelf | yes |
| Select by Same colour / Same brush; Cut and Done chips | STATE "Select by colour and by brush" (11-27) | … Select → tap a line → More → Same colour / Same brush | yes |
| The lines mark (each tool and layer says lines or pixels) | STATE "The lines mark" (11-27) | … look at the strip's Brush / Smudge / Erase and the Layers column | yes |
| One brush editor for every brush (§L steps 1-5) | STATE "One brush editor… one pen row" (11-27) | … brush drawer → hold any brush | yes |
| Brush settings sheet keeps the Note 9 size on tall phones | STATE "Brush settings sheet keeps the Note 9's dp" (11-26/27) | … brush drawer → hold any brush | yes |
| Pencil shading no longer blanks squares (memory budget) | 01-pencil-tiles-lost | … draw with pencil (automatic) | yes (automatic) |
| Saves without holding the drawing in memory (JBX-36) | STATE "JoyBrush saves without holding the drawing" (11-28) | … draw; autosave (automatic) | yes (automatic) |
| Save handoff closed; autosave stops copying twice | STATE top note (closed 11-28); section 10 note (11-23) | … close and reopen a drawing (automatic) | yes (automatic) |
| Open an animated GIF as a sprite sheet | `joybrush.gif-import-engine`; 16-joybrush-gif-import | In the app: Studio → Add → Sprite → pick a GIF (the row above; Studio's own reader). JoyBrush's own Open… still takes drawings only | partly: the GIF-to-sheet path has a door through Studio; JoyBrush Open → GIF is NOT built (needs a sheet-to-drawing step, job 16's follow-up) |
| Paper evaluation tools (45 test masters) | STATE "Paper evaluation tools" (11-28) | PC tools only | not in the app |

## Library

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Library opens from home every time (ghost fixed) | 13-library-wont-open-from-home | Lobby → Library (on the recents row) | yes |
| Audio waveform tiles; fonts show their own name | `library.previews`; 14-library-previews-everything | Lobby → Library → scroll to an audio file or a font | yes |
| Bring back an earlier copy of a project | STATE "Nothing saves over newer work" (built 11-23) | Lobby → Library → hold a project → Bring back an earlier copy (only shown when one exists) | yes |
| A saved character opens in the new room | job 23 | Lobby → Library → tap a character | fixed (job 23) |

## Capture / recording

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Screen recording follows how the phone is held (new default Auto) | `fadrec.landscape-recording`; 04-screen-capture-camera-landscape | Lobby → Capture tile → mode switcher → Screen → record with the phone sideways; setting: Lobby → Setup → Screen recording → Orientation | yes |
| Camera bubble turns with the phone | same | … Screen mode → turn on the camera bubble → turn the phone | yes |
| Android's "start casting?" asked once per session | same | … Screen mode → Record twice (automatic) | yes (automatic) |
| Profiles row follows the launch hide list | `launch.capture-profiles-door`; 20-next-from-audit | Lobby → Capture tile → swipe left for the side menu → Profiles (shown while the hide list is empty) | yes |
| Capture keeps to a centred column on wide screens | `shell.capture-wide-column`; 20-next-from-audit | Lobby → Capture tile on a tablet or wide split-screen (automatic) | yes (automatic) |

## VisLab

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Sprite frames on particles; save a look as a sheet | `vislab.particle-sprite-timing`; 17-vislab-sprite-particles | none | NO DOOR (engine only; the drawing side is not wired yet, so there is nothing to put a door on: a VisLab follow-up, not a door) |
| VisLab saves are safe (SAFE-1 second pass) | STATE "SpriteLab, TextLab and VisLab saves" (11-23) | Lobby → Viz Lab tile → save (automatic) | yes (automatic) |

## Joybot

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| "Open avatar" opens the new room | job 23 | Joybot → "open avatar studio" | fixed (job 23) |
| Joybot adds a character / acts from a video / bakes it | STATE "Avatar Studio characters inside Video Studio" (11-27) | Lobby → Studio tile → open a project → Joybot (top bar) → "add a character" | yes |

## Other (whole app)

| Feature | Where it came from | Door (exact taps) | Reachable |
|---|---|---|---|
| Hover labels on every button | STATE "Hover labels on every button" (11-23) | Hold a stylus or mouse over any button | yes |
| Tick boxes for on/off settings; shared cyan and pink | STATE "Tick box for plain on/off settings" (11-21/22) | Lobby → Studio tile → open a project → Studio settings | yes |
| Tiny picture beside a part's name in pickers | STATE "A tiny preview beside the name" (11-20) | e.g. Studio → a project → Sprites; VisLab sprite-sheet chooser; transition picker (the Avatar part chips listed there are in the classic room only) | yes |
| SpriteLab and TextLab saves are safe (SAFE-1 second pass) | STATE "SpriteLab, TextLab and VisLab saves" (11-23) | Lobby → Sprite Lab or TextLab → leave after a failed save asks Stay / Leave | yes (automatic) |
| Round 4 hardening (fewer failures) | STATE "Round 4 hardening" (landed 11-20 to 11-23) | Nothing new to tap | yes (automatic) |
| List of unbuilt owner asks | 07-unbuilt-owner-asks-audit | Document only | not in the app |
| Rotation sweep script | 18-rotation-sweep-notes | Test script only | not in the app |

## Doors added or fixed by job 23, and what is still without one

- **Every Avatar door → the new room** (Lobby tile, the "avatar" route, Joybot, Studio home button, Library, a Studio
  project's character list). Classic Avatar Studio stays only in the new room's Menu. Test: `run-avatar-doors.sh`.
- **Face test** (FACE-1's guided bench): was only behind the classic room; now the new room's Menu → Face test.
- **Animated GIF → sprite sheet** (jobs 15 and 16): Studio → open a project → Add → Sprite → pick a GIF. Test: `run-gif.sh`
  (`GifSheet`: frames on the grid, holds and frame rate from the delays, loop or once, a still GIF stays a picture).
- **Still no door (needs building, not just a door):** JoyBrush Open… → a GIF (job 16 follow-up); the GIF clip's
  drawer controls and Export as GIF (job 15 follow-up); VisLab sprite frames on particles (job 17: the drawing side is
  not wired, `vislab/gl/LivingLayers.java`, and the look's panel has no particle card yet).
- **Phone check owed (Note 9):** each Avatar door above opens the new room; a classic character opens as layers; Face
  test opens from the room's Menu; a looping GIF picked in Add → Sprite plays at its own speed.
- **Taps taken from STATE's words, not traced button by button** (the phone pass settles them): Audio → Clean → Voice;
  Studio settings tick boxes; Joybot in the Studio top bar; Capture's mode switcher → Screen and the camera bubble;
  picking a part in the Avatar room by tapping it on the character or in the parts list. Motion blur's STATE row says
  "not landed" though its card is reachable in the code (`FaditorEditorActivity.java`, launch key `studio_motion_blur`);
  the row may be stale.
