# Detect: what of FadCam's to rebuild, and in which order

2026-12-24, for the rows free1-screens makes. Counted today: `forensics/` and `motion/` hold about 9,300 lines of Java, plus about
3,100 lines of layouts and 820 lines of its two settings pages. A little of that is already ours (SoundTrigger, SlantChip,
MomentRules, MomentRepair, FilmFiles, MomentDelete).

**The rule for every piece:** write down what it does, build ours from that description without copying, keep the saved moments
readable, run `run-detectmoments.sh` and the walks `detect_hard`, `storyboard_detect` and `detect_screens`, compare side by side,
then delete the old one in the same change.

| # | Piece | Lines | Why here | Points |
|---|---|---|---|---|
| 1 | **The moments' store.** Keep file, tables and column names. Remove "wipe everything when the version differs" (`fallbackToDestructiveMigration`) first: today a changed table, or an older build put on top, empties Detect. Real upgrade steps, a copy set aside before each, and pictures relisted if the store is lost. Never-used parts (sync queue, link log, fingerprints, alerts) stop being written | 600 | Everything else stands on it, and it is the one place left where all moments can go at once | 3 |
| 2 | **The writer** (`DigitalForensicsEventRecorder`, the index). The rules are ours already (`MomentRules`); left are cutting the picture out, its stamp, and noting the film | 1,000 | No screen changes; the tests exist | 3 |
| 3 | **Motion: watching and deciding** (frame difference, the start/stop rules, the detector's wrapper). Test with recorded frames, old and new side by side on the same frames | 1,100 | No screen, but it starts recordings: must not land untested on a real phone | 4 |
| 4 | **The gallery**: photo wall, filters, selecting, saving, deleting. Split into small files | 3,100 | What people see most; needs a look owner and the owner's picks first | 6 |
| 5 | **The moment's info sheet, side menu and gallery help** | 500 | Small, on the parts of 4 | 1 |
| 6 | **Insights** | 860 | Used less; its sums can be tested off the phone | 3 |
| 7 | **Export** | 300 | Its file must stay readable by whoever has one: compare old and new output | 1 |
| 8 | **The two settings pages** (Smart Detection, Motion Lab) | 820 | Already on FREE-1's list; use the settings rows everyone has. Do not count twice | 2 |
| 9 | **The events list** | 880 | Nothing in the app opens it (checked today). Ask the owner whether to finish it or fold it into the gallery; do not rebuild it blind. Move its two extras' names (`EXTRA_OPEN_AT_MS`, `EXTRA_OPEN_PAUSED`), which the players read | 1 |

Together 24 points. POINTS has one row for all of it today, FR1-detect at 5, which puts the settings pages and the finder first;
this is a proposal to split it, for free1-screens to take or leave. Pieces 1, 2 and 3 can each land alone with nothing visible changing. 4 waits for picks; 5 and 7 are safe
fillers. Pieces 1 and 2 touch the same files, so not at the same time.

**Must never change by accident**
- Where pictures lie (`FadCam/Forensics/Snapshots/<day>/<film>/`) and their names (`<moment>_<ms>_<picture>.jpg`): Trash and the
  repair both read them. Moving the folder is a job of its own, like the recordings' move.
- `media_asset.current_uri`: the recordings' move (FR2-d) rewrites it, and Studio finds its marks through it.
- Story Boards hold a picture's id: ids stay.
- Watching never opens the camera or microphone by itself.

**Known and left for these pieces**
- A film renamed before the Library ever listed it has no size on record, so its moments are not found again (piece 2).
- In a split take the second file's start is worked out from what was last seen, until the recorder calls `onNextFile` (asked of
  free1-screens).
