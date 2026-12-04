# Joybot's flight into a pop-up (BOT-5, 12-04)

Cloud emulator, phone profile (API 29, software GL, about 5 frames a second), on the dialog kit's debug bench
(`DialogBenchActivity`; its pink orb, top right, stands in for his button). Script
`tools/cloud/emulator/scripts/joybot_dialog_flight.sh`; runs 47410895505, 47413383604, 47415507801, 47417410801 and
47419499166 (raw recordings and logs are local under `build/cloud/`, not committed).

**On the landed code (rebased onto the kit on `joy-creator`), run 47424581708: 4 of 4 flew** (delete path 3 skim
281%, warning path 5 rocket 277%, error path 6 skim 278%, export path 1 rocket 276%; pictures ready in 6-15 ms).

**Before landing, run 47419499166: 4 of 4 pop-ups flew from his button**, each app start cold. The bench now marks its orb
with `JoybotOpen.markButton` as the rooms do, which opens his flight pictures ahead (132-766 ms on this emulator), so
every flight had them in 0-3 ms: delete (path 3, rocket, 278%), warning (path 6, skim, 278%), error (path 4, rocket,
277%), export (path 1, plop, 276%), all at 104 dp, rings faint. The delete flight's stage drew only 2 frames (the
emulator stalled 2.6 s on its first GL frame), and screen recording here keeps only frames that change, about 3 to 4 a
second, so most flights show in 1 to 3 recorded frames.

- `export_flight_frames.jpg` (run 47419499166): seven recorded frames from the export pop-up. The card comes up with a
  white ghost of him in the seat for a frame (the kit draws its Joybot before handing him to the flight; reported to
  the kit), then he drops onto the card with his thruster rings and trail, and lands in the corner seat.

How the runs got there: 47410895505 waited 260 ms for his pictures (2 of 4 flew; wait raised to 700 ms, a pop-in when
they miss, seat from his whole view). 47413383604: 3 flew, the error step lost to the emulator's own system process
running out of memory. 47415507801: 1 of 4, his pictures queued behind the pop-up's own act on Joybot's one picture
worker (they now open on the flight's own worker). 47417410801: 3 of 4, opening them cold took up to 1119 ms (they now
open as soon as a room's button is up).

Earlier frames:


- `warning_flight_frames.jpg` (run 47413383604): seven frames from the "Low space" warning. The card comes up and waits for his
  pictures. He comes out of the top right and dives head first down the right side, about 2.8 times his size, his
  thruster rings and trail behind him. Then he lands in the card's corner and his act takes over. The first frame shows
  the kit's one-frame flash of him at his seat before the flight (reported to the kit).
- `delete_landed.jpg` (run 47413383604): delete, after landing: his act (the clip over the bin) in the corner seat, faint rings.

His log for that run (tag `JoybotLife`): "flight into a pop-up: path 3, PLOP, 885 ms, swells to 281%, 104 dp, rings
faint, pictures in 709 ms"; "path 6, SCOOT, 859 ms, swells to 278%"; "path 4, PLOP, 1061 ms, swells to 278%".

Not judged here: smoothness (the emulator draws too few frames), how big he looks at the top of the swoop on a real
screen, and that at that size he is half off the screen's right edge on the paths that hug it. Those are the owner's
look on the Note 9.
