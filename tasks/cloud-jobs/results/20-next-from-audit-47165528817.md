Picked: FadCam leftovers in everyday view, ranked #12, second slice: dead-end "coming soon" rows in Records (Library/Records)

# Job 20 result (run 47165528817, queue position 17)

## Why this pick
Ranked #1 to #10 are landed or covered by other notes. #11 and #15 and the Joybot rows are taken by open branches, #13 waits on
the owner's front-door pick, #14 is mostly built. #12 still had visible dead ends.

## What was wrong
In Records, the video menu offered "Upload to FadDrive" with a "coming soon" badge that only showed a toast, and the batch
selection bar had a "Save" pill that only said "coming soon". Both are FadCam leftovers that do nothing.

## What changed
- `app/src/main/java/com/fadcam/ui/RecordsAdapter.java`: FadDrive row and its click case removed.
- `app/src/main/java/com/fadcam/ui/RecordsFragment.java`: batch Save pill set GONE (layout untouched).
- `tools/jvm-harness/run-no-dead-ends.sh`: new source check.
- Audit file: #12 row marked built by this run, phone check owed.

## Test
Failing first on today's code: `FAIL: ...RecordsAdapter.java still offers the FadDrive 'coming soon' row` and
`FAIL: ...RecordsFragment.java batch Save still only says coming soon`. After: `no-dead-ends: source checks pass`.
`:app:compileDefaultDebugJavaWithJavac` compiles (exit 0, `--no-configuration-cache`). This is a source check, not a UI test.

## Needs the real phone
Note 9: Records video menu has no FadDrive row; selecting items shows only the Faditor pill (and Select all) in the bar.

## Not done
About licence/cloud links, old FadCam folder names, FadMic "coming soon" mode toast, app ID (owner decision).
