# Job 13: Library won't open from the home page

## What was wrong
The Library door (`LibraryFragment.show`) quietly did nothing if a Library screen was already registered in the app,
even when that one was invisible. A Library left in the back stack under a hidden overlay container (a close that never
finished its fade, for example a quick back and re-tap, or leaving while it was closing) became a "ghost". After that,
every tap on Library from the home page was swallowed. I found this by reading the code; I did not reproduce it on a
phone. I did not find a single commit that broke it. The guard has always been there, and the lobby, hide-list and
folder gate are not involved.

**What "poking random stuff" probably did:** opening Settings, Trash or another overlay replaced the ghost in the
overlay container, or going back cleared the stack. That removed the ghost, so the next Library tap worked.

## What changed
- `app/src/main/java/com/fadcam/ui/OverlayOpenPlan.java` (new): pure decision, "open / ignore a double tap / clear a ghost
  then open".
- `app/src/main/java/com/fadcam/ui/library/LibraryFragment.java`: `show` uses it and clears a ghost Library before opening.
- Test: `tools/jvm-harness/OverlayOpenPlanTest.java`, run with `tools/jvm-harness/run-overlayopen.sh`.

## Test
- Failed first, on today's rule (ignore whenever a Library exists): `FAIL ghost Library, container hidden`, `FAIL Library
  buried under something else`, 3 passed, 2 failed (saved in `13-failing-first.txt`).
- After the fix: 5 passed, 0 failed. `run-sizeclass.sh` still passes (33). `:app:compileDefaultDebugJavaWithJavac` passes.

## Needs the real phone (Note 9)
Cold start, tap Library on the home page; it should open at once. Also try: open Library, back quickly, tap Library again.

## Not done
- The ghost's exact cause (the dismiss and fade race in `OverlayNavUtil.dismiss`) is not fixed. This change makes the door
  recover from it. Other overlay doors (Settings, Trash) use different guards and were not checked.
- I did not run the other suites (Studio, Joybot, cloud); this change doesn't touch them.
