# JB-PAPER-RES: compare paper detail, brush response and package size

**Milestone:** M1 · **State:** 🟡 sizes measured 11-17 (205.7 MB to 29.1 MB proposed, owner picks owed); the 45-paper build is no longer on the Note 9; owner/GL acceptance open · **Owner:** JoyBrush coordinator + paper specialist (Codex) · **Checked:** 2026-11-17 (handoff at the end)

## Why it matters
Keep convincing physical paper while choosing phone-friendly texture sizes. Compare the same crumpled paper at2048/1024/512 rather than silently lowering quality or shipping45 full-size textures.

## Done when
- [x] Preserve all45 selected expanded source images and recipes; all45 reactive offline masters and two reduced profiles prepared.
- [x] Preserve independently filtered height² in packed profiles and verify production catalogue/native host BitmapFactory (four tests passed).
- [x] Build matched baseline and evaluation APKs; measure size increase.
- [x] Upgrade the verified sandbox Note9 in place; complete saved-file path/length/hash set unchanged, exact installed APK verified.
- [x] STATE row/wing roadmap/evidence updated with limits.
- [ ] ActualNote9 decoder/GL/mips/residency/seams, save/reopen/export and every relevant brush-family comparison.
- [ ] Owner chooses acceptable texture detail/feel. Installed is not creative acceptance.
- [x] All45 offline masters completed; root verified135 actual files and51 unique inputs,205722497encoded bytes.
- [ ] Approved final phone profiles/integration; no bulk shipping by assumption.

## Current full-library checkpoint
All45 masters plus two reduced comparisons are installed on the Note9 atded8d4699.
APK379901966bytes; all141 fixture asset hashes verified inside APK, exact installed
hash verified, complete266saved files unchanged across all three saved roots.
Full1197engine tests (including15ownership) and4integrated production decoder tests
passed. [Note9 idle GPU traversal PASSED October30](../joybrush/reviews/FULL_PAPER_GPU_20261030.json):
94visits,282live/279retired texture checks, max3paper textures/46137340logical mip
bytes after adoption;266saved files unchanged. Creative/feel and actual borrower
continuation/pixel/save/export acceptance remain OPEN.
[Current source/build/install and next gates](../joybrush/reviews/FULL_PAPER_PHONE_BUILD_20261029.md).
[PC tester options and limits](../joybrush/reviews/PAPER_PC_TESTERS_20261029.md).
Local Media Lab is served on127.0.0.1:18777 from the evaluation checkout with all45
masters. Reload between paper comparisons to avoid the older lab's texture retention.

## Historical initial three-resolution checkpoint
Evaluation branch lead/paper-evaluation-20261029, tested assetscodecbc693e97, APK8420d5173. It combines leadace333729 with published runtime/buildaa6cc4143 in baselinecd1e48805, then adds ONLY9 paper assets/three catalogue pairs plus tests/docs. HYG-2 is not thereby complete; no runtime assets landed on main.

Baseline169549163bytes; evaluation177213152bytes: +7663989bytes/+4.52% (matched arm64 debug builds, not release size). ActualNote9SM-N960U/API29 installed SHA36f9492e57c5de8f3aff896ddf6cebde0c5c2d589b2582d3d5b0daaf333b2e57. All33 saved files unchanged during install; temperature28.0→28.1C; claims released. No activity launched or drawing edited.

## What is left
Follow [the current canvas/device and compression plan](../joybrush/reviews/PAPER_TEST_PLAN_20261030.md).
All45 masters are in the sandbox evaluation APK; they are not approved shipping
materials. Master baking is complete. Remaining work is device/creative acceptance,
compression benchmarking, then base-app/optional-pack decisions.

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): paper flags work
On a new test drawing. Screens in `tasks/screens/phone-sweep-20261205/` (`27_` to `29_`).
- ✅ Paper sheet shows a flag chip under every paper; one tap sets "keep" with a badge on the swatch (both rows).
- ✅ "Only flagged" leaves just the flagged paper; the flag is still there after closing and reopening the sheet.
- ✅ `Supplies/Papers/Paper picks.json` is written with the paper, flag and date; cycling the chip back to "flag" empties it.
- ✅ "Share my picks" opens Android's share sheet with the list (nothing was sent).
- The phone had no picks file before; the session removed the one it made.
- Not tried: painting on the 40 full-size papers, "Pack?" / "Don't like" for the paper on the canvas, phone decode of grey heights.

