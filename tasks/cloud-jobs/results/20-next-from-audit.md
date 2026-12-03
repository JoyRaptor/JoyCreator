Picked: Sprite-clip loops on Library cards (Library previews, ranked #6, audit `LIBRARY_PREVIEWS_20261202.md` row "Sprite clips"; queue position 72, slot 2)

Ranked items 1 to 5, 7 to 9 and 11 are landed on joy-creator; 12, 14 and 15 already have slices on open branches; 13 waits on the owner. Of #6, swatches (47175008916) and avatar file kinds (47175324506) were taken, so I took the sprite-clip row, which no branch touches.

## What was wrong
A sprite clip (a sprite built from separate pictures, "Sequence") showed only its first frame on its Library card, while sprite sheets already moved.

## What changed
- `ui/library/LibraryPreviewPlan.java`: new style `CLIP_LOOP`; `pickFrames` (all frames if 8 or fewer, otherwise 8 spread first to last) and `clipFps` (clip's fps, 8 if unset, at most 12).
- `ui/library/LibraryItem.java`: `clipFrames` and `clipFps`, included in `sameShown` so an edited clip rebinds its card.
- `ui/library/PartsReader.java`: fills them for sequence sheets with two or more frames.
- `ui/library/ClipDrawable.java` (new): plays the frames centre-cropped, only while visible; slows to a third (never stops) when animations are off.
- `ui/library/LibraryThumbs.java`: `bindClip` reads the frames off the main thread (2 workers), guarded by a tag so a recycled card never gets another clip's loop; the first-frame still stays underneath and stays if frames cannot be read. Nothing is written to disk.

## Tests
- Failing first: `20-clipcard-fail-first.txt` (the new checks did not compile: no `CLIP_LOOP`, `pickFrames`, `clipFps`, `clipFrames`).
- Passing: `bash tools/library-tests/run.sh` gives 14 passed plus `LibraryPreviewPlanTest: all passed` (`20-clipcard-pass.txt`).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

## Needs the Note 9
Open Library with a project holding a Sequence sprite: the card should move; scroll away and back; check a long clip (over 8 frames) feels right thinned; check the occasional case where the still lands after the loop (a rare race I did not guard against: the loop would be replaced by the still until the next bind).

## Not done
Avatar idle loop, scene poster, VisLab/TextLab look shimmer, video scrub loop (the rest of ranked #6).
