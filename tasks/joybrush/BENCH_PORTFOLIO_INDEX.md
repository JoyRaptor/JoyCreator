# JoyBrush device workload portfolio: index (PP-h)

One row per workload: the `jb_bench` value(s), where the code is, and the last device result. Update the row when a run is made.
Source of the first table: `reviews/L11_AUDITS_20261216.md` section 2. Run logs name their own device (`device:` line, PP-b).

| Workload | `jb_bench` | Last Note 9 result | Other devices |
|---|---|---|---|
| Stroke replay (ink, pencil, watercolour, oil) | `fastC,slowC,scribble,spiral,topScribble,blue1,blue2,blue3` | `reviews/BENCH_BASELINE_20261016.md`; 12-22 run: measured, not adopted, the owner has to lift the hold | none |
| Brush matrix | `matrix` | `reviews/DEVICE_MATRIX_20261017.md` | none |
| Fill | `fillBench` | 12-22, 5/5: measured, not adopted | none |
| Select, move, paste | `select`, `selectPaint`, `selectA10` | 12-05 (see ROADMAP) | emulator only |
| Animation | `playAll`, `playAllStatic`, `playAllTrace`, `animationClips`, `tweenProbe` | October (`ANIMATION_CLIPS_20261018.md`); 12-22 play-all: measured, not adopted | emulator |
| Editable lines | `lineParity`, `lineMatrix`, `lineReopen` | 12-09 (queue 75) | none |
| Paint media / atlas | `mediaAtlas*Probe`, `mediaSeamProbe`, `lostTileProbe` | see MEDIA-ATLAS rows | none |
| Save and reopen | `lifeOpen`, `then savefile / savecarry / saveleave / reopen` | 12-19 (ATL-j, ATL-k: 1,821 picture + 232 paint tiles) | none |
| Document board export | `then docexport <file>` | 12-22 (page and pen stroke in the exported picture) | none |
| Big canvas (4K, many layers) | `then bigcanvas;savefile` | 12-22: 4096 x 4096, 7 layers (the phone's limit), saved and opened again; measured, not adopted | none |
| Brush import of a large set | `then brushimport <file>` (`tools/make_test_abr.py`) | 12-22: 31 MB, 500 brushes; measured, not adopted | none |
| Sustained load / thermal | 10 runs of the replay (`jb-pp-g-sustained-note9`) | 12-22: 240 rows, no slowdown, battery 28.2 -> 29.4 C; measured, not adopted | none |

Gaps that need hardware we do not have today: Note 20 pass (PP-e: the owner's phone, not to be touched by sessions); a second GPU
family (PP-f: tablet or Fold not attached).
