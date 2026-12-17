# MED-a look options, 2026-12-16 (PC media lab)

`MED-a_comparison.jpg`: the same strokes on the same paper, rendered three ways by `joybrush/tools/media_render.js`.
Columns: today's look; A = water on 4 x 4 cells; B = water planes in 16-bit floats (paint stays 32-bit).
Rows: tilted drip (`test=flood2`) at 3 s and 8 s (`waitCap`), settled; a 1:1 close-up of the drip edges; the five
wetnesses sheet (`test=runny`) settled.

- A here is the worst case: coarse for the whole run. The proposal is coarse only while tilted water runs; the lab
  cannot switch grids mid-run, so after settling A would look closer to today than this column. Its edges stair-step
  at 4 x 4 and the drips are thicker.
- B keeps the fine edges, but water takes different paths and the runniest stroke runs much shorter: half floats drop
  increments below half an ulp (the lab engine's own note, engine.js, on why paint state is full float).
- The dark pool at the bottom left of today's settled drip is water that reached the sheet's edge (lab sheet edge).

Re-render: `node tools/media_render.js out.png "test=flood2&waitCap=8"` plus `&cell=4` (A) or `&halfWater=1` (B),
run from `joybrush/`, with playwright-core on NODE_PATH.
