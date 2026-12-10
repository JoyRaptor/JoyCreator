# Studio sound drawer: one place for a clip's sound (design spec, 2026-12-09)

Status: **picked 12-10: "A1 B1 C1 D3 E1 F1 G1"** (plus an empty Effects tab shows the picker); build tracked on [AUD-1](../jobs/AUD-1_sound_drawer.md). Was: design, waiting on the owner's picks (options page: `.claude/artifacts/UI-Audio-drawer-options.html`,
published by the orchestrator). No app code changes with this spec. The audio worker
(stu4-phonecheck) keeps building the engine (`claude/audio-fx-cards`) and holds drawer UI until he picks.

## The ruling (owner, 12-09, paraphrased)

Studio's audio editing is already strong. What makes it great for sound lives in the **drawer of a
sound clip**: channel, panning, volume, and **effects that work exactly like video effects**, on
effect **cards you can reorder** (reverb, echo, clean-up and more). **Anything a sound clip gets, a
video clip gets too**, because video has sound. Orderly, minimal effort to find, intuitive, fits
what Studio already has; as few drawers or sections as possible.

## What exists today (inventory 12-09)

Paths under `app/src/main/java/com/fadcam/ui/faditor/`; FEA = `FaditorEditorActivity.java` (lines drift).

| Where | Opens by | Holds |
|---|---|---|
| Sound clip drawer `showAudioDrawer` | double-tap / hold the clip on its lane | tabs **Level** (level 0-200% + keys, envelope Clear, pan, fade in/out), **A/V Sync** (device latency, not the clip), **Effects** ("Enhance voice" tick + compressor meter + beat-link chip), **Clean** (Studio Voice, Reduce noise, Normalize, Revert: offline bakes), **Move**; header: start/end flags, cut, mute, lock, global FX A/B |
| Video clip sound `showClipAudioDrawer` | double-tap a main-track clip to drop its shelf, then **hold the shelf** | Level (no pan: `Clip` has none) and Effects; edits through a throwaway `AudioClip` proxy |
| Top Volume drawer | the **Sound** tool (also drag/hold on it) | level, keyframes, mute for the selected clip |
| Speed sheet | Speed tool, video only | speed + "Maintain pitch" |
| PiP drawer | hold / double-tap the PiP | Volume row on Transform only; no pan, fades, clean or effects for its sound |
| Lane header hold menu | hold a lane header | Solo, **Duck under…** |
| Tools "Sound & words" | tool bar | Extract audio, Transcript, Clean (silence), Fix audio, Beats |
| Export sheet | Export | Clean Audio (whole mix), Loudness, 5.1 surround (P019), Stems (P020) |

So a main-track clip's sound has **five doors** (Volume drawer, Sound tool gestures, shelf hold,
Speed sheet, lane menu) and a PiP's sound has almost none. Video gets less than sound: no pan, no
Clean, no Move, no beat link.

**Effects.** The visual FX stack (`tools/FxPanel`, model `studiokit/.../fx/FxStack`) is GPU-only.
Its card UI is the one to reuse: ☰ drag to reorder (one undo on release), caret fold, live swatch,
eye bypass, ✕ delete, keyable sliders with ◇, "＋ Add effect" opening an inline family-sectioned
picker, Save look / Saved looks. Sound has no card system: one per-clip boolean
(`voiceFxEnabled`) switching a **fixed** chain (`audio/fx/FxChain`: EQ, gate, compressor, de-ess,
de-hum, limiter), built for preview and export alike by `audio/fx/AudioFxChainFactory`.

**In flight (audio worker, 12-09).** `claude/audio-fx-cards`: an audio effect card model that
mirrors the visual one (type, enabled = bypass, ordered list, params map, same JSON style), on
sound clips **and** video clips (main track and PiP), real Echo (delay ms, feedback 0-0.9, mix)
and Reverb (room size, damping, mix), applied in order in preview and export by
`AudioFxChainFactory`, after the voice chain and before the volume envelope. Order matters; tails
are cut at the clip end. P019 5.1 and P020 stems are export-sheet ticks only (no drawer UI);
P020's later slices (groups/buses, per-object effects) belong in this drawer.

**Sound groups (stu4, 12-10, `claude/audio-buses`).** A group's volume and mute play in the preview;
its effect cards are heard only in the export and stems (Media3 cannot put an effect on a sub-mix).
The drawer says so on a group with a card: "Group effects play in the export". A group with a card
is one stem (its sub-mix).

## The design rule this spec proposes

1. **One sound drawer, the same for every clip that makes sound** (sound clip, main-track video
   clip, PiP). It is built once (a `SoundDrawerTabs`, growing out of `AudioDrawerTabs`) and fed a
   *sound target* (sound clip, `Clip`, PiP) instead of the throwaway proxy. Video clips reach it
   as a **Sound** tab inside their own drawer (picked in part D), so the clip has one drawer, not two.
