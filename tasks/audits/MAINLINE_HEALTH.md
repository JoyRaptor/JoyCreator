# Main line health

One full pass over `joy-creator` on the Surface PC (Windows 10), night of 24 to 25 December 2026.

**Commit tested: `f75fa38b6`. One Joybot check failed once in four tries and is not explained; no other fault in the app was found.** Later commits are not covered, except where a line says so.

*Corrected on 25 December. The first version called this commit clean, left out the Joybot failure, and was wrong about joyfolder and jb-android.*

| What | Result |
|---|---|
| UI gate | 13 of 13 |
| jb-core | 3495 passed, 0 failed |
| jb-gl | 11 passed, 0 failed |
| jb-androidkit | on GitHub 1745 tests, 0 failed; here 1 failed (KillMidSave, Windows only) |
| jb-android | here 1199 tests, 4 failed (ExportNote, two in TwoPhones, VersionsToTrash; Windows only). On GitHub 8 classes red, because Maven refused the Robolectric download (HTTP 429) |
| joyfolder | passed |
| Joybot suites | all passed but one: joybot-trouble, 152 passed, 1 failed |
| Studio list | 446 suites: 438 passed at once, 8 after the repairs below |

## The eight, and why each was red

None of these eight was the app. Seven needed a repair to this PC or to the check itself; one only needed quiet.

| Suite | Cause | What made it pass |
|---|---|---|
| cellnaming, sheetrig | Git for Windows 2.56 garbles a list of paths handed to java | `java-lists.sh` |
| keypick, layerswatch | the same, and a path separator in the runner | `java-lists.sh`, runner mended |
| angles | no `unzip` on this PC, and the runner went on with an empty file | runner uses `jar` |
| labs-audit | the check renames a draft in a way Windows does not allow | check mended |
| cleanalign | ffmpeg 9.1's AAC encoder hangs on one test sound | ffmpeg told to use its `fast` coder |
| markdoc | a 4 second limit, missed while the PC was busy | run again alone, unchanged |

The first six were run again on the same commit with the changed files from `surface/test-tools` (`9405361ed`), which has not landed.

cleanalign was run with a wrapper round the PC's own ffmpeg. The app ships ffmpeg 6.0. Whether that version can hang on this sound has **not** been tried.

## Open: joybot-trouble, failed once in four

"JoyBrush's chat gets it when it opens again" (`TroubleE2E.java` line 333). Joybot is asked in JoyBrush, that chat is closed, and the answer should wait for it. Once, no answer was waiting (`got 0`, expected 1). The other checks passed.

- First run, about 05:09: failed. The PC was also running Studio suites and several helpers' checks.
- Three more runs of the same commit, later that morning: 153 passed, 0 failed each time. The PC was busy then too, with Gradle builds.

The check looks 0.3 seconds after Joybot has stopped working. A slow PC could miss that, but it could also mean a short moment in the app when the answer is in neither place. Neither is proven.

## Repairs since

The five Windows-only failures above and the Robolectric download are mended on `surface/test-tools` (`9b770bec5`), not landed. Only the classes concerned were run there, not the whole suites.

## Two light checks, on the later `266966b38`

Both red on the main line, handed out by the orchestrator:

- `check_visible_words`: `strings_capture_more.xml` lines 11 and 12 still say VisLab.
- `check_palette_hex`: one colour in `StoryBoardCardView.java` line 59, and the rainbow in `FanButton.java` line 19.

## Not covered

- Emulators, real phones, the signed release build.
- The whole jb-android suite with the repairs in.
