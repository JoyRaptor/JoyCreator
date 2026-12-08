# BUILD-SPEED: cloud builds and downloads stop being the wait

Started 12-08. Branch `claude/confident-sanderson-5de5ed`.

## Measured before (12-08)

- Debug APK 348 MB (199 MB of it the JoyBrush papers); the download was a 295 MB zip, every time, per worktree.
- One stream on a free line: about 3 MB/s, so about 100 s at best; many sessions at once made it minutes.
- Two builds of different commits differ by about 5 MB of the 348.
- Build 5.6 to 7.4 min; every one of the 276 Gradle tasks ran again.

## Done (landed on `joy-creator` 12-08, up to df0050817)

- [x] `fetch` downloads only the parts that changed and rebuilds the runner's exact APK (SHA-256 checked, then re-signed
  as before). Shared cache `C:\Temp\jc-cloud-cache`, newest three. `tools/cloud/apk_map.py`, `apk_delta.py`;
  offline checks `python tools/tests/test_apk_delta.py` (exact copy, resume, bad bytes refused).
- [x] A commit already built or building is reused (`start`, `run`, `emulator`); `CLOUD_BUILD_FRESH=1` forces.
- [x] Gradle build cache on the runners; the disk clean-up only when a runner is short of space.
- [x] AGENT_START "Building", BOARD message.

## Measured after

| What | Before | After |
|---|---|---|
| Debug download | 295 MB every time | 0.2 to 2 MB (real runs) |
| Fetch | about 100 s on a free line, minutes on a busy one | 22 to 61 s; 1 s if already on the PC |
| Same commit again | another build and download | 6 s |
| Build on GitHub | 5.6 to 7.4 min | 4.0 to 4.2 min (first run after landing: 9, filling the cache) |
| Emulator rerun of a commit | 6 min build again | no build |

Not proven: no device install of a rebuilt APK (Note 9 off adb, tablet not connected); it is byte for byte the
runner's file and passes `apksigner verify`. Downloads after a large change (new papers, libraries) are as big as the
change. A PC with no earlier debug APK at all downloads all 348 MB once.

## Left out on purpose

- **No slim "no papers" APK.** The download problem is gone without it, and a second kind of build on the shared phone
  would leave the next session looking at missing papers. It would only shorten the install.

## Follow-ups seen, not done

- GitHub runs at most about 20 jobs at once: with many lanes, runs sat queued for 5 minutes. Fewer, combined emulator
  scripts per run (`script1,script2`) would shorten the queue.
- A test run takes 11 to 13 minutes and rebuilds its prerequisites; the build cache may already help, not measured.
- The cached emulator APK is only reused once the first run of a commit has finished its build.