2. **Effects are FX cards.** The Effects tab *is* `FxPanel`'s card UI, fed audio card definitions
   instead of shader ones: same handle, caret, eye, ✕, sliders, diamonds, picker, Saved looks.
   No parallel system. The swatch shows a small live waveform/curve per card instead of a picture.
3. **Clean-ups become cards too.** Studio Voice, Reduce noise, Fix audio and Normalize are
   *bake cards*: they sit first in the stack, show a progress ring while they render, and can be
   bypassed or removed (Revert = remove). Live cards follow them. (Part B offers the old Clean tab
   instead.)
   **Signal order (decided 12-10, after the audio-fx-cards engine landed):** the live voice clean-up
   chain (gate, de-ess) moves in front of the card stack as its first card. Today it runs after
   volume, so a gate after a reverb chops the tail. The order is then clean-ups, then the live
   cards in the person's order, then volume and fades (which shape the echoes too, as the engine
   does now). Engine API for the drawer: `clip.getOrCreateAudioFx()` with add / move / remove /
   setEnabled (bypass) / setParam, undo via copy() / copyFrom(), then refresh the player for that
   kind of clip (lanes, spine, PiP). Known limit: about 0.1-0.2 s after a cut, the spine preview
   still uses the previous clip's cards; export is exact.
4. **Video gets parity.** Pan on `Clip` (and PiP), fades through the real clip, clean-up bakes for
   a clip's sound, the card stack, Move. Per-clip effects on main-track clips need
   `MasterPlaybackEngine` to stop treating the spine as one sink (known limit; engine side).
5. **Doors stay, but all lead here.** The Sound tool's tap opens this drawer on its Sound tab (drag
   and hold keep working as fast level gestures); holding the shelf opens it; the old Volume drawer
   retires (keep it selectable in settings for a while, per "keep the old behaviour selectable").
   A/V Sync (a device setting) moves to Studio settings with a link chip (part F).

## Card families (the picker's sections)

| Family | Cards | Kind |
|---|---|---|
| Clean up | Studio Voice, Reduce noise, Fix audio, Normalize loudness, Remove hum | bake (progress, Revert = remove) |
| Tone | EQ (curve + presets Voice, Podcast, Phone, Radio, Bass), Low / high cut, Compressor, De-ess | live |
| Space | Reverb, Echo | live (worker builds these first) |
| Character | Pitch, Voice changer, Telephone, Megaphone | live, later |

Cards not yet built show faded in the picker with "Coming" (the FxPanel gate pattern), never a
dead control.

## Directions on the options page

- **A. Three tabs: Sound · Effects · Move.** Sound = level + keys, pan + channel, fade in/out,
  envelope; Effects = the card stack with clean-ups as bake cards; Move = move in time.
  *(Recommended: fewest places, matches the ruling word for word.)*
- **B. Four tabs: Level · Clean · Effects · Move.** Today's tabs kept, Clean stays a tab of
  one-tap bakes, Effects becomes the card stack. Least change for his hands.
- **C. Two tabs: Mix · Effects.** Everything that isn't an effect on Mix (level, pan, channel,
  fades, move nudge), cards on Effects. Fewest tabs, longest Mix page.

## Per-part swaps

| Part | Question | Options |
|---|---|---|
| A | Tabs | 3 (Sound/Effects/Move) · 4 (Level/Clean/Effects/Move) · 2 (Mix/Effects) |
| B | Where clean-ups live | bake cards in the stack · their own Clean tab · a one-tap chip row on top of Effects |
| C | Picker | sectioned by family (like FxPanel) · one flat list with a search line |
| D | Video clip's door | Sound tab inside the clip's own drawer · the same sound drawer opened from the shelf · both |
| E | Channel control | pan slider + channel chips (Both, Left, Right, Mono, Swap) · pan slider only, channel in a "…" |
| F | A/V Sync | Studio settings with a link chip · stays a tab |
| G | Hearing it without effects | per-card eye only · a "Hear dry" hold button on the Effects header · the global header A/B |

## Build size (POINTS row AUD-1)

Building the chosen direction after the worker's card engine lands: the shared sound drawer and
target abstraction, Effects tab on `FxPanel` with audio card defs and bake cards, video and PiP
parity (pan field, real-clip fades, clean bakes for clips), the door rewiring with the old Volume
drawer kept selectable, A/V Sync move, strings, hover labels, tests, phone proof. **13 points.**
The spine per-clip preview chain is engine work and stays with the audio worker's P014/P020 rows.

## House rules applied

Greys fade, colour guides (the drawer takes the clip's own accent: sound green, video Studio
gradient); ON = solid cyan with the icon punched out; tick box for on/off (e.g. "Maintain pitch"),
a switch only for two equal choices; slant rule on the card header button row; dialog kit for the
name prompt and delete confirm; every button gets a hover label; dp values as drawn; no emoji.
