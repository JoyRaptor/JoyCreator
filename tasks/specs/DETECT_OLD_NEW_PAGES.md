# Detect: the old screens beside the new (FR1-d5, d6, d7; the gallery, FR1-d4, waits for the owner)

29 December. The rebuild on `claude/detect-wall` wrote Detect's pages anew and removed the old ones. No old screen may go
before the owner says yes, so the old ones are back, exactly as they were on `joy-creator`, and Detect's own menu chooses.
Nothing in Settings.

## What opens

| | When nothing was chosen | The other, and where to choose it |
|---|---|---|
| The gallery | the classic one (`ForensicsGalleryFragment`) | the built photo wall (`DetectWallFragment`): menu, "New photo wall" |
| The menu | ours (`DetectMenu`) | the classic side menu (`LabSidebarFragment`): menu, "Classic pages" |
| The activity page (d6) | ours (`ActivityPageFragment`) | `ForensicsInsightsFragment`, with "Classic pages" |
| The export (d7) | ours (`MomentExportFragment`) | `ForensicsExportCenterFragment`, with "Classic pages" |
| A picture's details (d5) | ours (`MomentInfo`) | `ForensicsEvidenceInfoBottomSheet`, with "Classic pages" |

The usual answers are two constants in `forensics/ui/DetectChoice.java`: `NEW_WALL_BY_DEFAULT` (false) and
`CLASSIC_PAGES_BY_DEFAULT` (false). The choices are kept under `detect_wall_new` and `detect_pages_classic`.
The classic side menu has the row "Classic pages" too: that is the way back to ours.

`ForensicIntelligenceFragment` keeps its name, because the app opens Detect by it in two places; it shows whichever gallery
is chosen. With the classic gallery and our menu, the menu shows the classic gallery's own look (covered pictures, pinboard,
clip, tape) in place of the wall's.

## Do d5, d6 and d7 depend on d3 (the watching for movement)?

No. Nothing here touches the camera, `RecordingService` or `cc.joycreator.watch`. They can land without d3 and d3 without them.
Among themselves the three pages were separate commits on `claude/detect-wall` and stay so; what is shared is the one choice.

## The export, old and new compared (d7)

`tools/jvm-harness/MomentExportOldNewTest.java` (in `run-detectmoments.sh`) writes the same moments with the old page's code
(`OldExport`, the old writing with the pictures handed in) and with ours.

- Alike: 40 exports of 0 to 274 moments as the app makes them have the same file names and the same pictures byte for byte.
  The list (`manifest.json`) is the same sign for sign, but that ours adds `"file"` to each line: which picture belongs to it.
- A picture that is gone: the old export stops with an error and nothing is saved. Ours leaves it out, says so, saves the rest.
- Two pictures of one name: the old export stops with an error. Ours keeps both, the second with `-2`.
- A tab in a name, or a sureness that is no number: the old list is then not JSON a reader takes. Ours writes `\u0009` and `0`.
- Order in the file: the old one writes the list first, ours last. A reader finds both by name.
- An ending that is no ending (`.j_g`): the old one keeps it, ours calls the picture `.jpg`.

Not compared here: the old page run on a phone. The comparison uses its writing code as it stands, not its screen.

## What a real phone must still show (the Samsung)

1. Detect opens with the classic gallery, with real moments from a take; the menu button opens our menu.
2. Menu, activity page: hours and counts agree with the classic summary (tick "Classic pages", open it, compare, untick).
3. Menu, export: "Save as one file" with the phone's own folder picker; the ZIP opens on a computer; then the same with
   "Classic pages" ticked; both hold the same pictures.
4. A picture opened from the gallery, its details: ours, then the classic sheet with "Classic pages" ticked.
5. "New photo wall" ticked: the wall replaces the gallery at once, also where Detect is a room of its own and where it lies
   over another room (both ways of opening it); selecting, saving and deleting on it; unticked: the classic gallery is back.
6. Turn the phone with each gallery open and with the menu open: nothing lost, nothing shown twice.
7. Both choices are still as set after the app was closed.

## Emulator

`tools/cloud/emulator/scripts/detect_choice.sh` draws sixteen moments, pictures each screen in both forms and prints CHECK
lines for points 1 and 7 and for each tick. It cannot stand in for a real phone's pictures, folder picker or turning.
