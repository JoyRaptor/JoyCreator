# AVA look: stop note (face scout, 11-28, stopped at the lead's word)

Landed on joy-creator: 3ed3e68b2 (code), bba1395a9 (records). Nothing of mine is unpushed.

## Sizes and spacing, card by card
- Done: description text 12 sp (Studio's DESC_SP) in PartsView, LandmarksScreen, FacePinsSection, MotionSections.note, StanceCard.note; chips (RoomChip: 32 dp pill, 13 dp sides, Studio's chip type and press); section labels and headings (RoomType); Perform's row of chips; take bar line.
- Left (not started): row and card paddings against Studio's sheets (ROW_INSET_DP 12, rows 46 dp min); running text still at 13-16 sp outside the five helpers (PerformPanel tick rows 13, LayersView names 14 and eye 16, StickSheet 13-15, PinWizard and SheetCutterView 13-15, RoomMenu 14, FaceWalkDrawer 13-14); Layers rail on the tablet (names cut: "Left Arm_W..."); the stage's round buttons (hover and size) against Studio's 30 dp / 52 dp icon buttons; the tablet and landscape AFTER sets for these changes (phone only so far: after-phone-3).

## Open watch: Topps missing from the stage
Seen once in a cards run (3131dbf02, from Motion on, selection box still drawn) and once in a shoulder run; not seen since in ten runs, incl. two 9-minute idle runs in Perform (AvatarIdleTest). No NaN found. AvatarCardsTest now counts the stage's drawn pixels after every step and fails with the walker's numbers if the character leaves it: if a cards run ever fails with "the character left the stage", that log is the first real evidence. Not root-caused.

## Harness notes
ActivityScenario.onActivity/close wait for an idle screen the room never gives on slow emulators: use Emu.resumed and finish the room yourself. Write Java test code with a file, not a shell heredoc (backslashes).
