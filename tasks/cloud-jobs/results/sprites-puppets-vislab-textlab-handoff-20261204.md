# Handoff: open sprites, puppets, VisLab and TextLab items (12-04)

Session retired at about 61% context. **Landed on `joy-creator` 12-04** (items 1-5a) after a cloud build (run 47343827482)
and Studio tests 125/125 (run 47341963190, one merge earlier). The "Proof so far" column below is history. All of it still needs a phone check.

## Built on the branch
| Item | Commit(s) | Proof so far | Result note |
|---|---|---|---|
| 1 Flipped sprite or title: box and bend net on the picture; left-corner pulls distort | `382aa68a8` | `run-flipped-handles.sh` (37 fails before, all pass); cloud build 47336085471 green; cloud Studio tests 47336144965 were still pending | `sprites-flipped-handles.md` |
| 2 Sprite sheet from another project; cell and animation names on the tape | `9e1fae51d` | `run-sheet-library.sh` 11 pass | `sprites-three-doors.md` |
| 3 Puppet pin follows a voice (face driver written up, not built) | `ceee2294f`, `7119ffbb7` | `run-puppet.sh` all pass; cloud build 47337688282 (at `7119ffbb7`) was running | `puppet-follow-voice.md` |
| 4 Grab bar / corner widget / Everything chip | row marked | C1 closed 11-15; C2 needs the owner's screenshot; C3 owner (S11) | none |
| 5a Avatar Studio character performs inside a VisLab look (R9) | `2e956b21c` | **not yet compiled**; no off-device test (Android drawing); phone check owed | audit row, STATE row |

## Not started
- **5b A look's own key knobs (3-4 per family)** (`VISLAB_TODO.md` ~153). Suggested shape: one table keyed by the scene's
  `family` listing (layer type, knob id, short label) in priority order; take the first 3-4 that exist and are shown
  (`showFor`) in the look, so users' own looks get them too. Values go in `model/VisLabKeys` as extra named tracks
  (today `set` clamps unknown names to 0..2 and `toJson`/`readJson` only save the six in `VALUES`: both need a path for
  these), travel through `vislab/studio/VisControls` (add to `same`) to `KnobSet` as a replaced base value (music links
  still on top), and get rows in `VisLabStyleTab` beside Bright/Colour/Size/Speed with `PipDrawerTabs.addPropRow`. Check
  the export route builds the same `VisControls`.
- **6 TextLab:** TX-01 sliders for a title's look (`textlab/TextLookRow` has progress and light only; the room's
  `LookKnobs`/`TlKnobPanel` is the thing to reuse). "Titles that wear a look use the look's font and colour": read the
  TEXT-1 card first to settle which way the ask goes. TX-11 more fonts: owner-gated ("needs his yes"). Pack help-topic
  mapping: the audit says a `textlab_pack` topic and STATE row exist; verify and probably just mark.
- **7 VisLab V2** (GPU to CPU to GPU copy per frame): not looked at by this session. Start from
  `tasks/VISLAB_REVIEW_V1_V5_20261101.md`, "V2 proposal". It notes GPU time outweighs the copy, so measure first; an Opus
  session if it is not a clean change. Note 9 rule: program size is the cost.

## Seen in passing
- `MeshPoseTrack.simplifyRange` (thins live puppet takes) can drift past its tolerance: each removal is judged only
  against its neighbours. `PuppetVoiceDriveTest` showed a flat stretch pulled 0.025 off.
