# AUD-1: One sound drawer for every clip that makes sound

**Milestone:** Studio wave 1  ·  **State:** 🟡  ·  **Owner:** Studio STU worker (side session of the orchestrator)  ·  **Checked:** 2026-12-10 against `5cfa1532f`

## Why it matters (for the user)
Everything about a clip's sound sits in one drawer that looks the same for a sound clip, a video
clip's sound and a picture-in-picture's sound: level, pan and channel, fades, clean-ups, and
effect cards you can reorder, the way picture effects already work.

## The owner's picks (12-10, his line verbatim: "A1 B1 C1 D3 E1 F1 G1")
Options page: [UI-Audio-drawer-options.html](../design/UI-Audio-drawer-options.html). Design spec:
[SPEC_AUDIO_DRAWER_20261209](../design/SPEC_AUDIO_DRAWER_20261209.md).

| Part | Pick | What it means |
|---|---|---|
| A | **A1** | Three tabs: **Sound · Effects · Move**. Sound = level + keys, pan + channel, fade in/out, envelope. |
| B | **B1** | Clean-ups (Studio Voice, Reduce noise, Fix audio, Normalize) are cards, first in the stack. A progress ring shows while the copy is made; Off plays the original; × is Revert. |
| C | **C1** | The "Add effect" picker is sectioned by family: Clean up, Tone, Space, Character. Cards not built yet show faded with "coming" and say so when tapped, never a dead control. |
| D | **D3** | Both doors: the video clip's own drawer gets a **Sound** tab, and holding the clip's sound shelf jumps straight to that tab. |
| E | **E1** | Pan slider plus channel chips: Both, Left, Right, Mono, Swap. Pan is keyable like level. |
| F | **F1** | A/V Sync moves to Studio settings; the Move tab keeps a small "Sound late on this phone?" link that opens it. |
| G | **G1** | A "Hear dry" hold button on the Effects header: hold to hear this clip with every card off, let go to hear them back. Nothing is changed or saved. |

**Owner's added rule (empty state):** when a clip has no effects, the Effects tab shows the C1
picker sections directly, so an empty B1 looks like C1. Once something is added, the tab becomes
the expandable card stack with "+ Add effect" at the bottom.

The same drawer serves sound clips, video clips' sound and picture-in-picture sound. Reuse the
landed echo/reverb card engine (0f7f1d0d4, `audio/fx/AudioFxStack`) and the buses work
(4782bb975, clip order: voice clean-up, cards, then volume and fades).

## Done when
- [x] Sound clip drawer has exactly Sound · Effects · Move; A/V Sync is gone from it, with a link on Move.
- [x] Effects tab: empty shows the sectioned picker; with cards it shows the stack (fold, On, ×, reorder, sliders) plus "+ Add effect"; "coming" cards say so.
- [x] Clean-ups are bake cards with a progress ring; Off plays the original; × reverts.
- [x] Pan + channel chips heard in preview and export; pan keyable.
- [x] Hear dry hold works and changes nothing.
- [x] Video clip drawer has a Sound tab; holding the sound shelf opens it.
- [x] PiP sound gets the same drawer.
- [x] A/V Sync row in Studio settings.
- [x] Every control has a hover label; one undo step per action.
- [x] Harness tests (fail first), cloud Studio suite green, emulator walk of the drawer. - [ ] Note 9 check (queued).
- [x] STATE.md row added (proof level + help mapping).

## Where it stands
12-10: picks received; build started on `claude/aud1-sound-drawer-20261210`.
12-10 later: all five slices built and landed with W1-P020's groups UI (GROUP section on the Sound tab). Proof: SoundDrawerTest 40/40 fail-first, cloud Studio 341/0 (run 48622102923), emulator walk run 48596534635. Pan and clean-up copies on a video clip's / PiP's sound are AUD-1b (POINTS). Note 9 check queued.

12-11: **AUD-1c built and landed**: clean-up copies (Studio Voice, Reduce noise, Fix audio, Normalize) for a video clip's and PiP's own sound. One route for preview and export: a clip's MediaItem is marked with its copy and `audio/CleanSoundSource` (a MediaSource.Factory) merges the file's picture with the copy's sound under the same clipping (copies are whole-source, on the source's clock, so trims, loops and speed stay inside). Used by the export asset loader, the gapless playlist, the single-clip player and the PiP players. Ping-pong backward legs: `audio/CleanSoundReversed` makes the copy reversed over the clip's span (ffmpeg areverse), while the export prepares and in the background for the preview. The drawer's clean-up card runs on `tools/sound/CleanUpTarget` (sound clips keep their source swap; video clips use `Clip.cleanSoundFile`/`parkedCleanSound`). Proof: CleanSoundTest 22/22 (does not build on joy-creator), SoundDrawerTest 44/44, cloud Studio 355/0, emulator `aud1c_clean_video.sh` run 48752991935 (export On = copy, Off = video's own, picture frames identical, preview probe 8/8). The emulator cannot reverse a video (no x86 ffmpeg): ping-pong is Note 9 queue 1015.

## What is left
- [x] Slice 1: three tabs on the sound clip drawer; A/V Sync to settings + link.
- [x] Slice 2: Effects tab (picker / stack / Hear dry) on the card engine.
- [x] Slice 3: clean-up bake cards (progress, Off, × = Revert).
- [x] Slice 4: pan + channel chips (model, preview, export, keys).
- [x] Slice 5: video clip Sound tab + shelf door; PiP sound drawer.
- [x] AUD-1c: clean-up copies on video/PiP sound (preview + export, Undo/Off/x, save, ping-pong).
- [x] AUD-1c Note 9: ping-pong backward leg clean (queue 1015, 12-11: 1320 Hz -21 dB over the video's 440 Hz -89 dB in the loop legs; reversed copy made).

## Specs, handoffs and evidence
- [SPEC_AUDIO_DRAWER_20261209](../design/SPEC_AUDIO_DRAWER_20261209.md), options page above.

## Files and traps
- `tools/AudioDrawerTabs.java`, `FaditorEditorActivity.java` (shared by every Studio lane: small hunks), `audio/fx/*`, `audio/bus/*`.
- Main-track per-clip preview effects: the spine is one sink; about 0.1-0.2 s after a cut the preview uses the previous clip's cards (known engine limit; export is exact).

12-10 evening: **AUD-1b built** (b936da17b): a video clip's and PiP's sound get pan, channel chips and pan keys (Clip model, save/load, export pieces/repeats/PiP, film and PiP preview via `compositor/PreviewPan`, the video Sound tab). Fixed on the way: that tab's undo snapshotted the clip after the edit. Proof: ClipPanTest 13/13 (7 FAIL on joy-creator), cloud Studio 346/0. Clean-up copies on video/PiP sound = AUD-1c (POINTS).
