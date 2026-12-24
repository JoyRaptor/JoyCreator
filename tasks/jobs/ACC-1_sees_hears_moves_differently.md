# ACC-1: the app for someone who sees, hears or moves differently

**Ask (orchestrator, 2026-12-23):** room by room on the emulator, first screens and main jobs: the phone's biggest
text, a screen reader reading every button by a sensible name, colour-blind views, animations off, buttons big enough
for a shaky hand. Worst first with pictures; fix the plain ones; a changed look goes in one picture of options.

Pictures: [before and after](../screens/access-20261223/before_after.png),
[colour-blind views](../screens/access-20261223/colour_blind.png),
[the greys, three ways](../screens/access-20261223/greys_options.png).

## How it was looked at

- Emulator only (phone33), text at 2.0 and again at the usual size, all animations at 0.
- No TalkBack on the emulator image and nothing downloaded: the walk writes down what Android hands a screen reader
  for every view (name, chosen, can be pressed). **Not tried with real TalkBack, nor on a real phone.**
- Run again: `tools/cloud-build.ps1 emulator <branch> access_rooms phone33` (also `access_rooms_usual`,
  `access_studio_tools`, `access_studio_tools_usual`, `access_studio_filter`, `access_studio_drawers`, `access_joybrush`, `access_first`,
  `access_labs`, `capture_access`). `access_faults.py <folder>` ranks what is wrong; `access_fixed.py <folders>` is
  PASS or FAIL for each fault fixed here.

## Worst first

| # | What | State |
|---|---|---|
| 1 | Studio's timeline is one drawn picture: a screen reader finds no name and no clip on it | open, ACC-1a |
| 2 | Studio's tool names cut at the biggest text; the picking bar and undo counts too | fixed |
| 3 | Avatar: "Hold to talk" and "Hold to blink" needed a finger held down; the open stage was told by colour only | fixed; head pad, take strip and stage still finger only, ACC-1b |
| 4 | Capture: the running time could not be read at big text; a paused film kept the recording dot | fixed |
| 5 | Words cut at the biggest text: lobby's Detect and Remote, Avatar's first cards, the filter's names, JoyBrush's menu tiles and Paper sheet | fixed |
| 6 | Icon words read aloud ("expand_more"); a nameless button behind the Library's chips | fixed |
| 7 | JoyBrush: recent colours were one nameless bar; the chosen paper was told by a ring only | fixed |
| 8 | More words cut at the biggest text: Studio drawers' slider names ("Pos X", "Level"), some Settings notes | Studio's slider names fixed 12-23 ([before and after](../screens/access-20261223/studio_sliders_before_after.png)); Settings notes open, ACC-1c |
| 9 | Small buttons: Studio's transport row 29 dp, Detect's menu 24 dp, Joybot's copy and report 23 dp, JoyBrush's brush stars 27 dp and paper flags 24 dp, the sprite drawer 30 dp (Google asks 48) | Studio's play row and Detect's menu fixed 12-23 (48 dp tall; the row's buttons sit too close to be 48 dp wide; walk `access_targets`, emulator only); the rest open, ACC-1d |
| 10 | The faintest greys are 2 to 1 against black (Google asks 4.5) | owner's pick, ACC-1e |

**Colour-blind:** recording and paused differ by sign as well as colour (after fix 4); chosen, warnings and delete
read without colour. **Animations off:** every room walked with them off and worked; Joybot still moves, by the
owner's rule.

**Not covered:** VisLab, SpriteLab, TextLab and MusicScape's own screens, the pages after the first in the first-run
set-up, sound told in writing (ACC-1f).
