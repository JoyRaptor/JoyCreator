# Cloud job 20: stranded branches integrated (2026-12-03/04)

Branch `integrate/stranded-20261203`, based on `6c0fbc283` (`origin/joy-creator`).
Purpose: the sixteen `cloud-job/*` branches that were built but never merged into
`joy-creator` were merged so the owner can test them on the phone together.

## Merged

| Branch | Feature | How it merged |
| --- | --- | --- |
| `20-next-from-audit-47245909617` | Launcher/shortcut icon choices drop FadCam's joke icons | clean |
| `20-next-from-audit-47247426330` | Avatar stance pictures + "A new stance" sheet (PARITY 25) | clean |
| `19-rotation-fixes-47036521129` | Status/navigation bar padding on rotate (job 19) | clean |
| `20-next-from-audit-47245080622` | Object drawer re-places on a wide window | clean |
| `20-next-from-audit-47190667556` | JoyBrush PSD layer export (JBX-19) | docs resolved |
| `20-next-from-audit-47244480322` | Studio trim selected across objects (STU-F4) | docs resolved |
| `20-next-from-audit-47245324580` | Export profile plan (low bandwidth -> H.264 Baseline) | docs resolved |
| `20-next-from-audit-47246898264` | Puppet drawer peek in landscape | docs resolved |
| `20-next-from-audit-47243940307` | Joybot revision guard (BOT-3) | docs resolved |
| `20-next-from-audit-47245440438` | Avatar Turn right round + turn pads (PARITY 36) | docs resolved |
| `20-next-from-audit-47246415752` | Avatar Show-off loop + voice meter (PARITY 35) | hand merge: kept both `Inputs` blocks |
| `20-next-from-audit-47239981611` | Library live jobs strip (SHELL-20) | docs resolved |
| `20-next-from-audit-47241152686` | Brush import: plain "not a brush file" message | docs resolved |
| `20-next-from-audit-47178348122` | SpriteLab key eyedropper after reorder (KeyPickMap) | hand merge: kept HEAD eyedropper, kept KeyPickMap (it now backs `cellRectSource`) |
| `20-next-from-audit-47179100287` | Library sprite clips loop on the card (ClipDrawable) | hand merge: kept supply tiles and clip loop side by side |
| `20-next-from-audit-47167592379` | JoyBrush symmetry line is one Undo step (JBX-04) | hand merge: kept undo interceptors and guide history |
| `20-next-from-audit-47164196223` | Joybot model per step (BOT-4) | hand merge: kept HEAD's `StepRouter` engine, grafted the branch's `StepModelsDialog` and per-role prefs onto it |

## Dropped as duplicates (already on `joy-creator`, newer)

| Branch | Why |
| --- | --- |
| `20-next-from-audit-47181074616` (LumaKey) | HEAD already ships STU-G7: `ChromaKey.cleanMode`, `MODE_LUMA_*`, the shader branch, the chips and `LumaKeyTest`; HEAD also adds schema-13 stamping and the mode overload. The branch is an earlier draft with different constant names. |
| `20-next-from-audit-47239968202` (MarkNames) | HEAD's jump chip already announces "3 of 7, Verse (start)" via `MarkStep`; the branch's `MarkNames` duplicated it and would have left two competing name lookups. Its `announceMark` call on a plain bookmark tap was dropped with it. |

## Proof run on this branch

- `:app:compileDefaultDebugJavaWithJavac`, `:joybrush-android:compileDebugKotlin`,
  `:studiokit:compileDebugJavaWithJavac` - success.
- Pure-Java harness, all green (`build/run-jvm-tests.ps1`, mirrors each `run-*.sh` on Windows):
  `StepRouterTest` (29), `KeyPickMapTest`, `LibraryPreviewPlanTest`, `TurnPadsTest`,
  `StanceKindsTest`, `BarPaddingTest`, `BatchTrimTest`, `ExportProfilePlanTest`,
  `DrawerPlaceTest`, `LiveJobsTest`, `PuppetDrawerPeekTest`, `AppIconChoicesTest`,
  `SignalMapTest`, `InputsTest`, `LumaKeyTest`.
- Not covered by a host test: `RevisionGuard` (compiled only). Everything here is still
  **phone check owed**.

## Notes for the next session

- The docs merge initially ran with the wrong PowerShell encoding and inflated
  `tasks/STATE.md` to 52 MB (and `20-next-from-audit.md` to 45 KB of double-encoded text).
  Both were reset to the clean `origin/joy-creator` text; the sixteen features were
  re-documented in a new section at the end of `STATE.md`, so the branch copies of those
  two files are superseded (their per-branch detail survives in the individual
  `20-next-from-audit-<run>.md` notes and in `tasks/audits/UNBUILT_ASKS_20261202.md`,
  which merged cleanly and keeps both sides). `build/resolve-docs.ps1` now reads and
  writes UTF-8 explicitly.
- `build/run-jvm-tests.ps1` exists because there is no bash on this PC (WSL has no distro);
  it mirrors each test's own `javac` list.
