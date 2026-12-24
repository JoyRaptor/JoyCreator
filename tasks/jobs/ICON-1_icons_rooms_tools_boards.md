# ICON-1: Icons for every room, every thing you can make, and JoyBrush's tools and boards

**Milestone:** M1/M2 (launch polish)  ·  **State:** 🟨 owner picked 12-04, Fable 5.2 redraws picked 12-05; 31 drawables in studiokit; the lobby wears them, the other lanes' wiring owed  ·  **Owner:** icons lane  ·  **Checked:** 2026-12-05

## Why it matters
The owner, 11-15: we need icons for every main room and for everything you can create or do in them. They are used twice:
in JoyBrush's Tools and in Joybot's create tree (BOT-7), where "new image" shows the same icon as the image board. He
generated first ideas in ChatGPT and wants **at least 3 or 4 creative options for each**, then picks.

## Owner's references (art, not in git)
`art/icon-references-20261115/`: boards in three styles (Board, Image, Animation, Sprite, Tile; options A to C), a second
style row, and tools (isometric grid, 2-point and 3-point perspective, ruler, set square and protractor, symmetry,
radial symmetry). Use them as direction and inspiration, not as files to ship.

## The list
- **Rooms:** Lobby, JoyBrush, Studio, VisLab, TextLab (an "A with a sparkle" may already exist), SpriteLab, Avatar
  Studio / character animator (a Vitruvian-style figure: standing, and arms out in a circle and square), Capture /
  recording, Library, Joybot.
- **Things to make (BOT-7 create tree):** drawing/painting (easel, or brush and palette); drawing in 1, 2 and 3-point
  perspective; hand animation (a film frame with sprockets and a running man); tile; sprite (make) and sprite (load and
  edit); video (film camera); audio project (music notes, clearly NOT VisLab); music visuals (VisLab's own: e.g. a note
  whose head is an eye, or a double note with eyes); titles; character; find and tidy (a folder with a magnifying glass
  punched out).
- **JoyBrush Tools → Boards** (its own section, out of the ⋯ menu): Boards, Image board, Animation board, Sprite board,
  Tile board.
- **JoyBrush Tools → Rulers and guides** (its own section): grid, isometric grid, 1/2/3-point perspective, ruler,
  symmetry, radial symmetry.

## Owner's additions (11-15, later)
- **Settings hub: Joybot is Joybot.** The "Joybot" row showed a generic robot glyph (`smart_toy`). It now shows his
  flat face (`drawable-xxxhdpi/joybot_neutral`, the white line art the lobby and chat use), in proportion and tinted
  like the other row glyphs: `SettingsCatalog.Row.art` + `SettingsRowView.bindGlyph`. The Settings screen is the
  shell-lobby lane's; it was told.
- **The mascot everywhere, where it fits.** Joybot helps with the thing in the icon (holds the ruler, peeks from a
  folder, cranks the film camera), drawn from his flat 2D face, with simple **clamp hands** (never the gloved
  four-finger hands of the sprite sheets). On the options page this is direction **E "With Joybot"**: all 28 icons,
  so the owner can take him everywhere, nowhere, or swap him in icon by icon.

