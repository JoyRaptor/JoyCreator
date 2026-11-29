# The room's look as Studio's sibling (AVA look, 11-28)

The owner (11-28), on Perform: "Random blank spots, terrible layout, emoji buttons, off spec round overs etc, dosnt look at all like
the studio". Pictures taken on the cloud emulator by `AvatarCardsTest` (every card of the four stages, the menu, the pin wizard, the
joystick sheet), halved and saved as JPEG.

| Folder | What | Tree |
|---|---|---|
| `before-phone/` | the room before (Pixel 4, portrait) | joy-creator `4c0a7945f` |
| `before-landscape/` | the room before (Pixel 4, landscape) | joy-creator `47fb6a6fa` |
| `studio-reference/` | Studio taken the same way (`explore_studio`, phone and tablet): its library and New Project sheet | joy-creator `47fb6a6fa` |
| `after-phone/` | after looks 1 to 3: Studio's icons, greys and faces | `3131dbf02` (landed in `30fcceab5`) |
| `after-phone-2/` | after the Perform trim, one room chip, whole take bar, drawing tiles (Pixel 4, portrait) | `002614291` |
| `after-phone-3/` | Perform shows only the character, chip rows fade at the edge, descriptions in Studio's 12 sp (Pixel 4, portrait) | `3ed3e68b2` |
| `after-landscape/` | the same, Pixel 4 landscape | `7143d24db` |
| `after-tablet/` | the same on a tablet (Pixel Tablet, portrait) | `501221210` |

The tablet freeze (run 46150222288, nothing taken for 25 minutes) was the test, not the room: the screen answered every watchdog
ping. `ActivityScenario.onActivity` waits for an idle screen and the room draws every frame; the tests now find the room with
`Emu.resumed`. The tablet set is in `after-tablet/`.

What changed (each its own commit):
1. **Face sheet**: the face's settings in a Studio sheet behind a Face settings chip; no half-width column beside the head pad.
2. **Icons**: the top bar, stage rail and take bar draw Studio's Material icons, borderless, in Studio's ink (no typed marks on grey
   filled circles); on = solid cyan (recording red) with the icon cut out. Ticks and the layers' eye are Studio icons too.
3. **Greys**: every zinc grey written as hex is now the Studio role it plays (`RAISED`, `PANEL`, `SURFACE`, `INK`, `LABEL`,
   `INK_DIM`, `INK_FAINT`, `INK_OFF`, `GUIDE`).
4. **Faces**: body text in Studio's body face, section labels mono and upper case as Studio's sheets, headings and the panel's
   name in its display face (`ui/RoomType`).

5. **Perform trimmed (11-28, the lead's list)**: Mic, Face, its settings, Joystick and Walk settings are one row of words under
   the pads (they were pictures squeezed against the stick pad, with Walk settings alone on a row); the take bar's "No take yet"
   line wraps to two lines; the Set up tiles show the whole drawing (the head's first one was a white box: its upper lid); one
   `RoomChip` for every card's chips. `AvatarCardsTest` checks all three and fails on the old code.

6. **Perform shows only the character; rows fade; description size (11-28, the lead's second list)**: the cyan box and the over-bright
   face in Perform were the Spotlight look of the part left in hand (everything else dimmed, the part not), not a texture bug: the
   stage no longer draws the part in hand in Perform. The sideways chip rows (moods, buttons, the chip row, Motion's) fade at the edge
   (`RoomChip.fadeEdges`) instead of cutting a word. Running description text is `SheetKit.DESC_SP` (12 sp), was 13.
   Checked by `AvatarCardsTest` on the phone (all pass); not run against the old code (the checks fail by construction there:
   the stage had no switch to read, the text was 13 sp).

Still to do: sizes and spacing card by card against Studio's sheets (first card, description size, done), Topps missing from the stage in one
run (not reproduced since; see the hand-over).
