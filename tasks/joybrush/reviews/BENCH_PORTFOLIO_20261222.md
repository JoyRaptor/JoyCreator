# Note 9 bench portfolio, 2026-12-22: measured 12-22, not adopted, the owner has to lift the hold

**Not the accepted baseline.** The PP row says a re-baseline needs the owner to lift "no new benchmark admission", and they
have not. It was run at 3:33 before that correction arrived. `BENCH_BASELINE_20261016.md` stays the baseline.

Build: joy-creator `3d87a5f52`, cloud `defaultDebug` arm64. Device (from the log itself): SM-N960U, qcom, Adreno (TM) 630,
OpenGL ES 3.2, 7580 MB RAM, API 29. Unsaved bench documents. Entry: `tools/phone-queue/entries/jb-pp-a-baseline-note9.ps1`.

## Stroke replay (8 cases x 2 runs; fastC run 1 dropped as warm-up; 15 rows each)

`busy` = frame time with glFinish, ms. Range and median over the cases.

| Brush | busy p50 | busy p95 | 10-16 baseline p50 / p95 |
|---|---|---|---|
| Ink (`joybrush.ink`) | 7.7-11.3 (median 9.8) | 10.2-19.9 (12.5) | ~15.5 / ~16.4 |
| Pencil (`media:dry:Proto`) | 9.7-29.8 (19.7) | 25.4-56.2 (31.8) | ~15.6 / 20-50 |
| Watercolour (`media:wet:Round`) | 22.5-58.6 (39.6) | 32.6-115.3 (56.5) | 75-130 / 110-160 |
| Oil (`media:paste:Oil round`) | 25.8-92.9 (32.9) | 39.0-174.4 (56.3) | 20-170 / 65-215 |

The 10-16 file's device strings were not recorded, so compare with care (the 10-16 table says Note 9 too).
Battery 33.6 C before the replay, 33.2 C after.

## Play all

57 fps in the UI, busy p50 7.6 ms, p95 11.0 ms, worst 30.3 ms; 81 frames over 17 ms, 10 over 34 ms (5 s). Battery 33.2 -> 30.7 C.

## Fill (paint bucket and Fill pen)

5 of 5 checks pass, none refused. Battery 30.7 -> 28.9 C.

## Save and reopen

The first run saved a blank page (the bench clears before its `then` steps), so it gives no figure; large painted save and
reopen are covered by ATL-j / ATL-k (12-19).

## Not covered here

Matrix (132 cells, `DEVICE_MATRIX_20261017.md`), Note 20 (the owner's phone), a second GPU family (no tablet or Fold attached).

## Other PP workloads run the same night (same status: measured, not adopted)

- **PP-d brush import** (31 MB synthetic `.abr`, 500 brushes): read and converted in 8.7 s; 227 written into Supplies and removed
  in 144 s (about 0.6 s a brush); heap peak 77 of 512 MB.
- **PP-g sustained load** (8 cases, ink + watercolour + oil, 10 runs, 726 s): 240 case rows, no slowdown from run 1 to run 10
  (ink busy p50 10.2 -> 9.9 ms, watercolour 31-40, oil 29-38); battery 28.2 -> 29.4 C.
- **PP-c big canvas** (4096 x 4096; `then bigcanvas;savefile`, build `f5257c3d6`): ink on 7 layers (the eighth is refused: "This
  phone has room for 7 layers"), a watercolour stroke, a ring and a fill inside it; 30 picture tiles, written in 1.2 s (1.3 MB),
  read back and opened with 0 tiles differing; heap peak 87 of 512 MB.

## Which of these runs the late-brush fault touched (jb-paint's find, fix `38e27f8e2`)

With the 273 leftover "Bench brush" files in the folder (from 03:33), brushes load late and the app put the last-used brush back
over the bench's. Checked from the logs:

- **PP-a** (03:07-03:32): before the leftovers. All 64 rows painted with their engine (`JB.paint.dabs` for ink, `wet.*` phases
  for watercolour, `mediaFrames` for pencil and oil). **Valid.**
- **PP-g** (04:23-04:35): all 240 rows painted with their engine. **Valid** (timing with the extra files loading at the start).
- **PP-c** big canvas: the log does not say which brush painted each stroke. **Unproven: re-run owed** with the fix in the build.
- **PP-d**: the import paints nothing, but the second run met the 273 files of the first: it **wrote 227 and recognised 273 as
  repeats in 144 s**. The "0.6 s a brush" above is wrong: that is 0.29 s per brush of the 500, and writing was not timed apart.

**Later the same day (jb-lines, fixed in `3fe80c34b`):** before that commit the bench could draw with the person's saved brush
after setting its own, and the report still named the asked brush. The check above proves each PP-a and PP-g row used the right
**engine** (ink, watercolour, pencil or oil); it cannot prove the exact brush within that engine. Treat per-brush figures from
before `3fe80c34b` as engine-level only.

## BR-slow: brush import, fixed 12-22 (Note 9)

The folder was asked about every name, and Android answers each look-up by listing the whole folder (a test counted 363
look-ups for 60 brushes). It is now listed once and new files are written by name.

- 500 brushes (31 MB): read and converted in 8.7 s; **500 written in 57 s (0.11 s each)**, removed again in 63 s; heap peak
  78 MB of 512. What is left is Android's own time to create or delete one file.
- A real import shows "Bringing in brushes: N of 500" with a Stop button; Stop took back all 403 written (screenshots seen).
  Taking them back took about 47 s with nothing on screen, so it now says how many are left (tests only, not seen on a phone).

**Clean "before", same day** (500 new brushes, build without the fix): 500 written and removed in 367 s, of which removing
was 73 s, so **0.59 s a brush to write**, against 0.11 s after. The "0.6 s a brush" first given was right after all; the
"0.29 s" correction above counted repeats as writes.

**PP-c re-run** with the late-brush fix in the build: passed (7 layers is this phone's limit at 4096 x 4096, watercolour
and fill worked, 29 picture tiles, saved, opened and saved again with 0 different).