## Specs, handoffs and evidence
- [Current wing roadmap](../joybrush/ROADMAP.md), PAPER-PORTFOLIO.
- [Build/install and remaining gates](../joybrush/reviews/CRUMPLE_PHONE_BUILD_20261029.md).
- [Measured artifacts and protected install](../joybrush/reviews/CRUMPLE_PHONE_RESULT_20261029.json).
- [Independent host XML receipt](../joybrush/reviews/CRUMPLE_PRODUCTION_DECODE_20261029.json).
- Paper pipeline: codex/paper-approved-20261029@8e5a8ddb5; source/master/profile receipts remain on that branch and local visualization artifacts.

## Files and traps
No shipping ID/default replacement. This isolated evaluation includes a narrow
paper-only GPU lifetime fix, explicit live borrowers and cold pins; it is no longer
a resource-only overlay. Keep full2048 masters. Separate encoded package size,
logical retained mip bytes, transient CPU allocations and actual driver residency.
Private device mapping remains tools/devices.local.sh under C:/+Projects/JoyCreator.
Never commit serials/uninstall/clear data/touch owner drawings/rotate/monkey-launch.
One admitted heavy job and one phone owner at a time.

## Owner follow-on, October29
[Codec research](../joybrush/reviews/PAPER_CODEC_OPTIONS_20261029.md) records modern
storage/GPU compression choices. It is a separate unstarted benchmark; current
phone variants and feel comparison remain unchanged.

### Current owner order: full library, compression, then packs
The owner explicitly requests all45 full-resolution masters on the sandbox phone
for evaluation before choosing removals or downloadable packs. The205722497-byte
master payload is an evaluation baseline, not an accepted shipping footprint.
Target a10× reduction in the subsequent codec benchmark while measuring quality;
that ratio is a goal, not an established result.

- [x] Stage all45 master catalogue pairs plus the two existing reduced comparisons
  in isolated `lead/paper-full-evaluation-20261029` (resource checkpoint05f845ac9).
- [x] Verify all141 packaged asset hashes and production host decoding; preserve shipping IDs.
- [x] Integrate paper GPU collection with explicit borrowers/cold pins;1197host tests pass.
- [x] Build and protected-install full45masters/two comparisons;266saved files unchanged.
- [x] Independently validate full47entry/94visit Note9 GL traversal report.
- [ ] Verify actual GPU borrower continuation/cold rollback, previews/transient load,
  matched Background+Surface brush response, seams and scratch save/reopen/export.
- [ ] Owner evaluates full library and matched Background/Surface brush response.
- [ ] Benchmark compression with decoder overhead, physical-map fidelity, CPU/GPU
  memory and load-time evidence; preserve the approved full-resolution masters.
- [ ] After evaluation/compression, choose base-app papers and optional packs.

## Offline master phase CLOSED — October29
Paper branch085841ddd is pushed and remote-verified. Root independently verified all
135 actual output hashes/modes/dimensions,51 unique recorded source/recipe inputs,
45 successful resource receipts with termination/claim release and the exact total
205722497bytes (look63614156, height117214451, fluid24893890). Maximum observed
child peak594.42MiB. [Independent aggregate proof](../joybrush/reviews/PAPER_MASTERS_COMPLETE_20261029.json).
The initial3-profile-only APK is superseded by the full45 evaluation install above.
Numerical preparation
is not measured physical paper accuracy or creative/GL/seam/feel acceptance. No
codec experiment or runtime-format change was started.

## Handoff 2026-11-17: size measured, selection proposed, nothing converted (paper wrap-up session, Claude Fable 5.2)

