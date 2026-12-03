Picked: Hide the nine "coming soon" gadget rows, a FadCam leftover (Settings / Capture side menu, audit ranked #12 slice)

# Job 20 result (queue position 29, run 47167429458)

## Why this pick
My slot was 9 on the ranked list. Everything the list's top items name was already built on a branch or taken by a parallel
run (export range, bookmarks, previews, scrubber, model routing, before/after, AI launchers...). I first tried two Joybot rows
(trick action, "Show me around") and found both already built and wired (`TrickWords`, `JoybotActions.do_trick`, `LobbyGuide`
tour): the audit rows are stale. Ranked #12 (FadCam leftovers in everyday view) still had a real gap, so I built that.
What I checked and left alone: the new About page keeps the GPL notice and source link on purpose (licence duty); there is no
Pro or donation text in the app any more.

## What was wrong
Nine gadget rows (compass, sound meter, sensor dashboard, speedometer, clinometer, pedometer, metal detector, parking marker,
QR generator) show in the classic Settings and Capture's side menu and only open a "coming soon" sheet. They were hidden only
if the owner's hide list named them, and that list is empty, so they showed at every launch.

## What changed
- `app/src/main/java/com/fadcam/launch/LaunchList.java`: `GADGET_STUBS` and `hiddenGadget()`; the nine are always hidden,
  torch and QR scanner (real) never.
- `app/src/main/java/com/fadcam/launch/LaunchGate.java`: `gadgetHidden` uses it; `hideGadgetRows` no longer skips when the list is
  empty. Rows and code stay in the layouts; nothing deleted. Listing a real gadget as `gadget_<id>` still hides it.
- `tools/jvm-harness/LaunchDoorsTest.java`: new checks.
- Audit file and `tasks/STATE.md` (launch switch row) updated.

## Test
- Failing first: `bash tools/jvm-harness/run-launchdoors.sh` on today's code: compile error, `hiddenGadget` does not exist
  (5 errors); the rule was not there.
- After: all 18 checks PASS (nine stubs hidden on an empty list, still nine, torch and QR scanner not hidden, earlier door checks).
- App compile (`:app:compileDefaultDebugJavaWithJavac`): see the last line of this note.

## Needs the Note 9
Open classic Settings and Capture's side menu: no "Soon" gadget rows; Torch and QR scanner still there; nothing else moved.

## Not done
"Coming soon" FadMic and Profiles, Motion Lab, Wear OS etc. remain a decision on the owner's hide list (his pick). Old folder
names and the `com.fadcam` app ID wait on him. The stale audit rows (tricks, tour) should be corrected by the reviewing session.
