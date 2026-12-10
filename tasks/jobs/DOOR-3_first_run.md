# DOOR-3: First run: intro, permissions, folder, a demo project

**Milestone:** M2  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-10-27 against STATE §8 and the legacy screens audit

## Why it matters
A stranger's first two minutes. Today the intro still carries FadCam's shape: permissions all up front, and a
"verify you are a human" screen written for a covert recorder.

## Done when
- [ ] The intro uses the copy the owner approved on 9-09 (he must paste it: S5).
- [x] Permissions are asked where they are first needed, not all at the start. 11-14 (SHELL-36): the intro asks for nothing; Capture asks for the camera and microphone on the way in and at Start (`ui/permission/CaptureAccess`); other rooms already asked at use. Fold + Note 9 shots `tasks/screens/shell-20261113/`.
- [x] The "verify you are a human" screen is rewritten or removed (it fails Play review as it stands). 11-13 (SHELL-35): three plain promises, no forced ticks, no FadCam privacy link; its Joybot key buttons wired. Note 9 shots `tasks/screens/shell-20261113/after_11..13_*`. English only; our own privacy link waits on PRIVACY.md being published.
- [x] The Joy Creator folder step (required since 10-14) sits naturally in the flow. 11-13 shown on Android 11+ (`<queries>`), 11-14 restyled and opened straight after the intro with no lobby flash (SHELL-37; Fold). Optional Joybot hello waits on BOT-5.
- [ ] A small demo project you can press play on (the design record lists its assets).
- [ ] Onboarding and What's New use the Joy Creator theme (today: legacy MaterialComponents themes).
- [ ] Phone-verified; STATE §8 updated.

## Where it stands
- `OnboardingActivity` (AppIntro host, legacy theme), `OnboardingWelcomeFragment` (new look),
  `OnboardingHumanFragment` (mixed), `OnboardingPermissionsFragment` (old look): see
  [legacy_screens_audit.md](../audits/legacy_screens_audit.md) §1.
- Design record: `tasks/design/UI-The-Marquee_lobby_and-first-run-intro.html`.

## What is left
- [ ] S5 from the owner (the intro text).
- [ ] Design together with DOOR-2 (same records, same picks page).
- [ ] Build, phone-verify on a fresh install (on the Note 9 as a second app ID, never by clearing data).

## 2026-12-09 DR3-b / DR3-c: fresh-install pass on the cloud emulator (branch claude/firstrun-20261209)
- Script: `tools/cloud/emulator/scripts/first_run_walk.sh` (intro pages, folder step with a real folder pick, lobby, Settings > What's new).
  Run: `powershell -File tools/cloud-build.ps1 emulator claude/firstrun-20261209 first_run_walk both`.
- Before run 48412172120 (shots `build\cloud\emulator-48412172120\`). Found: intro page 2 had three left edges (rows 55px, card 4px, button 32px);
  "Add it now" was a purple gradient pill and the handshake a hard-coded teal; welcome hairline said 1 of 3 on a 2-page intro;
  folder-step buttons were content-wide and left-hung; What's New footer named a "Show Intro" toggle that Settings calls "Show the intro";
  the "Show the intro" row still promised a permissions guide the intro no longer has; primary intro buttons had no hover label.
- Fixed in code (intro text itself untouched, owner owes S5): page 2 one left edge, zinc secondary pill, token cyan, hover labels, hairline 1/2,
  full-width folder pills, the two stale strings. Permission steps and flow order unchanged.
- Left as is: page 1 magenta glow (the design record's welcome glow), Joybot orb purple elsewhere, stock Android folder picker (system UI), English only.
- DR3-b "What's New in the Joy Creator theme": `WhatsNewScreen` and `OnboardingActivity` already use `Theme.FadCam.JoyCreator` in the manifest; the audit's legacy-theme note was stale.

## Landed 12-09 (project lead)
DR3-b closed: emulator 48443145960 walked a fresh install on phone and tablet (intro page 2 promise rows aligned with the card text, ea0694eed; folder step; What's New). DR3-c stays 1 point, owed after the rush: a fresh install on a real phone (second app id on the Note 9).
