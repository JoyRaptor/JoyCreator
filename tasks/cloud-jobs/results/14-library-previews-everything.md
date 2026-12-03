# Job 14: Library previews for everything: result

## What was wrong
Only some Library tiles had a real preview. Audio had none, fonts showed just "Aa", and brushes, papers, looks, avatars and
scenes still show a plain icon. The audit is in `tasks/audits/LIBRARY_PREVIEWS_20261202.md`.

## What changed
- `LibraryPreviewPlan.java` (new, pure Java): decides which preview style a tile gets, builds cache keys from
  path + modified time + size, picks old cache entries to evict, sets the loop speed (slower for reduced motion, never
  stopped), and turns loudness data into bars.
- `WaveformDrawable.java` (new): audio tile with rounded bars and a soft light sweeping across; runs only while visible.
- `LibraryThumbs.java`: audio tiles now show the waveform (reads once through the existing `AudioExtractor`, which caches
  on disk; kept in memory too). Fonts show their own name plus the "Aa" sample. Recycled tiles reset properly.
- `tools/library-tests/LibraryPreviewPlanTest.java` and `run.sh`: the new host test.
- Nothing is written beside the user's files.

## Tests
- Failing first: the test could not even compile before the change, because `LibraryPreviewPlan` did not exist. I did
  not keep a separate captured output of that failure.
- Passing: `bash tools/library-tests/run.sh` gives 14 passed (old) plus `LibraryPreviewPlanTest: all passed`.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

## Needs the Note 9
Scroll the Library with an audio file and a font present: the waveform should sweep smoothly, the font tile should show its
name in its own face (check it fits the tile), and no new files should appear in the folders. The on-disk eviction is only
planned (the pure `evict` rule exists and is tested but nothing calls it yet, because nothing new is stored by this job
beyond the existing waveform cache).

## Not done
Sprite clip loops, Avatar idle, scenes, TextLab/VisLab look shimmer, video scrub loop, brush and paper sample strokes, palettes.
Images, sprite sheets and video posters already worked. Next in order: avatars, text looks, video loop, then brushes and papers.
