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
| 1 | Studio's timeline is one drawn picture: a screen reader finds no name and no clip on it | fixed 12-23 (below); trims, transitions and a layer's switches 12-24; keyframes too |
| 2 | Studio's tool names cut at the biggest text; the picking bar and undo counts too | fixed |
| 3 | Avatar: "Hold to talk" and "Hold to blink" needed a finger held down; the open stage was told by colour only | fixed; head pad, walking stick, take strip and the stage's pins too, 12-24 (below) |
| 4 | Capture: the running time could not be read at big text; a paused film kept the recording dot | fixed |
| 5 | Words cut at the biggest text: lobby's Detect and Remote, Avatar's first cards, the filter's names, JoyBrush's menu tiles and Paper sheet | fixed |
| 6 | Icon words read aloud ("expand_more"); a nameless button behind the Library's chips | fixed |
| 7 | JoyBrush: recent colours were one nameless bar; the chosen paper was told by a ring only | fixed |
| 8 | More words cut at the biggest text: Studio drawers' slider names ("Pos X", "Level"), some Settings notes | Studio's slider names fixed 12-23 ([before and after](../screens/access-20261223/studio_sliders_before_after.png)); Settings notes 12-24 |
| 9 | Small buttons: Studio's transport row 29 dp, Detect's menu 24 dp, Joybot's copy and report 23 dp, JoyBrush's brush stars 27 dp and paper flags 24 dp, the sprite drawer 30 dp (Google asks 48) | Studio's play row and Detect's menu fixed 12-23 (48 dp tall; the row's buttons sit too close to be 48 dp wide; walk `access_targets`, emulator only); the rest 12-24, what was left on purpose below |
| 10 | The faintest greys are 2 to 1 against black (Google asks 4.5) | owner's pick, ACC-1e |

**Colour-blind:** recording and paused differ by sign as well as colour (after fix 4); chosen, warnings and delete
read without colour. **Animations off:** every room walked with them off and worked; Joybot still moves, by the
owner's rule.

**Told only by sound:** nothing found, by reading the code: the remote's ring, a silent or blocked microphone and
Joybot's voice are all written on the screen too.

## The second round (12-23)

- **Studio's timeline** (`TimelineAccess`, on `ExploreByTouchHelper`): the playhead, then the film, each layer and each
  sound lane, headings to skip by. "Film clip 2 of 3, beach. Starts at 3 seconds, 3 seconds long." Who it is kept
  together with and what it follows are said; who goes along is said before a move or a delete. Actions: pick, earlier,
  later (half a second), split at the playhead, delete; on the playhead: a second either way, next and previous cut and
  bookmark. It edits nothing itself: the editor's own movers do, so locks, questions and Undo are theirs.
  Proof: `StudioReaderTest` on the emulator (failed without it), with a film of 300 clips.
- **Avatar:** Blink or Talk held by a reader's double tap stayed held when the app was left; it lets go now
  (`AvatarHoldLetsGoTest`, failed before).
- **Message bars** stay, their Undo with them, for someone who has asked the phone for more time (`access_more_time`).
- **Sprite Lab, MusicScape, TitleScreen, the whole first run** walked at the biggest text (`access_sprite`,
  `access_music`, `access_title`, `access_first`). [Before and after](../screens/access-20261223/labs_before_after.png):
  TitleScreen's typed words were cut in half, MusicScape's looks read "Soun...". In Sprite Lab the sheet, the preview
  and the ghost counts had no name and the counts only a drag; which button, tab or frame is on is now told.
- **Icons read out as words** in 18 layouts ("handshake", "speed"): quiet now, `IconsAreNotWordsTest` keeps it so. The
  floating recorder's 39 were quieted by free1-screens the same night.
- MusicScape and TitleScreen freeze part-way on the emulator (MusicScape's sliders were not reached); the time goes into its drawing driver, not the app's code.
  Their main jobs were not finished there at the biggest text, nor tried on a phone.

- **12-24, pads that are dragged** (ACC-1b, closed): Avatar's head pad and walking stick offer Left, Right, Up, Down and Let go
  and say where they stand; the take strip goes a twentieth of the take at a time; every pin on the stage is a thing of its own,
  by name, picked and moved in steps, each step one Undo (`StageReader`). A keyboard's arrows do the same on the pads and the strip.
  Shared part for the next pad: `com.fadcam.ui.a11y.PadSteps`. TitleScreen's light pad has the same four actions.
  Proof: `AvatarByReaderTest`, `LightPadByReaderTest` on the emulator.

- **12-24, the rest of Studio's timeline** (ACC-1g, 1i, 1j, closed, a1c2321bee): each thing offers Start earlier, Start later, End
  earlier, End later (half a second, or the set step), and the new start and length are said, or that it cannot go further. A film
  clip goes as far as its footage, a layer up to its neighbour. A transition is a stop of its own between its two clips ("Transition,
  cross dissolve, 0.6 seconds long, between film clips 1 and 2"): Change the kind, Longer, Shorter, Delete; a clip with none after it
  offers to add one. Hide and Lock are each object's own, so a layer's heading sets them for all that is in it; Mute is the lane's.
  Hidden, locked and muted are said on the things too. Each is one Undo. Proof: `StudioReaderTest` (motion-emu `reader`, run 51571746972; failed
  without the change), [pictures](../screens/access-20261224/timeline_by_reader.png).
- **12-24, keyframes on Studio's timeline** (ACC-1h, closed): everything that has them says how many; a picked thing's come right after
  it, "Keyframe 2 of 3, position and size. At 3.5 seconds", a sound's with its volume. A press goes to one; actions: earlier, later (a tenth
  of a second, or the person's own step), bring to the playhead, louder, quieter, delete. The diamond beside a slider says whether
  there is a keyframe here and sets or clears one. Engine: `KeyMoments` (any timeline thing's keyframes in project time), words in
  `TimelineKeyAccess`. Proof: `StudioReaderTest` (failed before), `KeyMomentsTest` on the PC.
  Not there: sprite frame swaps, pan, sound cards', effects' and masks' keys, caption looks.
- **12-24, small buttons** (ACC-1d, closed): `TouchDelegates.growAll` shares the empty room between neighbours; nothing is drawn differently.
  Proof: `SmallButtonsTest` (failed before). Left small on purpose, all named: JoyBrush's paper flags 24 dp, the Library's chips 29, its
  colour pair 21, the pen monitor button 27, the lobby's "Or try the demo" 23, the chat's model name 29, MusicScape's row icons 31: bigger
  would mean moving things, which is the owner's to pick.
- **12-24, the biggest text** (ACC-1c closed, ACC-1f's emulator half): Settings' notes wrap as far as they need. MusicScape's 52 sliders
  reached at last: all named, a finger moves them; their numbers stood as "0.7" over "5" and are whole now (`MusicScapeBigTextTest`).

**Not covered:** real TalkBack, a real phone (ACC-1f, needs the owner's yes).

## After the restart (12-24, 10:55): store icon and banner (SH2-g), two store pictures, small-phone hunt

Branch `claude/store-2` (worktree relaxed-benz-cf2bcd, local branch `store-2`), based on joy-creator a514b90aea. Nothing of it is landed.

- **Landed before this:** store pictures 4aa36aa485, accessibility 11819a0de2.
- **Done, on the branch:** three banner drafts and two icon drafts (`tasks/show/store-drafts/banner_*`, `icon_*`, made by
  `tools/show/compose_store_art.py`); store picture 3 with narrow chat bubbles clear of the fox (`tools/show/pop_studio_wip.py`, reads
  `build/parts/store/`); the app icon on Android 7 is whole again (only the top half of a clapperboard showed; not built or tried yet).
- **Half done:** banner b still shows the "SCENE / Empty" strip under Topps, and picture 2 "No take yet": both wait for the new pictures of
  Topps with a real take. The walk of every room at the biggest text and largest display size (320 x 569 dp) is running; nothing read yet.
- **Cloud runs to read:** 51617188030 (`StoreAvatarTest`, `StoreWideAvatarTest`, pictures `avatar_8_recording_*`, `avatar_9_take`,
  `avatar_9_playing_*`); 51616780734 (twelve `small_*` scripts, phone33). For the second, per folder:
  `python tools/cloud/emulator/access_faults.py <folder> cut reach small`, then look at the pictures.
- **Next:** picture 2, tablet 2 and banner b from the first run; README words, alt texts, STATE and POINTS (SH2-g's last point is the owner's
  choice); then mend what the walk finds, failing test first; build; land.