Report for the owner: [audits/paper_wrapup_20261117.md](../audits/paper_wrapup_20261117.md). His options page:
[design/PAPER-size-options.html](../design/PAPER-size-options.html). Data and scripts:
[audits/paper_wrapup_20261117/](../audits/paper_wrapup_20261117/).

**Checked against Codex's 11-17 handoff:** every number holds (135 master files, 205,722,497 bytes; both branches
pushed at the stated commits; evaluation app 379,901,966 bytes with the stated fingerprint, 234.7 MB of it paper).
**Stale:** the Note 9 no longer runs the evaluation build. On 11-17 it has the ordinary build installed 09:16
(181.5 MB), with no `eval_` papers. The owner's "the papers look alike" was about the 29 shipping surfaces.

**Found:**
- No exact format shrinks the grain (lossless WebP saves 1%). Half width + JPEG: 205.7 MB to 29.1 MB (7.1 times),
  22.1 MB if the water map keeps only the channel the shaders read, under 20 MB without the 5 doubles.
  WebP gives the same sizes as JPEG and the JVM tests cannot read it, so JPEG.
- Of the 45: 24 new materials, 7 re-makes of shipping papers from the same photos (`eval_owner_*`), 5 doubles
  (`eval_earlier_` chalkboard_black_01, construction_tan_03, rice_cream_01, sugarcane_01, sugarcane_02 are the
  same pictures as owner_2, 1, 7, 9, 10), 9 variants.
- All 45 have relief 0.15 and `lightByDefault: false`; their six physical numbers are per family, untested.
- No shader reads fluid G, B or A, nor `anisotropy` (only `jb_media_bake.frag` samples the fluid map; the wet
  shaders read `.r`). 13 older surfaces have no fluid map and share the default numbers.
- The chooser (`PaperSheetView`) draws 40 dp circles of a 1:1 crop; surface circles are lit grey, light capped
  at 10%.

**On branch `claude/paper-wrapup-20261117` (pushed, NOT landed; engine session, please look before it lands):**
- `PaperCatalogues.problems`: a `packed: false` surface may end in `.jpg` (packed surfaces and fluid maps stay
  PNG). Two new tests in `PaperCatalogueTest`. Inert: no shipped file uses it.
- `joybrush/tools/paper/shrink_papers.py`: masters folder in, half-size copies and catalogue rows out, into a
  folder of its own. Doubles texelPx and slopeRange, halves hexTexels (the rule of Codex's p1k profile).

**Not done, in order:**
- [ ] Owner's picks on the options page. Nothing is converted until then.
- [ ] Prove a grey JPEG height decodes on Android as the JVM reads it (the evaluation branch's
      `CrumplePaperProductionDecodeTest` is the template), and teach `lab/media/js/paper.js` line 37 and
      `tools/paper/material_gpu_check.js` line 36 not to label every file `image/png`.
- [ ] Reinstall the 45 on the Note 9 at the picked size beside the masters; then Codex's open gates (brush
      families, seams, save/reopen, export) on the picked size.
- [ ] Relief, Light and the six numbers per material, by painting.
- [ ] Final ids and names (drop `eval_` and "Test"); the 7 re-makes take the shipping ids' places; hide, do not
      delete, the 10 old procedural surfaces (documents store their ids).
- [ ] Chooser: bigger swatches, a rubbed-pencil surface swatch, groups (a screens-lane job; owner sees it first).
- [ ] Papers from packs (PACK-1 spec; nothing built). `LaunchMaterialsTest` counts only `*.png` toward its
      25 MiB budget: JPEG heights would slip past it, so count every picture when heights change format.
- [ ] Today's 17 one-megabyte height PNGs could go the same way (about 14.5 MB to about 7 MB): owner's eye first.

**Not checked today:** nothing installed, nothing painted, no seam judged by eye, Play's size limits not looked up.

### Later on 11-17: the owner's rulings, and a test build on the Note 9

- **Owner ruling: no duplicate papers.** The 5 doubles are out for good (`eval_earlier_` chalkboard_black_01,
  construction_tan_03, rice_cream_01, sugarcane_01, sugarcane_02). 40 papers remain.
