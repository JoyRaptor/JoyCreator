Picked: FadCam text still in everyday strings, the strings slice of audit Table 1 row 21 (Library/Settings, FadCam leftovers; queue position 46, slot 6)

# Result: Job 20, no visible "FadCam" words left in the app's strings

## What was wrong
Most audit items are already built, taken by one of the 40-plus open `cloud-job/20-*` branches, or wait on the owner or a phone (two earlier slot-6 runs found the same). The open item I could prove here was row 21: words like FadCam, FadRec and FadMic in the app's text.
- The Screen-drawing project dialog's layout default named the old folder `~/Documents/FadRec/Projects`. Code replaces it at run time, but the default was wrong. It now says `Documents/Joy Creator/Screen drawings`.
- Two sentences nothing reads anymore ("Video saved to FadCam folder", "FadMic coming soon!") were still shipped in every language. They are removed from all languages.
- Nothing stopped such text from coming back.

## What changed
- `tools/check_visible_fadcam.py` (new): fails if any string in any `values*` folder says FadCam, FadRec, FadMic or Faditor. Allowed: the "Based on FadCam" credit line and the hidden search keywords.
- `app/src/main/res/values*/strings.xml`: removed `toast_video_saved` and `fadmic_coming_soon` everywhere.
- `app/src/main/res/values/strings_layout_words.xml`: path text fixed.
- `tasks/audits/UNBUILT_ASKS_20261202.md`: row 21 marked; SpriteLab row 13 (key-colour picker) corrected, because `SpritePick` already fixed it.

## Test
Failing first: `20-visiblefadcam-fail-first.txt` (26 problems on today's code: the strings in each of 13 languages, plus the path text). After: `20-visiblefadcam-pass.txt` (0). `tools/check_strings.py` still OK; `run-no-dead-ends.sh` passes. App compile result: see the final line below.

## Needs the Note 9
Open the screen-drawing project list and read the "Projects saved at" line (code overrides it, so expect the real path).

## Not done
The licence/source links in About and `RECORDING_DIRECTORY = "FadCam"` are owner calls. Rest of row 21 (native review of fr/ps) not touched.

App compile (`:app:compileDefaultDebugJavaWithJavac`): passes.
