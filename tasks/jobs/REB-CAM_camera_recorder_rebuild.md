# REB-CAM: Rebuild the camera recorder (screen first, engine last)

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Recording is the Capture room's whole point and the biggest block still written by FadCam (about 26,000 lines).
Until it is ours, every fix there fights the fork's code, and the landscape screen still looks and squeezes like FadCam's.

## Done when
- [ ] The Capture screen (today `ui/HomeFragment.java`, 12,865 lines) is a set of small Joy Creator classes with the
      same abilities: camera/screen tabs, stats cards, Menu switch, "When to record" chips, Joybot preview, record /
      pause / shot / torch buttons, fullscreen preview. Phone, landscape tablet and folded/unfolded Fold all fit.
- [ ] A recording-safety test runs on the Note 9 before and after: a 10-minute take, a segment rollover, pause and
      resume, front and back, screen recording, recording with the Joy Creator folder unreachable. Same files, same
      lengths, nothing lost.
- [ ] Only then the engine (`services/RecordingService.java` 7,154 lines, `opengl/GLRecordingPipeline.java` 3,277)
      is split into small classes behind the same service, one piece per job.
- [ ] STATE.md rows for Capture updated (proof level + help mapping).

## Where it stands
- FREE-1 verdict "rebuild clean" (inventory 10-28, re-counted 12-05: [FREE-1](FREE-1_fadcam_inventory.md)).
- Pieces already ours: Joybot on the preview (`ui/lobby/CameraJoybot.java`, 12-09), readable file names everywhere
  (FR2-b, 12-09), the "When to record" chips, the classic doors re-pointed to the Library.
- Known faults the rebuild should absorb rather than patch: UI1-c (landscape layout: chips row cut off, German
  start button text cut, title broken mid-word; `tasks/screens/free1-20261208/tab_g10_capture_screen_german.png`).

## What is left
- [ ] Design page for the Capture screen at phone / tablet / Fold sizes (house look, owner picks: mix-and-match page).
- [ ] Build the new screen beside the old one, selectable (owner rule: keep the old behaviour selectable).
- [ ] Recording-safety test script (Note 9 queue-friendly, coordinates only).
- [ ] Switch the default once the owner prefers the new screen; retire `HomeFragment` after.
- [ ] Engine split, one service piece per job, each with the safety test before and after.

## Specs, handoffs and evidence
- [FREE-1](FREE-1_fadcam_inventory.md) verdict table ("Still FadCam's, and why").
- [UI-1](UI-1_app_ui_leftovers.md) landscape findings 12-09; [TAB-1](TAB-1_every_screen_size.md) for sizes.

## Files and traps
- `ui/HomeFragment.java`, `res/layout/fragment_home.xml`, `res/layout-land/fragment_home.xml`,
  `services/RecordingService.java`, `opengl/GLRecordingPipeline.java`, `fadrec/ui/FadRecHomeFragment.java`.
- Recording loses work when it goes wrong: never land an engine change without the phone safety test.
- FOLD-1 (motion/sound triggers, dual stream) and FLD rows touch the same service: check BOARD first.