- **Owner on the options page:** he sees a loss at half width, at 100% and at 300% zoom; the tighter format by
  itself changes little to his eye. He wants to paint on the full-size papers before any shrinking. A
  combination is open: colour at full width in the tighter format, tooth smaller (about 46 MB for the 40,
  estimated from one paper, not measured on all).
- **Test build, never to land:** branch `claude/paper-eval40-20261117` (18382fbf2) adds the 40 full-size
  evaluation papers beside the shipping ones (184 MB of paper, app 348 MB). Installed on the Note 9 on 11-17 at
  14:37; opened once, no crash; the Paper sheet was not opened and nothing was painted by the agent. Any other
  session's install replaces it. A rebuild on the newest main line follows.
- **Fluid maps stay whole** (engine session, 11-17): its paper-fibre work reads the direction and pore channels;
  the visible bleed along fibres still needs a new pigment-carrying term, to be shown in the PC media lab first.
- **Landed 11-18:** the catalogue rule (a `packed: false` surface may be a grey JPEG) and
  `joybrush/tools/paper/shrink_papers.py`. Inert: no shipped paper uses them. Cloud tests on the branch:
  JoyBrush core 3020 and androidkit 1368, none failed (run on the 11-17 base).

### 12-05: every paper in the app, and a flag on each (PAPER-PICKS)

Owner asks of 12-05: land every paper full size so he can test them all on his phone, and let him flag each one so
we know what ships, what is cut and what may become a paid pack.

- **Landed:** branch `claude/paper-all-20261128` (592484521, built 11-28) merged onto `joy-creator` without
  conflicts: the 40 kept papers (24 new materials, 7 re-makes, 9 variants; the 5 doubles stay out per his 11-17
  ruling) in the Background and Surface rows, plain names, newest and most practical first. 72 looks, 69
  surfaces. `LaunchMaterialsTest` counts every picture (png and jpg) against 256 MiB until the papers are shrunk.
- **Flags:** in the Paper sheet, a one-tap flag under every paper (none, Keep, Maybe a pack, Don't like), a badge
  on flagged papers, Keep / Pack? / Don't like buttons for the paper on the canvas, an Only flagged tick box and
  Share my picks (the list as text).
- **The file:** `Supplies/Papers/Paper picks.json` in the Joy Creator folder (Supplies follows the folder's own
  Supplies role if he renamed it). One entry per paper, grouped keep, maybe pack, don't like:

  ```json
  { "about": "...", "papers": [ { "id": "eval_linen_1", "name": "Linen canvas 1", "flag": "keep", "date": "2026-12-05" } ] }
  ```

  Flag words read by hand: keep, maybe pack (or pack), don't like (or dont like, cut). A word the app does not
  know is kept. To read it: `.\tools\phone.ps1 adb shell find /sdcard -name "Paper picks.json"`, then
  `.\tools\phone.ps1 adb pull "<that path>"`; or ask him to tap Share my picks. A private copy sits in the
  app's files (`paper-picks.json`) while no folder is reachable.
- **Next:** he paints on the papers and flags them; then remove the Don't like ones (catalogue rows and files;
  keep ids that old drawings store hidden, not deleted), move Maybe a pack to a pack (PACK-1), and shrink the
  keepers (`joybrush/tools/paper/shrink_papers.py`, his eye first).

### 12-24: the grey heights on Android (PAP-c, jb-tools)

- **Reading:** the emulator walk `jb_paper_decode` reads every shipped surface as the app does and compares checksums with the PC: 69 of 69 the
  same, and so are the slopes made from them. A person's own paper with a grey JPEG height: no difference from the PC's reading.
- **Saving, opening, exporting:** a drawing on a shipped 2048 px paper and one on a person's own paper: the paper is kept, both exports are the same
  file, and it opens again on the right paper (bench step `papers`, `PaperBench.kt`).
- **Memory:** unpacking a 2048 px height took 118 MB of working room for a moment; now 16 MB (`HeightUnpackMemoryTest`). A phone with none left
  shows the paper's plain colour and says so, where the app closed.
- **Left:** the final ids, once the owner has picked. No paper was removed or shrunk.
