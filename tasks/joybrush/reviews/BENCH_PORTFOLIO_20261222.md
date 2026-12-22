# Note 9 bench portfolio, 2026-12-22 (PP-a)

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
