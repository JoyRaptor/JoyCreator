# BUILD-SPEED: cloud builds and downloads stop being the wait

Started 12-08. Branch `claude/confident-sanderson-5de5ed`.

## Measured before (12-08)

- Debug APK 348 MB (199 MB of it the JoyBrush papers); the download was a 295 MB zip, every time, per worktree.
- One stream on a free line: about 3 MB/s, so about 100 s at best; many sessions at once made it minutes.
- Two builds of different commits differ by about 5 MB of the 348.
- Build 5.6 to 7.4 min; every one of the 276 Gradle tasks ran again.

## Plan

- [ ] `fetch` downloads only the parts that changed and rebuilds the exact APK here (checked by SHA-256).
- [ ] The same commit is never built or downloaded twice (shared cache on this PC, reuse of GitHub's copy).
- [ ] Gradle's build cache on the runners; drop the disk clean-up the runners do not need.
- [ ] AGENT_START, one BOARD message.
