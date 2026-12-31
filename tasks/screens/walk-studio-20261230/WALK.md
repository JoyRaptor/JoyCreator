# Studio walk by tasks/STATE.md, Note 9, 2026-12-30

State: **not started on the phone.** The phone was lent out (Joy Portal sync, then Portal's new build) before the first step.
Resume when the Portal lead says it is released; write the new build's commit here first.

Walk list: tasks/specs/STATE_WALK_STUDIO.md. Order: masks (MASKS_PLAN.md), then a video clip's own sound, then the list in its order, five features per report.

| STATE feature | reachable | works alone | works stacked | preview = export | faults (step, screenshot) |
|---|---|---|---|---|---|

## Also owed when the phone is back (orchestrator, 12-30; rows STU-cutframes, STU-fxencode at d90f395e37)

Check first that the phone's build holds what these rows name; write its commit here.

1. STU-cutframes: `colours_and_sound.mp4` (picture changes every frame), split twice, export. Step the file frame by frame with ffmpeg: right after each cut, does the first picture stand still (about four pictures missing)? Pass or fault, with frames.
2. STU-fxencode: stained_glass, led_board, flag_wave, steamed_glass, one at a time on a clip, export each. Does it finish, and does the film show the effect? Pass or fault, with pictures.
