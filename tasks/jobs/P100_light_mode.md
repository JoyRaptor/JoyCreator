# P100: Light mode, everywhere, as a setting (dark stays the default)

**Milestone:** M1 (wave 1)  ·  **State:** 🔨 card written, tokens next  ·  **Owner:** room-sweep worker (Claude Opus 5.5, side session of the 12-09 orchestrator)  ·  **Checked:** 2026-12-10 against `9828af00b`

## Why it matters (for the user)
Some people (and some rooms, in daylight) want a light app. The owner chose a full light look as one setting, with the house rule
unchanged: greys fade a busy screen, colour only guides. Dark stays the default for everyone.

## The owner's picks (12-10, options page `.claude/artifacts/P100-light-mode-options.html`, a214ab8c1)
"Light mode picks: mixed · A2 B2 C1 D1 E3 F1 G1 H2", with B overridden:
- **A2 Everywhere:** every screen, making rooms too.
- **B (his own):** a three-way switch **Dark / Light / Phone** (Phone follows the phone's dark setting), drawn as **a moon, a sun and a
  phone icon only, no words**, each with a hover label (rule: every button gets a hover label).
- **C: the white is a setting.** **Paper white #FFFFFF (C1) is the default**; **warm off-white #F7F6F2** is the other choice, picked in
  Settings just under the theme switch.
- **D1 Grey on light:** cards a step greyer than the ground, no borders (the dark rule turned over).
- **E3 Same fills, deeper text:** chosen chips keep the bright cyan fill with the icon cut out; text and thin lines use a deeper shade
  of cyan, magenta, amber and red.
- **F1 White frost:** see-through white with blur (drawers stay see-through; Frost adds blur only, as in dark).
- **G1 Same room colours:** the room gradients as they are.
- **H2 A light version of the logo:** a solid two-colour logo drawn for white (new art: visual-assets lane).

## Never changes
The pictures people make and watch: JoyBrush canvas and paper, Studio's video and preview picture, VisLab and TextLab renders, the
Avatar stage, SpriteLab cells, every thumbnail and still, and Joybot's art. Only the app around them goes light.

## Done when
- [ ] Settings > Appearance has the moon / sun / phone switch (hover labels on each) and, under it, Paper white / Warm off-white; the
      choice survives a restart; Phone follows the system and changes with it.
- [ ] Every screen in every wing reads right in light (lobby, Library, Settings, Joybot chat, Studio, JoyBrush, VisLab, TextLab, Avatar,
      SpriteLab, Capture, Records/player, Recently deleted, sheets, dialogs, toasts, drawers), on both whites.
- [ ] One before-and-after shot per room, dark vs light, in `tasks/screens/` (emulator first; the owner's look on his Note 20 last).
- [ ] The canvas and video pictures are identical in dark and light (a check compares a render made in each).
- [ ] Contrast checked by a host test for both light grounds (text 4.5:1, quiet text 3:1, the ThemeColors pairs).
- [ ] A host check stops new hard-coded UI colours outside the colour table (a ratchet: the count only falls).
- [ ] The light logo in the lobby and wherever the logo shows on white.
- [ ] STATE.md row (entry point Settings > Appearance; proof level; Joybot help topic "light mode").

## Where it stands (12-10)
- **P101 (two built-in themes) and P094 (theme packs) are done**, but they paint only the inherited FadCam screens (Settings, Records,
  Capture, Trash, About) through XML theme attributes (`ui/theme/ThemeSpec`, `ThemePackSkin`, eight keys in `ThemeColors`). The
  lobby, Studio, labs and rooms use the fixed Joy palette.
- **The Joy palette is 45 compile-time constants** in `studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java`
  (`public static final int GROUND = ...`), used about 2,440 times. javac copies a compile-time constant's value into every class
  that reads it, so the palette cannot be swapped by changing the table at run time.
- Colours written straight into code: about 670 `0xFF......` literals in 148 Java/Kotlin files and about 100 `Color.parseColor`;
  about 2,150 `#hex` values in res XML (layouts, drawables, colours). Many are art (icons, Joybot, paper) and stay.

## W1-P100a progress (branch `claude/p100-light`)
- **Step 1 (317abddd1):** the 20 ground/grey/ink colours in `Studio.java` are set at start (`Studio.use`), Dark = today's values to the
  digit, Light on paper white or warm off-white; four text-only state shades (`ARMED_TEXT`, `LIVE_TEXT`, `CAREFUL_TEXT`, `DANGER_TEXT`,
  the bright colour itself in dark); `StudioMode` resolves moon / sun / phone. `StudioPaletteTest` 178/178 (dark snapshot
  `tools/jvm-harness/studio_dark_palette.txt`; it caught deep amber and deep cyan short of 4.5:1 on panels, deepened to 4.7:1; a planted
  one-digit dark drift fails 4 checks).
- **Step 2 (fb401c4a3):** `FadCamApplication` applies the stored choice first thing; Settings > Appearance has the row under Theme
  (`ui/theme/LightModeRow`, `LightModeStore`); a change asks "Restart to change colours?" (Restart now / Later). Restart is never
  automatic: in Phone mode a change of the phone's setting shows at the next start. Emulator script `light_mode.sh`.
- **Step 3 (next): the XML twin.** Finding 12-10: the app ALREADY follows the phone's day/night through a DayNight theme, and
  `res/values-night/colors.xml` still holds 9 old FadCam colours (pure red #FF0000 stop, #4CAF50 start, #FFA500 pause, grey bars and
  headings) that show only when the phone itself is dark; the day file uses the Joy tokens. So today's dark look differs by phone
  setting. Step 3 settles it: dark = one look whatever the phone says (the Joy-token day values), light = a `notnight` twin forced only
  when light is chosen.

## Plan (each step one POINTS row)
1. **W1-P100a tokens and the setting.** `Studio` colours become fields set once at start (`static int`, not `final`), from a Dark set
   (today's values, unchanged) and a Light set (D1 greys, E3 deeper text shades, C1/C2 ground). The mode is read in
   `Application.onCreate` before any screen; changing it restarts the app's screens cleanly (fields computed from the palette when
   their class loads then pick up the new values). The XML themes get a light Joy Creator twin so inherited screens follow.
   Settings row: moon / sun / phone + Paper white / Warm off-white. Host tests: contrast pairs for both light grounds; the Dark set
   equals today's constants exactly (dark must not move a pixel).
2. **W1-P100b shared kit:** SheetKit, StudioDialog, dialog kit, chips (ON = solid cyan with the icon cut out stays), Ui helpers, toasts,
   frost drawers (white frost), hover labels, Joybot bubble.
3. Per-wing sweeps, each with before/after shots: **c** lobby, Library, Settings, Space, Joybot chat; **d** Studio; **e** JoyBrush (its
   lane's files: agree first); **f** VisLab + TextLab; **g** Avatar + SpriteLab; **h** Capture, Records/player, Recently deleted and
   the other inherited screens.
4. **i** light logo (visual-assets lane). **j** the colour ratchet check and an emulator script that shoots every room in both modes.

## Files and traps
- `Studio.X` used in a `switch` case or an annotation would stop compiling once the field is not final: none found (12-10 scan).
- Fields like `static final int X = Studio.alpha(Studio.SUNK, ...)` (e.g. `LayerRowRenderer.COLOR_HEADER_BG`) are computed when their
  class loads: correct as long as the mode is set before any screen and a mode change restarts the screens.
- Accent colours come from the global palette (rule 11-22): the deeper E3 text shades go in the same table, not per screen.
- dp values stay as drawn; drawers never opaque. Never change a picture's colours (see Never changes).
- Other lanes: JoyBrush files (JoyBrush lead), Avatar room (Avatar lane), motion-blur files: ask on BOARD before sweeping them.