## Done when
- [x] A mix-and-match page at true size (phone dp, on the dark house background): every icon in 3 or 4 creative
      directions, per-icon swaps, and a "copy my picks" line. As before, the owner picks and his pick becomes the spec.
      **Built 11-15:** [design/UI-Icons-options.html](../design/UI-Icons-options.html). 28 drawings in five directions
      (A Line, the TextLab pen; B Cut-out, solid with details punched through; C Two-weight, outline plus one solid
      meaning piece; D Pixel, 16x16; E With Joybot, his mini flat self helping, things in the Line pen), each shown at 48 dp, 24 dp in a 40 dp button, and chosen. Things to make that are
      the same idea as a room, board or guide share its drawing and its pick (titles = TextLab, music visuals = VisLab,
      character = Avatar Studio, hand animation / tile / sprite = their boards, the three perspectives = the guides).
      Picks, per-icon notes and the copy line live in the page; a "your picks in place" block shows the lobby rooms,
      JoyBrush Tools and Joybot's make list at true size. **Owed: his picks.** His pick line becomes §K below.
      **12-04, both studies on one page (owner's ask):** Codex's competing study (`art/codex icons/`, untracked: 27
      subjects x 6 options + 20 cleaned favourites) is merged into the same page, every drawing in its row beside
      Claude's (195 Codex cards; JoyBrush's set also shows under Drawing or painting, the sprite set under SpriteLab, the
      mirror/radial flower under both symmetry rows). New row: **Tools** (the Tools button; Codex only). He picks one
      drawing per row from anyone; Claude's directions are now only a starting point. Every card has **Redraw later**,
      which puts it in a **redraw bucket for Fable 5.2** (the row's note is its brief); "Copy the redraw list" and the
      pick line carry it. Filter: everyone / Claude only / Codex only.
- [x] The picked set built as Android vector drawables in one consistent style (white glyph; cut-out when chosen,
      on solid cyan per the ON-state rule; legible at 24 dp and 48 dp), with names the code uses.
      **Built 12-04** from §K: 31 drawables in `studiokit/src/main/res/drawable/` (studiokit is the one module both the
      app and JoyBrush see; use `com.fadcam.studiokit.R.drawable.<name>`). Each is ONE white path on a 24 dp grid, centred,
      its longer side 20 dp: [icons-build/icons_to_android.py](../design/icons-build/icons_to_android.py) flattens any
      drawing (strokes, dashes, masks, cut-outs) into real holes, so the icon reads on any background. Tint: zinc
      (`Studio.INK_DIM`) when off; chosen = solid cyan tile, icon tinted the ground colour (punched out). Sources and
      results side by side: [icons-build/preview.html](../design/icons-build/preview.html). Rebuild after a redraw:
      edit [icons-build/picks.json](../design/icons-build/picks.json), run the script (needs `skia-pathops` and
      `svgelements` in a venv).
- [x] JoyBrush and Joybot lanes told where they are (12-04: JoyBrush screens, Joybot brain, shell-lobby).
- [x] Fable 5.2 redraws (§K's bucket and notes) land in the same names, and he picks between old and new. 12-05: ART-1
      drew takes on `tasks/design/ART-1-icon-redraws.html` (on ART-1's branch until it lands); his line: JoyBrush=C "Brush first,
      small palette"; Studio=A "Clapper open"; VisLab=keep today; Drawing or painting=B "Peeking, big brush"; Video=C
      "Tilted up"; Sprite board=A "Hero beside his tiles"; Animation board=A "Cel stack, squared up"; Radial symmetry=B
      "Hollow petal, dotted ring". The seven are `"svg"` entries in picks.json; the script keeps a drawing made for the 24
      grid where it was drawn, cut at the edge (Joybot peeks in on `ic_make_paint`).

## The names (12-04)
| Drawable | What it shows | Source |
|---|---|---|
| `ic_room_lobby` | Lobby | JoyBrush's own home icon (JbIcon.HOME), his note |
| `ic_room_joybrush` | JoyBrush | ART-1 redraw C "Brush first, small palette" (12-05) |
| `ic_room_studio` | Studio, Video Studio | ART-1 redraw A "Clapper open" (12-05) |
| `ic_room_vislab` | VisLab, and Music visuals | Claude C (eye with sound bars); he kept it over the redraws 12-05 |
| `ic_room_vislab_kaleido` | VisLab, second choice | Codex D "Kaleido note" (he likes it as an option) |
| `ic_room_textlab` | TextLab, and Titles | Codex F "The monogram" |
| `ic_room_spritelab` | SpriteLab | Codex cleaned "Joybot on a sprite platform" (his swap) |
| `ic_room_avatar` | Avatar Studio, and Character | Codex cleaned "Vitruvian Joybot" |
| `ic_room_capture` | Capture | Claude C (phone with lens) |
| `ic_room_capture_audio` | Capture, audio only | Codex E "Sound capture" (his note) |
| `ic_room_library` | Library | Codex C "Project folder" |
| `joybot_neutral` (existing) | Joybot | his own art, the face in the lobby's top right; no new file (his note) |
| `ic_make_paint` | Drawing or painting | ART-1 redraw B "Peeking, big brush" (12-05) |
| `ic_make_sprite_edit` | Sprite (load and edit) | Codex E "Select an exposure" from the sprite set (his note) |
| `ic_make_video` | Video | ART-1 redraw C "Tilted up" (12-05) |
| `ic_make_audio` | Audio project | Codex D "Cassette" |
| `ic_make_find` | Find and tidy | Claude B (folder, magnifier punched out) |
| `ic_tool_tools` | JoyBrush's Tools button | JoyBrush's own set square (JbIcon.GUIDES): "quite strong", keep it |
| `ic_brush_settings` | Brush settings / editing a brush | Codex cleaned "Tools - crossed brush & wrench" (his note) |
| `ic_board_all` | Boards | Codex cleaned "Boards - layered diamonds" |
| `ic_board_image` | Image board | Codex cleaned "Image board - paint and pointer" |
| `ic_board_animation` | Animation board, and Hand animation | ART-1 redraw A "Cel stack, squared up" (12-05; was Codex's filmstrip) |
| `ic_board_sprite` | Sprite board, and Sprite (make) | ART-1 redraw A "Hero beside his tiles" (12-05) |
| `ic_board_tile` | Tile board, and Tile | Codex cleaned "Tile board - four repeating flowers" |
| `ic_tool_grid` | Grid | Claude D (pixel grid) |
| `ic_tool_isogrid` | Isometric grid | Codex cleaned "Cube on isometric floor" |
| `ic_tool_persp1` | 1-point perspective (guide and make) | Claude B |
| `ic_tool_persp2` | 2-point perspective (guide and make) | Claude B |
| `ic_tool_persp3` | 3-point perspective (guide and make) | Codex cleaned "Three-point tower" |
| `ic_tool_ruler` | Ruler | Claude B (set square with ticks) |
| `ic_tool_symmetry` | Symmetry | Codex A "Butterfly" |
| `ic_tool_radial` | Radial symmetry | ART-1 redraw B "Hollow petal, dotted ring" (12-05) |

Things to make that are the same idea as a room, board or guide use that drawable (no copies).

## §K The owner's picks (12-04, verbatim from the page's copy line)
Starting point Claude Cut-out. Picks: JoyBrush = Claude C, VisLab = Claude C, TextLab = Codex F "The monogram",
SpriteLab = Codex B "Hero + expressions", Avatar Studio = Codex cleaned "Vitruvian Joybot", Capture = Claude C, Library =
Codex C "Project folder", Joybot = Codex B "Smile & celebrate", Drawing or painting = Codex C "Joybot, brush in hand",
Video = Claude C, Audio project = Codex D "Cassette", Tools = Codex cleaned "Tools - crossed brush & wrench", Boards = Codex
cleaned "Boards - layered diamonds", Image board = Codex cleaned "Image board - paint and pointer", Animation board =
Codex cleaned "Joybot animation filmstrip", Sprite board = Codex cleaned "Joybot on a sprite platform", Tile board = Codex
cleaned "Tile board - four repeating flowers", Grid = Claude D, Isometric grid = Codex cleaned "Cube on isometric floor",
3-point perspective = Codex cleaned "Three-point tower", Symmetry = Codex A "Butterfly", Radial symmetry = Codex cleaned
"Mirror and radial flower", Sprite (load and edit) = Claude E. Unpicked rows take the starting point (Studio, 1- and
2-point perspective, Ruler, Find and tidy = Claude B).

**His notes change some picks** (built as the names table says): Lobby = JoyBrush's home icon. Joybot = his own icon
(the lobby's top right). Tools = keep JoyBrush's current Tools icon; the crossed brush & wrench becomes brush settings.
Sprite board and SpriteLab swap. Sprite (load and edit) = Codex E from the sprite set. Capture: Codex E is the audio-only
version. VisLab: Codex D is a fine option.

**Redraw bucket for Fable 5.2** (his notes are the brief):
- JoyBrush: Codex C "Joybot, brush in hand", Codex B "The expressive stroke", Codex A "Palette & brush". Note: "palette
  for now, Claude B and Claude C should be combined".
- VisLab Claude C: the eye he loves, with a quarter-note stem ("doesn't have to be super tall"). Codex D needs no redraw.
- Studio (note only): Claude B with the top sprocket row as a clapper, film and clapper in one. Claude C is excellent and
  may serve inside Studio, for the timeline.
- SpriteLab Codex B "Hero + expressions" (now the Sprite board).
- Drawing or painting Codex C: details go muddy round his hand and the brush; give the brush head room to be seen.
- Video Claude C: really Claude B with C's three legs ("that would be enough").
- Animation board Codex cleaned "Joybot animation-cel stack": the last frame is a little crooked; the front frame's
  dashed peg line should sit at that same angle.
- Radial symmetry (his selected Codex flower): remove the lines between petals except top and bottom, for negative space;
  better still, no centre dotted line, one petal hollow and a dotted ring round it. Keep the petal shapes unchanged.

## Rules that apply
House look: greys fade and colour guides; flat; chosen = solid cyan with the icon punched out. Icons must read at small
sizes on the Note 9's dense screen (dp stays as drawn). Original drawings only; no copies of other apps' icons.

## Fable 5.2 redraw brief (12-04)
A Fable 5.2 specialist redraws §K's bucket so the icons look **stunning and award winning** (the owner's bar, his
words). Read this card (§K is the brief, his notes word for word), the options page
[UI-Icons-options.html](../design/UI-Icons-options.html) (each drawing in its row; Codex's are in the `codex` JSON,
Claude's in `icons`), and [icons-build/preview.html](../design/icons-build/preview.html) (what ships today).
- One colour plus holes; no greys, no gradients. It must read at 24 dp in a 40 dp button on the black ground, and
  chosen (solid cyan, icon in the ground colour). Joybot, where he appears, is his flat face with simple clamp hands.
- Share one style with [ART-1](ART-1_fable_joybrush_art.md) (JoyBrush's art), which a Fable session may draw too.
- Show 2 or 3 takes per redraw on a true-size page beside today's drawing, with a copy-picks line; he picks.
- Then add each pick to [icons-build/picks.json](../design/icons-build/picks.json) as `"svg"` (a whole `<svg viewBox=...>`
  in `currentColor`, black = hole) under the same drawable name, run `icons_to_android.py`, check the preview, cloud
  build, land. Keep the old drawing selectable where he says so (e.g. `ic_room_vislab_kaleido`).

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- emulator screenshot pass, lobby and rooms: icons drawn, nothing missing or broken seen (run 48100627388, [shots](../screens/phone-sweep-20261208/rooms_1.jpg)). Not a phone look.

## 12-09: 12-03 cloud job proved (cloud-verify)

- [x] Icon pickers offer only our art (run 47245909617): Note 9 agent pass; the blank disguise icon now says **Blank** instead of an empty label. [cloud-verify-20261208](../cloud-jobs/results/cloud-verify-20261208.md)

## 12-10 ICON-a: search palette and Library wear the room art (room-sweep worker)
- The lobby's search palette (swipe down / magnifier): rooms and the make actions show the ICON-1 room art, Joybot his
  own face (`SearchPalette.mark`: an ICON-1 name draws the drawable, tinted like the words; anything else stays a glyph).
- Library: kinds that are rooms (projects = Studio, drawings = JoyBrush, sprite sheets = SpriteLab, characters = Avatar)
  wear that art on the filter chips (cut-out on the chosen cyan chip), the empty shelf and a card with no picture yet
  (`ui/library/LibraryKindArt`, laid over the glyph view so every layout stays as it was; Trash cards share it).
- Seen on the emulator: palette run 48647304936 (`02_palette_from_swipe`), Library run 48647658132 (`03_library`: chips
  and a drawing card). Phone look owed.
- Still owed: the floor fan and Settings rows that name a room, Library "Open in Studio" actions, `ic_room_capture_audio`
  (no audio-only Capture door yet), `ic_brush_settings` / `ic_tool_tools` in JoyBrush (JoyBrush lane).
- **Note 9 look, lobby (12-10, phone-sweep queue 263, debug 13eed4f8a): PASS by the room-sweep worker.** The lobby's New row
  (Recording, Project, Drawing, Music viz, Character, Import) wears the ICON-1 room art, crisp and punched out of each
  coloured slant, no crash; picture `C:\Temp\phone-queue\results\263-lobby-room-icons\01_lobby.png` (not in git).
- **Note 9 look, ICON-a (12-10, phone-sweep queue 272, debug 13eed4f8a): PASS by the room-sweep worker.** The search
  palette (swipe down) lists Studio, Capture, Joy Brush, Sprite Lab, Avatar, Viz Lab, TextLab each with its room art; the
  Library's chips (Projects, Drawings, Sprite sheets, Avatars) wear the room art, cut out on the chosen Drawings chip.
  Every drawing there had its own picture, so a picture-less card was seen only on the emulator (run 48647658132).
  Pictures under `C:\Temp\phone-queue\results\272-lobby-palette-library-chips\` (owner media: not in git).

- 12-10 night (room-sweep, `claude/icon-a-rest`): floor fan (Record/Recording = Capture art, Studio, Sheets = SpriteLab, Characters = Avatar), Settings hub Studio and Recording section headers + chips, Editor / Camera video / Audio rows (`ic_room_capture_audio`), search-palette Settings rows, Library "Open in Studio" (item sheet + batch bar, `ic_send_to_studio`). One shared helper `ui/faditor/util/GlyphArt` (LibraryKindArt now uses it). Emulator `icon_rooms_rest` run 48687530974: fans, palette and hub seen with the art. Owed: Note 9 look; Library Open in Studio needs a video (not on the emulator); JoyBrush brush settings left to the JoyBrush lane.

## 12-18 ICON-a JoyBrush brush settings (jb-goto) — landed 84a97e468
- `ic_brush_settings` in the brush editor's title bar (before the brush name, dim ink) and on the ⋯ menu's "<brush> settings…"
  row. `ic_tool_tools` is not swapped in: the table above keeps JoyBrush's own set square for Tools.
- Proof: `BrushSettingsIconTest` (fails on joy-creator, passes at cfe4c5c5e). Note 9 look of the 12-10 rest (floor fan holds,
  Settings hub Studio / Recording) queued with HOV-a as note9 1170. Library "Open in Studio" still needs a video on the phone.
- **Note 9 look (12-18, note9 1170/1171): seen.** Floor fan holds show the room art (Setup: Recording, Studio; Packs);
  Library item sheet "Open in Studio" wears `ic_send_to_studio`; Settings hub Studio and Recording headers and rows (Editor,
  Camera video, Audio) wear theirs. Pictures `icon-*.jpg` in [screens/hov-a-note9-20261218](../screens/hov-a-note9-20261218/). ICON-a closed.

## 12-22 ICON-b: the five missing icons (icons lane)
- Owner's picks from [design/UI-Sound-and-setup-icon-options.html](../design/UI-Sound-and-setup-icon-options.html): Setup = Cog, Remote = Phone sending,
  Detect = The watching eye, Space = Pie with one slice out, Recently deleted = Bin with a clock.
- Drawables `ic_nav_setup`, `ic_nav_remote`, `ic_nav_detect`, `ic_nav_space`, `ic_nav_recently_deleted` in studiokit, made by
  [design/icons-sound-setup/build.py](../design/icons-sound-setup/build.py) (`--install`) from `draw.py`, the same one-path way as the 31 above.
- Wired: `LobbyFragment.addFloorWord` takes the word's art (Bits and Packs keep their glyphs); `SettingsCatalog` rows SPACE and
  RECENTLY_DELETED. Hover labels and spoken descriptions are unchanged.
- Seen on the cloud emulator, run 51094801281: [lobby floor](../screens/icon-b-20261222/lobby_floor.jpg),
  [Settings hub](../screens/icon-b-20261222/settings_hub.jpg). Note 9 look 12-24 (queue 1458): [all five](../screens/icon-b-20261222/note9.png). The two link rows in the old Storage settings screen
  have no icon and were left as they are.
