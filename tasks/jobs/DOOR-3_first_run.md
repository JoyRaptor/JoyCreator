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

## 2026-12-22 DR3-c: the Play build's fresh install, and what is left for the owner
- Proven on the cloud emulator (1080x2220, Android 10): `cloud-build.ps1 emulator <ref> first_run_play phone "" playRelease`,
  run 51080766896, 13/13. Project lead accepted this as proof of the flow and layout.
- Not run on the Note 9 by an agent: the phone queue only allows taps on the debug app (guard change listed with QSHIM-a for the
  owner), and Android refused the first copy because the phone holds a record of `cc.joycreator.app` under another key (left alone).
- Fixed on the way (836afba47): a folder picked through Android's Documents shortcut (`home:`) was treated as an SD card.

**Hands-on steps (Note 9, about five minutes).** App file, on the PC only, never in the repo:
`C:\Temp\phone-queue\apk\dr3c-fresh-f8f03c507-debugsigned.apk`. It has its own app id (`cc.joycreator.app.fresh`), so your own
Joy Creator and its work are not touched. If the file is gone, rebuild `claude/happy-pike-fresh-appid2` (`playReleaseApk`) and sign it
with the PC's debug key.
1. Copy the file to the phone, open it, and install it.
2. Open the new Joy Creator and go through the two intro pages. It should not ask for any permission.
3. Tap Make my Joy Creator folder. If the phone asks which app to use, pick Files. Make a new folder called TEST fresh and allow it.
4. The card should say Phone storage and your folder's name. Tap Start creating: you should land in the lobby.
5. Close the app fully and open it again: it should go straight to the lobby.
6. Say what felt slow, confusing or ugly. Then uninstall that copy, and delete the TEST fresh folder.

## 2026-12-24 DR3-n: the folder screen counts once
- [x] The "Done." line under a chosen folder counted the projects just brought in, so a folder that already held one said "Done. 0 projects are in your folder." beside "1 project is kept here." `JoyFolderSetupActivity` now leaves the count to the line above it. Walk `lobfirst_folderdone`: old build fails (51561112953), new passes (51561112951).
