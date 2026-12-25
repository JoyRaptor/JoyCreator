# ANI-1: Puppets, sprites, SpriteLab and Avatar

**Milestone:** M1  ·  **State:** 🟡 built 9-13 to 9-16; little phone proof since  ·  **Owner:** open (the "Puppeteering UI design research" session is stale: last real work 9-17; start fresh from this card)  ·  **Checked:** 2026-10-27

## 12-09: SpriteLab clips send as a GIF (VisLab + SpriteLab worker)

- Clips pane > tap a clip > "Send as GIF" (beside the SpriteLab trio worker's big P057 preview). Cloud emulator 7/7,
  run 48391529656; not phone-seen.

## 12-06 evening: Note 9 check (owed-checks session)

- ✅ Lone Dangle fix landed on `joy-creator`. Note 9 (combined test build of the parked fixes): one Pin on the chest, a lone Dangle on the tail tip of a stick figure: the figure stays upright at 0:00 and while playing. Not seen: a live take where the tail swings and settles; replay after reopening.

## Why it matters
Animating characters is one of the studio's headline wings, and the largest built-but-unproven block in
the app. Puppet code has barely changed since 9-17, so this card is still accurate.

## Done when
- [ ] Puppeteering is proven on a phone: place pins, key a pin, record a live take, drag a performance on the
      tape, tap a bone, watch a tail swing, rotate a rigged picture.
- [ ] The finish ledger's open rows are closed or parked by the owner.
- [ ] Sprites have their three missing doors (or the owner moves them after launch).
- [x] An owner decision on Avatar Studio for launch: **it ships** (owner, 11-22: "Avatar Studio will ship in Joy Creator"). The room that ships is the redesign, [AVA-1](AVA-1_avatar_studio_redesign.md), built into the phone after its web pilot is finished; the earlier recommendation (present but not reachable) is withdrawn.
- [ ] STATE §5 rows updated.

## Where it stands
- Puppet engine complete through stage 12; the 9-16 finish sweep traced every control and fixed nine dead knobs
  ([finish ledger](../PUPPET_FINISH_LEDGER.md)). Keyframes and live takes are 🟢 (the owner confirmed the live-take
  loop on 9-16); the tape drags, fitted easing, helper strip, marionette badge, Start over and rotated-picture pins are 🟡.
- Since then: pin links (a prop follows one pin, 9-29; sprite pin links 10-15) and restyles only.
- Sprites: corner pin and the transform surface are 🟡 (see [STU-1](STU-1_studio_phone_backlog.md)).
- STATE §9: saved sprite animations and cell names are write-only (#11, #12), and sheets live inside one project (#13).
  Joybot can now name cells (10-15), so #12 may be partly fixed: check.

## What is left
- [ ] Phone-prove the basics above on the Note 9 with a throwaway rigged picture.
- [ ] Finish ledger §C: C1 timeline grab bar (the diagnostic prints `moves=`); C2 the overlapping corner widget
      (needs the owner's screenshot, S11); C3 the "Everything" chip (owner, S11); C4 face/voice drivers (its own spec);
      C5 holes in traced artwork and C6 sliver triangles (engine; C6's collapse fixed 11-28, see below); C7 hover labels (app-wide) [C7 puppet + sprite + avatar screens: done 2026-11-04, see strings_hover_puppet.xml; not compiled].
      12-04 C4: voice built (Follow voice on a pin, [result](../cloud-jobs/results/puppet-follow-voice.md)), phone check owed; face driver written up there, not built.
- [ ] Sprite read-back, the "three missing doors": saved animations as chips, cell names on chips and the tape,
      a sheet library across projects ([SPEC_20260910_SEMANTIC_CELLS](../SPEC_20260910_SEMANTIC_CELLS.md) §5). The old roadmap put this after launch; ask the owner. 12-04: built (From another project, names on the tape); tick after a phone look.
- [ ] Sprite warp net looks detached from the sprite (owner report 10-15; see [STU-4](STU-4_studio_sweep_leftovers.md)). 12-04: fixed two causes in code (flipped sprite or title: box and bend dots were mirrored; left-corner pulls resized instead of distorting). Tick after a Note 9 look.
- [x] (list written 11-13: [SPRITELAB_PARITY_20261113.md](../SPRITELAB_PARITY_20261113.md); the gaps are still to build) SpriteLab web tool (`tools/spritelab/SpriteLab.html`) vs the phone editor: list what the web tool does that the phone
      cannot (phone-first rule) and the per-cell transforms the sprite format must hold.
- [x] Avatar Studio: an owner decision for launch. Made 11-22: it ships, as the AVA-1 redesign.

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): sheets from other projects pass
- ✅ Studio > Add > Sprite > "+ Load sprite sheet" > "From another project...": a list with thumbnails and
  "sheet · project"; picking Starguy brought its picture, animation and named cells (`36_`, `37_` in
  `tasks/screens/phone-sweep-20261205/`).
- ✅ Holding the cell named "surprised": the name shows on the sprite's tape and "cell 3 surprised" under it (`38_`).

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): follow voice and flipped sprite pass; 🔴 a lone Dangle with one pin turns the whole figure
Throwaway video project, a drawn stick figure with a sideways tail added as a picture, a voice-with-rain sound layer
under it, a Starguy sprite. Screens in `tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Lone Dangle pin on the tail tip, with ONE ordinary pin (middle of the figure) | **FAIL**: the whole figure turns about 90 degrees onto its side at 0:00 (`43_`). One Undo puts it upright |
| Same with TWO ordinary pins (middle and head) | The tail hangs; the unpinned legs are dragged round with it and the body leans (`44_`) |
| Follow voice (Head, Down, Medium) | PASS: 87 keys on the pin's tape, the head moves with the sound in playback, one Undo removes them all, Redo brings them back (`42_`, `45_`, `46_`) |
| Follow voice (middle pin, Right, A lot) with the Dangle on the tail | The body moves; the tail end moves further than the body. Whether it swings of its own could not be judged: its tip hung below the frame (`50_`) |
| Flipped sprite: Bend on, drag the left dot | PASS: the left side follows the finger (`47_`) |
| Flipped sprite: hold a left corner > Free, drag (bottom-left and top-left) | PASS: that corner bends and stays under the finger (`48_`, `49_`) |

**Lone Dangle repro:** video project > add a picture of a figure > hold it > person icon (Puppet) > Pin, tap the middle
of the figure > Dangle, tap the tip of a tail that has no bone. Not fixed here.
- Follow voice: after the first press nothing on screen changed for more than 6 seconds before the keys appeared (not
  timed closely).
- Not tried: export of any of this, replay of a Dangle after reopening the project, flipped titles.

## 12-06 lone Dangle tipping: FIXED on a side branch, not landed yet (resume here)
Branch `claude/dangle-tipping-20261206` (not merged into `joy-creator`; the owner asked to wrap up for cloud credits).
- **Cause:** the dangle bake started every chain hanging straight down from its anchor and gravity held it there. A tail
  drawn sideways was dropped under the middle pin at 0:00; with one ordinary pin, two handles can only show that as the
  whole figure turning onto its side (with two pins, the legs got dragged round).
- **Fix:** puppet dangle chains now rest in their DRAWN shape (`DangleSim.Params.holdRestShape`, set by
  `PuppetDangleBake`): left alone nothing moves; when the anchor moves the tail lags, swings past and settles back.
  Gravity becomes how hard it pulls back. The avatar preview keeps the old hanging behaviour (flag off by default).
- **Proof so far:** puppet harness all green (new checks for the exact Note 9 case, the two-pin case, lag/swing/settle);
  cloud Studio tests passed (run 47708841182); debug APK built (run 47708838456). Cloud emulator before/after runs with
  the new script `dangle_lone` both completed (47708973961 on joy-creator, 47708977336 on the branch) but their
  screenshots were NOT looked at yet (fetch with `cloud-build.ps1`, compare `closed_at_zero`). Artifacts expire after a few days.
- **Owed:** the Note 9 check (repro above; expect the figure upright at 0:00, then a short live take: tail swings and
  settles), then land on `joy-creator`, flip STATE row `avatar.dangle-lone-pin` and roadmap row 19 / ANI-1.

## Specs, handoffs and evidence
- [SPEC_20260915_PUPPET_UI.md](../SPEC_20260915_PUPPET_UI.md), [SPEC_20260904_PUPPET_ARCHITECTURE.md](../SPEC_20260904_PUPPET_ARCHITECTURE.md), [PUPPET_FINISH_LEDGER.md](../PUPPET_FINISH_LEDGER.md)
- JoyBrush's puppet and character boards are separate: JoyBrush roadmap, specs JB-7.01 and JB-7.04.

## Files and traps
- `app/.../ui/faditor/puppet/**`, `ui/faditor/sprite/**`. Use a throwaway project, never his real ones.

## Phone results, 2026-11-13 (anim-labs lane, Note 9, build of 374fe099f, throwaway project "Animation test")
- ✅ **AN-09 bend (partly):** selected a sprite, Bend on, dragged the centre point and the top-left corner point with a finger: the sprite bent in the preview each time, one undo step per drag, two undo taps put it back flat. Screens: `tasks/screens/anim-labs-20261113/`. **Not checked:** preview equals an exported frame; the yellow corner-pin squares; a drag started within ~20 px of the screen edge opens the phone's camera (Samsung edge gesture, not the app).
- ✅ **VisLab lobby hero sheet (c32a62808):** leaving the room after ~9 s wrote `hero-<t>.jpg` and `hero-<t>.5x4.sprite.webp` (135 KB, 1280x576, 20 distinct moving frames), old pair gone. Lobby playback not seen: the lobby side (`LobbyHeroMotion`) had not landed.
- ❌ Not yet run (no rigged picture project found; needs one made): AN-06 pins, key, live take, tape drags, bone tap; AN-07 tail swing; AN-08 grab bar.

### Note 9, 11-13 evening (same throwaway project, own test picture of a figure with a tail)
- ✅ **Where the puppet lives:** hold a picture in the preview, Image drawer, person-icon "Puppet" tab (Grab, Pin, Stiff, Dangle, Free, Bone; Selected / Character / Recording).
- ✅ **Place pins:** two Pin-type pins placed by tapping the picture, auto-named "Waist" and "R.Hand", one undo step each (undo counter 3 after pins).
- ✅ **Key a pin:** the diamond made a key on R.Hand at 0.844 s (diamond turned green, undo counter 4, a key mark on the tape).
- ❌ Not proven: moving a pin and playing it back, live take, tape drags, bone tap, dangle tail swing (AN-07), grab bar (AN-08), rotated-picture pins, hole/depth sliders. The drawer re-lays-out after the first pin (tool row moves down ~180 px), so scripted taps by fixed coordinates missed; a second pass should screenshot between steps.
- Found, not fixed: none a bug yet. A drag from the screen's right edge opens the camera (Samsung edge gesture).

### Tablet (Tab S8 Ultra, landscape), 11-13 night, own build of this worktree, same figure picture in the old "Untitled" project
- ✅ Image add via the picker, Puppet tab, one Pin-tool pin ("Waist") placed: works on the tablet as on the Note 9. The tablet's picker opened the Files app straight away, no chooser.
- ❓ **Possible bug, not confirmed:** after the first pin, choosing **Free** and then **Dangle** and tapping the figure (a hand, then the tail tip) placed no pin (undo count stayed 7). The Free tap landed on the depth slider (the drawer's controls sit over the picture on the tablet), the Dangle taps on empty picture area did nothing visible. Needs a re-run with the drawer pulled down, or a check whether Dangle/Free need a pin selected to hang from. Screenshot: `tasks/screens/anim-labs-20261113/tablet_puppet_dangle_tap_no_pin.png`.
- ❌ Still not run: moving a pin and playing it back, live take, tape drags, bone tap, dangle swing (AN-07), grab bar (AN-08), VL-01/03/04 and the merged VisLab fixes. The folder-choice step was already done on the tablet (it opened straight to the lobby).

### Tablet re-check, 11-14 (build 1d56a6cf4 as the owner installed it)
- ✅ **Dangle placement is NOT a bug.** After the first pin the Puppet drawer grows (tool row, Selected panel, depth slider, Active / Reach ring) and sits over the top of the picture; taps there reach the drawer, not the picture. A Dangle tap on the leg (below the panel) placed a "Base" dangle pin at once, and its panel showed Springiness / Settle / Mass and "Simulated — no keys to edit". Screenshot: `tasks/screens/anim-labs-20261113/tablet_dangle_placed_low.png`.
- 🟡 **Usability finding (for the owner, not fixed):** on the tablet in landscape the drawer covers most of the picture, so pins on the upper body or hands can only be placed after collapsing the drawer. The first pin is easy because the drawer is small until a pin exists. A pin-placing pass should pull the drawer down (handle under the preview) or the placing taps should pass through the drawer's empty area.
- ✅ Playback with a puppet and a dangle pin in the clip plays (the figure stayed still: nothing was keyed, so there was nothing to swing).
- ❌ Still not seen: a dangle swinging after a keyed pose change (AN-07), moving a keyed pin and replaying it, live take, tape drags, bone tap, grab bar (AN-08), VisLab checks.
- Slip to note: one stray tap on JoyBrush's canvas (a playground drawing on the tablet) happened when the lobby opened JoyBrush instead of Studio; no data of the owner's was involved.

### Tablet pass, 11-14 (Tab S8 Ultra, landscape, build 1d56a6cf4; throwaway project "Untitled")
- ✅ **AN-08 grab bar:** one press-and-drag of the bar under the preview gave the log line `GRABBAR gesture ended — moves=56 baseline=140.0dp now=305.17dp`, and the timeline grew while the preview shrank (screen: `tablet_grabbar_dragged.png`). On the tablet only; the original report was on a phone, so the phone is still to be checked.
- ✅ **Pose a puppet:** with the IMG clip selected, tapping the puppet badge (top right, shows the pin count) puts pins on the preview with a small rail (Z, key, hand). Dragging the Waist pin swung the whole figure: body rotated, arms, tail and legs followed, the dangle ("Base") pin made the legs trail (screen: `tablet_live_take_dangle_swing.png`). This is the **AN-07 dangle seen swinging** on a device (tablet).
- ✅ **Live take:** that drag recorded a take ("Recording — let go to stop" showed; undo counter went 9 to 10; a key mark appeared on the clip row). Scrubbed to 0 s the figure shows the dragged pose (`tablet_take_posed_at_zero.png`); played to 1.1 s and 3.3 s it is back upright (`tablet_take_rest_after.png`). **Question for the owner/lead:** is "return to rest after a take ends" the intended hold? I expected the last pose to hold. Not called a bug.
- 🟡 **Found:** after the adb drag the magnifier circle and "Recording" text stayed on screen and the preview stopped updating until a tap on another part of the screen; the preview clock stayed at 0.567 s. Likely the synthetic touch (no pointer-up sent to the pin overlay), not proven a real-finger bug; recheck with a finger.
- ❌ Not run: tape drags (slide/stretch/retime), bone tap, rotated-picture pins, hole/depth sliders, per-pin key easing; VL-01, VL-03, VL-04 and the merged VisLab fixes (no VisLab room opened this pass).

### Note 9, 11-14 morning (real touch-down/move/up sequence, project "Animation test")
- ❌→✅ **Real bug found and fixed: the pin magnifier stayed on screen after the finger lifted** (also with a proper UP event, `note9_loupe_stays_after_up.png`). The overlay only repainted while a pin was held; `reset()` never invalidated, so the last drag frame (loupe included) stayed until something else repainted. Fix: `invalidate()` at the end of `PuppetOverlayView.reset()`. Built, installed, same drag re-run: no magnifier (`note9_loupe_gone_after_fix.png`).
- ✅ Puppet badge on the Note 9 (tap on the clip, then the badge): pins appear with the rail; dragging R.Hand posed the figure and made a take (undo 4 to 5 to 6).
- ❌ Still not run: tape drags, bone tap, rotated-picture pins, hole/depth sliders, VL-01/03/04 and the merged VisLab fixes on a device.

### Cloud emulator, 11-28 (Studio phone lane; evidence in `tasks/screens/ani1-puppet-emulator-20261128/`)
- ✅ Puppet tab reached by the drawer's person icon; ✅ pins placed by tapping (named "Hip" and so on, one undo step each); ✅ dragging a pin with the drawer closed moves it, one undo step.
- ❌ Not seen: the keyed pin (the diamond tap missed in the run), a posed picture and its replay (the harness's picture is a plain disc, nothing visibly swings), tape drags, bone tap. These stay for the Note 9 with a figure picture that has a tail. Script: `tools/cloud/emulator/scripts/puppet_proof.sh` (open the Puppet tab at 718,39; diamond at 837,135; the drawer re-lays out after the first pin).

### Note 9, 11-28 (Studio phone lane, build 0dd90399b; `tasks/screens/ani1-puppet-note9-20261128/`)
- ✅ Pin placed; ✅ Dangle placed on a tail tip (sim controls show); ✅ **keyed pin**: the header diamond turns green and fills, one undo step.
- ✅ Live take recorded (one undo step) after tapping the puppet badge (a drag without it moves the layer).
- ❌ After a ~300 px drag the figure collapses into slivers (head and body shrink, legs a spike, tail unchanged): the open engine row C6. Replay, tape drags and bone tap not done; re-run with a small drag.

### Collapse fixed, 11-28 evening (puppet-collapse lane, build 39a5f030d; same folder)
- **Cause:** the rest mesh never covered the figure. The traced body outline crosses itself at nine small loops
  where touching pieces' grown edges meet, so ear clipping stalled and kept a partial mesh; and the head's outline
  dips into the body's at the neck, so it was taken for a hole and cut out. Triangles covered 44% of the outline.
  Found from the Note 9's GPU dump (`before_rest_mesh_from_gpu_dump.png`, `saved_outlines_self_crossing.png`).
- **Fix:** `transform/mesh/RingUntangle` cuts self-crossing loops before ear clipping; a ring is a hole only when
  most of its points lie inside another (`PuppetTriangulator.bridgeHoles`). Saved puppets re-mesh from their stored
  outlines on load: no rebuild needed. Test `PuppetTangledRingTest` (owner's rings): 43.7% before, 97.8% after.
- ✅ Note 9: "Untitled 11" opens whole at 0:00 (`fix_open_at_0_39a5f030d.png`); a live ~60 px Neck drag keeps the
  figure's shape, and the replay too (`fix_live_take_and_replay_39a5f030d.mp4`, `fix_take_contact_sheet_39a5f030d.png`).
  Cloud Studio 111/111.
- Open: a lone Dangle pin with no bone does not swing (the bake needs a bone chain, and runs only on a mesh
  rebuild, not after a take). Tape drags and bone tap still not phone-run.

### SpriteLab: Grid and slicing first, number scrubbing, wallpaper (owner's Note 20 report, 12-05)
Pictures and numbers: `tasks/screens/spritelab-scrub-20261205/`.
- ✅ **Opens on Grid and slicing.** SpriteLab used to open on Play with Alignment on top; the grid has to be right first, so Slice is now the first tab and where it opens.
- ✅ **Dragging a number works, in all four directions.** Every number pill (cols, rows, margins, spacing, tolerance, x, y, scale, rot, pivot, fps, onion count) goes through one shared, tested control (`sprite/ValueScrub`): up or right raises, down or left lowers, about 10 dp of finger per step, counted from where the finger went down so nothing is lost. **Causes found:** (1) only sideways movement was read, so up/down did nothing and a vertical drag counted as a tap; (2) 350 ms after the numbers stopped changing, the grid catch-up rebuilt the whole panel even with the finger still down, destroying the pill under it, so the drag "went one way a little then no further" and the scroller took over; (3) tolerance reloaded the whole sheet picture on every step (stutter); (4) a pause over 4 s split one drag into two undo steps. Now nothing rebuilds the panel while a finger is on a pill (it catches up on lift), tolerance re-keys on pause or lift, one drag is one undo step.
- ✅ **Wallpaper.** The sheet canvas sits on the Joy Creator graffiti wallpaper (`studio_backdrop_graffiti`, the same art as Studio, VisLab and Avatar) through a small shared `ui/faditor/RoomWallpaper`; the sheet's own rectangle stays black so see-through pixels still read as see-through, as in Studio.
- Icon-only SpriteLab buttons now have a spoken name (their hover label), for TalkBack and test scripts.
- **Proof:** `run-spritescrub.sh` 27 checks (14 fail on the old code), in the cloud Studio suite (150/150, run 47552547638). Cloud emulator `sprite_scrub`, real touch events: fixed 7/7 (run 47556462207), old 4/7 (run 47556495664). Note 9 old build: up/down 1 → 1, right stuck after one step (the owner's report reproduced).
- **Note 9, fixed build (12-05):** opens on Grid and slicing with the wallpaper. Real touch events on cols: up 4 → 12, down → 7, right → 13, left → 9, right with a 1.5 s hold → 17; rows up 4 → 8, down → 4. Same numbers as the emulator; the panel never scrolled. Seven undos walked back exactly seven drags (Starguy restored to 4 × 4). Owner's try on the Note 20 owed.

## 12-09: 12-03 cloud job proved (cloud-verify)

- A sprite clip of separate pictures loops its frames on its Library card (cloud run 47179100287): passed on the test Fold 12-09. Evidence: [cloud-verify-20261208](../cloud-jobs/results/cloud-verify-20261208.md#test-fold-pass-5-12-09-1020-1045-build-45272e864). The key eyedropper (47178348122) passed on the test Fold 12-09 too: on a 3 × 3 test grid, cells 0 and 2 swapped, the eyedropper on slot 0 stored the green now drawn there (FF28C83C), not the red that sits there in the source sheet. Evidence: [pass 6](../cloud-jobs/results/cloud-verify-20261208.md#test-fold-pass-6-12-09-1049-1056-build-45272e864).

## 12-09 P062 SpriteLab on the website (pilot; branch `worktree-agent-a4d671111a5b0a62a`)
- Inventory first: the desktop `tools/spritelab/SpriteLab.html` already did everything asked (open sheet, grid, preview, align, clips, "Bake sheet + JSON"), so nothing new was written for the editor; it is published as `docs/spritelab-app.html` (only its Google-font links dropped) by `tools/make_site.py`, with a how-to page `docs/spritelab-web.html` and a link from the SpriteLab wing page. Phone pickup is the existing path: add a sprite sheet and pick the png, then Out > "Import .sprite.json" (`SpriteSheetEditorActivity.importSidecar`).
- [x] Proof: `tools/jvm-harness/run-spritelab-web.sh` runs the page's own `buildJson`/`bakeList` (cut out of the HTML by `tools/spritelab/sidecar_fixture.mjs`) and reads both files through `SpriteSheet.fromJson`, then `toJson` and back; fails on 3 planted faults (`rename-cols`, `drop-presets`, `shift-frames`). `tools/check_spritelab_web.py` (no outside loads, copy up to date, button names real, links) fails on 6 planted faults.
- Owed: the owner opens a downloaded pair on the Note 9 (Import .sprite.json); the site goes live on joycreator.cc (owner's hosting steps); a screen-shot pass of the page in a browser at desktop size; help topic.

## 12-09 SpriteLab post-ship trio (P057, P058, P061; branch `claude/spritelab-post-20261209`)
- [x] P057 big moving preview of the picked clip (`ClipPreviewView`, shared rule `ClipPlayback`); [x] P058 onion anchor pin (`OnionAnchor`, sheet JSON `onionAnchor`); [x] P061 undo/redo saved beside the project (`UndoStore`, `undo/<sheet>.sprite-undo`).
- Proof: `tools/jvm-harness/run-spritelab-post.sh` 53 checks; 8 fail on planted faults (weights ignored, pin never lets go, pin not saved, history accepted for a changed sheet). Cloud compile and Studio suite: see the landing commit.
- Owed after the rush (Note 9 or cloud emulator, a test sprite project): Clips tab plays the picked clip big and it matches the chip; pin a frame, step to another, violet ghost shows, pin again lets go, Undo takes the pin back; make two edits, leave to Home and back, kill the app, reopen: Undo still walks back exactly two steps; change the sheet from Joybot while closed: Undo is empty, never wrong.

## 12-23 Sprite Lab's first five minutes (artist with a GIF, pro with a plain sheet, toddler)
| | Before | After |
|---|---|---|
| Lobby to picking a picture | never got there: Start one, New project, "Choose a video" | 2 |
| Picking it | - | 3 (Android's own picker) |
| Moving | - | 0, it lands moving |
| Send it as a GIF | - | 2 |
| Playing in Studio | - | 2 (Use in Studio, Play) |
- Plain faults fixed: New asked for a video; the sheet lay still and nameless; no way to Studio; the found grid cut feet and arms (cells 75 x 86 instead of 128 x 128); Studio showed a sprite on a SQUARE film as one flat colour, because the live picture was worked out at the size of a 1 x 1 stand-in canvas (JoyBrush's square boards too).
- Owner's picks 1C 2B 3A 4A (`tasks/screens/spritelab-first-20261223/picks.png`), built 12-23: only the open tab says its name; the lobby's box shows a drawing hopping, to try or to swap for yours. The workbench and Use in Studio stay where they were. `SpritePicksTest`, `LobbyPicksTest`.
- Fixed later that day: however far it is dragged or shrunk, part of the sheet stays on screen, and a double tap shows it whole, on every tab. A tap while it plays stops on that frame and adds nothing; an empty cell is never added (Add all skips them too). SpriteLabEdgeTest groups 16 and 17, `run-sheethold.sh`.

## Sprite Lab in a hurry (12-24)

- [x] 200 cells of 205 pixels: the film showed them at 51 pixels, and a pixel of the next cell at the edge. Sharp and whole now, the
      shared GIF too.
- [x] GIFs of 700 x 40 (forty frames) and 1001 x 3 came in as one still picture; all frames now, with a grid of another shape.
- [x] Sprites of 1001 x 3 and 1 x 200 made a film no encoder takes: at least 144 pixels a side now, black round the sprite.
- [ ] Studio's preview of a very big sheet is softer than its film (it shows the small copy, to spare memory).
- [ ] Seen on a phone.

## Edge hunt, parked 12-25 (nothing landed)
- [ ] Next step: branch `claude/edge-t11` (rigging by talking, mouth sheets, calls, saved Undo, full phone, renames): read compile run 51806555511, then one emulator run of RoomsKeptTest+MusicScapeKeptTest+OddArtFullPhoneTest+JoybotRigTest+KeptAndSentTest+AvatarCallsTest+JoybotMouthSheetTest+SpriteFromVideoTest; the two Kept room tests must also FAIL on `claude/edge-t10` (old code). If so: land, then run rec8.py and rec9.py (shared notes folder, `edge-hunt-resume`) from the root for STATE, POINTS and ideas.
