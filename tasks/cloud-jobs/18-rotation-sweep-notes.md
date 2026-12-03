# Job 18: rotation sweep: turn every screen sideways and back, and note what breaks (owner, 12-02)

**His words:** "In the capture room, rotating to landscape and back to portrait really jacked up the display. The settings went wide
across the whole width, but it was cropping on the left and right with black on both sides. When I rotated back to portrait it was
super thin. Something with the padding or masking. Make sure all our windows look really good rotating back and forth between landscape
and portrait, for everything across the entire app."

**This job finds and records; it fixes nothing** (job 19 fixes).

1. **The script:** write `tools/cloud/emulator/scripts/rotate_sweep.sh`, modelled on `topbar_orient.sh` and `explore_rooms.sh`, using
   `lib_app.sh` helpers (`choose_folder`, `seed_picture_project`). For every room and screen you can reach (lobby, Library, Settings,
   Capture / screen recorder, Studio editor and its main drawers, JoyBrush, SpriteLab, VisLab, TextLab, Avatar Studio, Joybot chat,
   Trash), take a screenshot upright, then sideways, then upright again. Name the shots `<room>_1_up.png`, `<room>_2_side.png`,
   `<room>_3_up_again.png`. Use the `adb shell settings put system user_rotation` / `accelerometer_rotation` pair the existing scripts
   use (this is an emulator, so changing rotation settings is fine), and set it back at the end. At most two runs to get it working.
2. **Run it on the cloud emulator.** Dispatch `.github/workflows/emulator.yml` with the GitHub API (the token is in `GH_TOKEN` / the
   checkout credentials; inputs `ref` = your branch after pushing it, `script` = `rotate_sweep`, `profiles` = `both`). Wait for it, then
   download the artifact and look at each trio of screenshots.
3. **The report:** write `tasks/audits/ROTATION_SWEEP_20261202.md`, one row per screen and profile: does it look right upright,
   sideways and upright again? Describe exactly what breaks (cropped, black bars, squashed, content too wide or too thin, controls off
   screen, state lost) and point to the likely file (its layout or `onConfigurationChanged`, and whether the activity handles
   `configChanges` itself). The Capture room is the known case. Put the worst first.

You can't push to joy-creator; push only your own branch so the emulator can build it.
