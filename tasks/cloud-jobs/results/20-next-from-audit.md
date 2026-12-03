Picked: Hide or finish the FadCam leftovers in everyday view, ranked #12 (Settings / Capture / launch list)

# Job 20 result

## Why this pick
Ranked items 1-10 are all built or taken by open cloud branches (04, 05, 06, 01, 02, 03, 13, 14, 08-12) or results. #11 (Studio time
scrubber for sprites, sound and picture-in-picture) is large. #12 is the next one with a phone-free piece.

## What was wrong
The launch hide list works for the nine "coming soon" gadgets, but Capture's side-menu "Profiles" row (which only says "coming soon")
had no door wired to the list, so even when the owner lists `capture_profiles` it would stay visible.

## What changed
- `app/src/main/java/com/fadcam/launch/LaunchList.java`: `keyForCaptureDoor` and `hiddenCaptureDoor` (profiles, fadmic).
- `app/src/main/java/com/fadcam/ui/HomeSidebarFragment.java`: the Profiles row hides when `capture_profiles` is listed.
- `tools/jvm-harness/LaunchDoorsTest.java` and `run-launchdoors.sh`.
- Audit file row 12 marked "built by cloud job 20 (slice), phone check owed".

## Tests
- Failing first: the test did not compile on the old code ("cannot find symbol keyForCaptureDoor").
- After the fix: all 6 checks pass. `run-ideas.sh` (the other user of LaunchList) and `:app:compileDefaultDebugJavaWithJavac` were run after the change (compile OK).

## Needs the real phone
Nothing is visible yet: the hide list is still empty (owner's pick), so Profiles still shows. Once `capture_profiles` is listed, check
Capture's side menu has no Profiles row.

## Not done
- FadMic segment in Capture's mode switcher: not hidden, because its sliding indicator is sized from the segments and needs a phone to check.
- Filling the hide list (owner's pick, `tasks/audits/launch_hide_list_20261115.md`), About licence and cloud links, Pro/donation text, old folder names and the app ID.
- The Profiles hide is a small slice, not the whole of #12.
