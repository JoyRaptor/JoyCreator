# Main line health

One full pass over `joy-creator` on the Surface PC (Windows 10), night of 24 to 25 December 2026.

**Commit tested: `f75fa38b6`. No fault in the app found.** Later commits are not covered, except where a line says so.

| What | Result |
|---|---|
| UI gate | 13 of 13 |
| jb-core | 3495 passed, 0 failed |
| jb-gl | 11 passed, 0 failed |
| jb-androidkit | 1745 passed, 0 failed (on GitHub) |
| jb-android | not clean: 8 classes red, all because Maven refused the Robolectric download (HTTP 429) |
| Studio list | 446 suites: 438 passed at once, 8 after the repairs below |

## The eight, and why each was red

None was the app. Seven needed a repair to this PC or to the check itself; one only needed quiet.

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

## Two light checks, on the later `266966b38`

Both red on the main line, handed out by the orchestrator:

- `check_visible_words`: `strings_capture_more.xml` lines 11 and 12 still say VisLab.
- `check_palette_hex`: one colour in `StoryBoardCardView.java` line 59, and the rainbow in `FanButton.java` line 19.

## Not covered

- joyfolder was not run on this commit in this pass.
- Emulators, real phones, the signed release build.
- jb-android until the Robolectric download is settled.
