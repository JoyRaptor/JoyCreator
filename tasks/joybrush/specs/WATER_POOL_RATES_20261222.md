# Still pools step less often (WATER_SPEED step 3, ATL-e) — design, 2026-12-22 (jb-paint)

Status: **measured, no gain, not offered (2026-12-22).** Built and off; bench only (`jb_pool_rates`). It was briefly in the
⋯ menu as "Standing water"; the row was taken out because the setting did nothing a person could see or feel.

Note 9, four well-spaced Wash bands, on / off / on / off (queue `1272-jbpaint-pools`, 8ad982048): pools sat out only 0 to
0.13 of the step jobs, once 0.61, and that frame was slower (80 ms against 67). A fresh wash is rarely "still" while
another one is being painted, and when it is, holding it exactly costs as much as it saves. Worth another look only if
the measurement of stillness or the hold gets much cheaper.

## The idea

On the wet sheet most of a frame's water work is spent on pools that have stopped moving: a wash laid a few seconds ago
still steps at full rate, cell by cell, while only a drip or the newest stroke is going anywhere. Step 3 of the
[WATER_SPEED road](../reviews/WATER_SPEED_20261110.md) lets those pools step on one frame in [K] (3) instead of every
frame. The running water keeps every step.

## The crease risk, answered

The 10-21 crease (and the "zigzag-then-sweep" crease of 10-23) came from one body of water stepping at two rates: the
boundary between a paused part and a running part saw two different times, water piled against the paused side and left
a straight line. Three rules keep that from happening here.

1. **Only whole pools pause, never a part of one.** A pool is a connected group (8 neighbours) of the WaterCull blocks
   that hold water or dampness, *each grown by the ring a step job already draws round live water*
   (`WaterCull.ringBlocks(reach)`: one block plus a cell for every step since the last measurement). That ring is the
   proof the sheet already relies on to leave dry blocks out: water and dampness move at most one cell a step, so within
   a job nothing can travel past it. Two pools whose grown regions do not touch cannot exchange water before the next
   measurement, so stepping them at different rates leaves no boundary that sees two times. When they come close enough
   for their rings to touch, they are one pool and step together.
2. **Coarse squares cannot split a pool.** The step draws its parts as squares of 4 x 4 blocks, so a running pool's
   square could reach into a paused pool's blocks and step a corner of it. Any paused pool that shares a square with a
   running one is woken (repeated until nothing changes), so a pool is drawn either whole or not at all.
3. **A paused pool is held exactly.** Every pass writes the other half of a ping-pong pair, and a job of an odd number of
   steps leaves the halves a step apart. So when a pool starts to sit out, both halves of its water (w0, w1, flux) and
   paint (p0, p1, paper) get its current values, as the atlas does for pools it sets aside (`MediaLayerEngine.holdStill`,
   `holdStillRects` here). Whatever the parity of the frames it sits out, it reads its own current state when it runs again.

## When a pool is still

The measurements the sheet already takes (per 16-cell block: deepest water, dampness, fastest outflow;
`MediaLayerEngine.takeWaterActivity`) decide it, with the rule the atlas found in the wet harness
(`MediaAtlasWater.observe`, `WaterQuiet`): water in this simulation never stops flowing toward its drying edge (a settling
pool's fastest outflow stays at 0.2-0.4 mm/s), so still means **no block faster than 1 mm/s, and its standing water
(blocks deeper than the wet minimum) the same at two measurements in a row**. Any brush water put in a pool's blocks
since the last measurement wakes it, as does any block of it running or spreading.

## What it costs and what it changes

- A paused pool's simulated time runs at 1/K of the clock while it sits out. Drying itself is not affected: the sheet
  dries everything together when its wet time passes (`maxWetSeconds`, counted in steps of the whole sheet). What slows
  is the slow settling inside a still pool (pigment sinking into the paper, the wick at its rim) while other water runs.
- The look of running water is untouched (it keeps every step). A still pool's settling may land a little differently
  because it takes fewer, not longer, steps: the trial is for the owner to judge on his phone.

## Where

Core `WaterCull.schedule` (pools, stillness, waking, the blocks newly paused) and `WaterCull.parts(..., skip)`; engine
`MediaLayerEngine.poolRates` / `holdStillRects`. Tests: core `WaterPoolRatesTest` (pools never split,
a square shared with running water wakes a pool, newly paused blocks reported once, wetting wakes); the Note 9 check
compares a page of several washes with it on and off (speed, and pictures after settling).
