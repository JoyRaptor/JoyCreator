# REB-REMOTE: Rebuild Remote smaller

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Remote lets another phone or a browser watch and control the camera. It was kept for launch (10-28 ruling) but is
about 6,500 lines of FadCam's code with its own web server, login and streaming.

## Done when
- [ ] A list of what Remote must keep (watch live, start/stop, torch, login with throttling) and what is cut.
- [ ] The kept abilities rebuilt in small Joy Creator classes, with a JVM test for login throttling and stream
      start/stop, and a Note 9 + browser check on the home Wi-Fi.
- [ ] Remote ring colours (decided 11-15: rings B) kept.
- [ ] STATE.md Remote row updated.

## Where it stands
- FREE-1 verdict "rebuild smaller" ([FREE-1](FREE-1_fadcam_inventory.md)). Files today: `streaming/`
  (`LiveM3U8Server`, `RemoteAuthManager`, `RemoteStreamManager`, `RemoteStreamService`, `LoginThrottle`, about
  4,600 lines) plus the Remote screens and web assets.
- FLD-e (a remote phone as a second camera) is a separate design that may reuse the rebuilt pieces.

## What is left
- [ ] Keep/cut list (code read + owner's 10-28 ruling).
- [ ] Rebuild, one piece per session, old code removed piece by piece.

## Files and traps
- `streaming/*`, `services/RecordingService.java` (stream-and-save names and modes), web assets under `assets/web/`.
- Security: the login and throttling must stay at least as strict; never expose the stream without a password.
