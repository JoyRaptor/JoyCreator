# BOT-A29: Joybot starts the screen recording and drives the camera bubble (12-04)

**What was missing.** Joybot could pause and stop a screen recording but never start one, and could not touch the camera bubble.

**What changed.** Asked in your own words, Joybot opens Android's own "Start now" prompt; the recording begins when you tap it
(with no sound, and he says so, if the microphone isn't allowed). New `camera_bubble`: show, hide, shrink, grow, move to a
corner. Showing it needs your own words and your permissions; a computer on the bridge can't turn the camera on.
Files: `CaptureRules`, `CaptureActions`, `BubbleActions`, `BubbleCorner`, `TransparentPermissionActivity`, `FloatingWebcamService`.

**Failing first:** the new IdeaEngineTest checks did not compile on today's code (`cannot find symbol decideBubble`, 16 errors).
**After:** 1567 passed, 0 failed.

**Still needs the phone:** record my screen from Joybot (lobby and editor); show / shrink / move / hide the bubble.
