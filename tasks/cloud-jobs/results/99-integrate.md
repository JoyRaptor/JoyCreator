# Job 99 result: integrate (2026-12-03, queue 20)

## Landed (each merged clean; its tests and the app compile passed)
- `cloud-job/21-joybot-flick-drag-notes-47163335547`: Joybot flick tumble, shouts, lift, scoot, notepad regression fix, option hops. `run-joybot-play.sh` (53486 checks pass; failed first per its note), `run-joybot-flight.sh`, `run-joybot-body.sh` pass.
- `cloud-job/22-joybot-idle-animations-47164140429`: eight idle animations. `run-joybot-idles.sh` passes.
- `cloud-job/23-every-door-opens-the-new-47164383191`: every door opens the new Avatar Studio, classic characters copied in, GIF import door. `run-avatar-doors.sh` and `GifTest` (47) pass; old room stays reachable from the room Menu.
- `cloud-job/20-next-from-audit-47167151461`: sprite editor keyboard shortcuts. `run-sprite-keys.sh` and `run-sprite.sh` pass.
App compiles after all merges. No names/emails/serials seen; no undo ownership or off-switch changes.

## Skipped
- Other `20-next-from-audit-*` runs: older than the newest run of the job (their picks were earlier landed or superseded).
- `19-rotation-fixes`: root cause still unproven (earlier decision).
- `99-integrate-*`: other integrate branches.

## Phone checks owed (Note 9)
- Joybot: flick, lift, edge scoot, notepad after typing, hops on options; idle variety when left alone.
- Avatar: every door (lobby, Library, Joybot, Studio home) opens the new room; a classic character opens and is copied; Menu has Classic and Face test.
- Studio: pick an animated GIF in Sprite, Add; clip keeps timing.
- Sprite editor with a keyboard: arrows, Shift, Space, Delete, Ctrl+Z.

## Not done
- Joybot idles: room and job-done signals not wired from screens.
