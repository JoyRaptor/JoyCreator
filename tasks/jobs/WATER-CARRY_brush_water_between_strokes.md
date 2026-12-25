# WATER-CARRY: brush water that carries between strokes (parked)

**Milestone:** after launch (candidate)  ·  **State:** 🟡 built 12-10 as this card asked, an option per brush, off by default (P035; refill-on-lift stays the default); the owner's look is owed  ·  **Owner:** open (JoyBrush engine: check BOARD; the JoyBrush Lead and Codex hold the media engine)  ·  **Checked:** 2026-12-04 against `7cb8a6781`

## Why it matters (for the user)
A real watercolour brush runs out as you paint, and you blot it on a towel or dip it in the jar. The owner got the idea from Expresii, which has a water drop and a paper-towel ("napkin") icon side by side. He asked whether the napkin is worth bringing in, as its own job if so.

## What Expresii does (its user guide, 12-04)
- Drag the **water drop** up or down to set the brush's water level. The **paper towel** lowers the water (a blot), and the **water container** raises it (a dip). Hotkeys Q and W do the same. [Expresii user guide](https://www.expresii.com/userguide.html)
- When the brush is dry enough (its wetness level below 6), strokes turn **scratchy** (dry brush). Faster or lighter strokes make that stronger, and a streakiness control picks streaky or grainy breaks.
- Colour loading is separate: you dip into swatches, and pressing harder loads more colour.
- The guide does not say whether the brush dries while stroking or refills between strokes.

## What JoyBrush has today
- The **Water** setting in five steps (dry, damp, wet, loaded, runny; `media.wetness`) and **Water out** (`media.wet.waterPerMm`, how fast water leaves along the stroke). Each stroke starts at the set level.
- UI-JBRAND adds the **water gauge** on the tilt pad: it shows the level, goes down during the stroke, and you scrub it to set the level. That covers what the napkin and jar do as tap shortcuts.

## The idea this job would test
1. **Carry-over:** a "Brush keeps its water" mode, where the next stroke starts with what the last one left, so a brush really runs dry over several strokes, with the scratchy dry-brush look at the end.
2. **Napkin and jar:** two small tap targets beside the water gauge. The napkin takes one step of water off (blot). The jar fills to the set level (dip). In Expresii's model this only means something with carry-over, which is why both belong in this job and not in UI-JBRAND.
3. Possibly **dry-brush breaks** tied to the water level, if the engine's bristle/paper-tooth breaks don't already follow it.

**Lead's view:** the napkin alone is just a shortcut for scrubbing the gauge, so it's not worth a job on its own. Carry-over is the real feature, and the napkin and jar come with it. Worth a phone trial once the gauge exists.

## Done when
- [ ] Owner tries carry-over on the phone and keeps it, changes it, or drops it.
- [ ] If kept: napkin and jar beside the gauge (ART-1 icons), carry-over on or off as a brush or Look setting, every one of the 22 brushes checked against same-hour main.
- [ ] STATE.md row if it ships.

## Files and traps
- Media engine (`joybrush/core/.../media/Wet.kt`, `WetBrush`, `chrome/BrushKnobs.kt` WET knobs). Water changes must not drop media tiles mid-stroke.
- UI-JBRAND's water gauge must exist first.

## Evaluation (12-04, after the owner's question)
**The two ways:**
- **A, refill on lift (the owner's, now the UI-JBRAND default):** the gauge drains live while you paint; pen up refills it to the level you set. Every stroke starts the same, so a stroke you like can be repeated. You read how low a good stroke went (a faint tick stays for a moment) and scrub the start level to match.
- **B, carry-over (this card):** pen up keeps what is left; the next stroke starts drier, and you refill by scrubbing up (or a jar tap).

**Why A wins as the way JoyBrush works:**
- **It's repeatable.** In A, the same stroke gives the same result every time. B makes each stroke depend on the ones before, which is the opposite of "I liked that rate, start there".
- **It fits the three bars.** His wife (impatient), the toddlers and he himself (a pro) all want predictable. In B, an unexpected dry stroke looks broken to two of the three.
- **One control does everything.** In A the gauge alone covers it. B needs a refill action, or the brush quietly dies.
- **What B adds (a brush running dry over several strokes, scumbling) is reachable in A**: scrub low, or raise "Water out" so a single stroke runs dry.

**Verdict:** parked. Reopen only if, after living with A on the phone, he misses the run-down-over-strokes feel. If so, ship it as a per-brush "Keeps its water" switch, never as the default.

**The napkin:** in Expresii it only takes water off the brush, which the gauge's scrub already does, so it's dropped. Blotting the **paper** (lifting wet paint from an area, a tissue lift) is a different thing, and JoyBrush already has it: the **Thirsty** watercolour brush lifts water and pigment where you paint with it (`Wet.kt`). If he wants a dab-shaped "tissue" version, that's a brush preset, not this job.

## Built (12-10, checked 12-25)
"Keeps its water" is a tick box in a held watercolour brush's settings, kept per brush, off by default. On: a stroke starts with what the last one left (`core/media/WaterCarry`), the water drop rests at that level, a tap on it fills the brush. The napkin stays dropped, as above. Picture: `tasks/screens/joybrush-p034-p035-20261225/watercolour_keeps_its_water.jpg` (PC media lab, `test=keepswater&tool=Round`). Not shown on a phone yet: the slow run-down over short strokes (queue 107's first stroke emptied Wash).
