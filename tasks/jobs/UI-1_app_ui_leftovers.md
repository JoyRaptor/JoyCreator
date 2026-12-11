# UI-1: App UI leftovers from the two retired UI sessions

**Milestone:** M1 (feeds M2 and M3)  ·  **State:** 🔨 in progress since 11-10 (see the 11-13 session note below)  ·  **Owner:** open (Opus for whole-screen redesigns, Sonnet for restyles with these records)  ·  **Checked:** 2026-11-13 (header only; body checked 10-27 against the 10-17 and 10-20 handoffs, with the 11-10 and 11-13 sessions' notes added)

## Why it matters
The screens a user passes through between the lobby and the wings still look and feel like FadCam in
places. The lobby redesign (M2) needs every screen behind it to be finished first.

## Done when
- [ ] Every screen in the list below matches the design records, has before and after shots in
      `tasks/screens/`, and is verified on the Note 9.
- [ ] No user-visible "FadCam" or "FadRec" text is left outside the credits and licence.

## Where it stands
Done and verified 10-16 to 10-20: Library v2, Settings hub, Recently Deleted v2, New-project flow, the
Joybot switch (replaces AvatarToggleView), slanted chips, the Home recorder ("Bits"), Remote / Server Room,
Smart Detection, the new About, 36 renamed strings, lobby placeholders. Handoffs:
[10-17](../HANDOFF_STUDIO_UI_20261017.md), [10-20](../HANDOFF_STUDIO_UI_20261020.md).
**The design records are now in git** (landed 10-27; they were only on the main folder's disk before):
`tasks/design/UI-JoyCreator-grand-design.html`, `UI-Studio-final.html`, `UI-The-Marquee_lobby_and-first-run-intro.html`,
`UI-Five-front-doors-options.html`, `UI-The-swatch-room_pill.html`, `UI-The Art Order.html`.

## What is left
- [x] Restyle (11-14 closing note): Home sidebar, Records sidebar, fullscreen camera preview (theme, bars, zzz; the amber/green button tints are on/off state set in code, kept on purpose), Studio classic list (already on tokens). Remaining user-visible "FadCam" text in English is real folder paths (FREE-2) and the credits line.
- [ ] Still open here: Home recorder landscape (colour tokens only; structure is the old layout and has not been seen: needs the phone rotated, which is not allowed, so it wants an owner or tablet pass); the Menu switch with overlay permission revoked, the screen-recording watermark and the Beta/Pro update sheets (each needs a person at a system prompt or a settings change); a translated screen; wide-screen onboarding permissions page (TAB-1).
- [ ] Eyeball on the phone: the mode popup (looked teal on an old build), What's New, the Beta/Pro update sheets.
- [x] Legacy themes: FadCam Pro, Cloud Account and WebView screens no longer exist (S19 cut; the only WebView is a headless slide renderer); What's New was already on the Joy Creator theme; Onboarding moved to it 11-10 (theme, human slide colours, page dots). Not yet looked at on a phone.
- [x] Burned-in watermark: the FadCam/Rec logo pictures are replaced by the text "Joy Creator" in the video, photo and screen-recording drawers and the settings preview (11-10, compiled; no phone recording yet).
- [x] Part A text sweep (English, Remote headings, 12 translations brand-only) is on `joy-creator` since `5885d6499`; the
      recovered backup `8391bad07` was re-checked 11-04 and adds nothing (every line it adds is already in, or is cloud text S19 removed).
      11-10: the 20 keys that named FadRec/FadShot are now Screen/Photo or Joy Creator in all 12 languages (my own word choices; `fr` and `ps` still have English sentences from before; native review owed).
- [ ] Home recorder: landscape layout still old. (11-10: the Menu row's Joybot switch ON after relaunch is the saved "floating controls" setting restoring the overlay on purpose; fixed so it shows OFF when the overlay permission is gone.)
- [x] Remote: heading now "Access", server status caption sits beside the chip, toasts all in strings (checked in source 11-10; already done by the part A sweep).
- [ ] Retire `AvatarToggleView` and its eye-colour preference once the Joybot switch is proven everywhere.
- [ ] Owner calls (S9): About "View source" link, the "Camera" label, Remote ring colours, Smart Detection chip colours.
- [ ] Unused now (remove only with S10): `forensics_board_doodles.xml`, `forensics_doodle_pattern.png`,
      `forensics_empty_icon_bg.xml`, `fadcam_server_room_bg_rounded.webp`.

## Phone check 11-10 (Note 9, debug build of c588dd300, agent-run)
- **Watermark:** settings preview shows "Captured by Joy Creator - <time>"; a real back-camera recording showed the same line burned into the live view
  (`screens/ui1_after_camera_recording_watermark_20261110.png`, `ui1_after_watermark_preview_20261110.png`). Setting put back to No Watermark. Not checked: the saved video file itself, a photo, a screen recording.
- **Menu switch (Home recorder, Screen tab):** ON after relaunch with the overlay tab visible at the edge, which is the saved setting restoring the overlay
  (`ui1_after_home_recorder_menu_20261110.png`). The revoked-permission case (should show OFF) was not tried.
- **Found and fixed:** the Watermark preview's funny line showed garbled text (`watermark_preview_funny` was double-encoded); text fixed, not re-looked at on the phone.
- **Onboarding (second pass, new build):** reached through Setup, search "onboarding", the "Show the intro" switch, then a relaunch; all three pages are on the Joy Creator look
  (`ui1_after_onboarding_welcome / slide2 / slide3`). After "Let me in" the app opens straight to the lobby, so the switch is back off. Odd: the three checkbox lines on page 3 render in a serif face though the layout asks for the body font; cause not found.
- **Home sidebar restyled** (`ui1_before_home_sidebar` / `ui1_after_home_sidebar`): the orange gradient "Soon" badges are flat zinc pills with dim text; hard-coded #262626 dividers and stock grey subtitles use the Joy Creator line/ink tokens. Same token swap in the Records sidebar layout, the mini-app card and the mini-app sheet. The Records sidebar was **not looked at** on the phone: the Records tab showed the Home recorder with its pill highlighted (a Library-lane oddity, reported, not touched).
- **11-13 session:** fullscreen camera preview moved off the legacy theme (its teal status bar), dock/zzz colours on tokens; landscape Home layout colour tokens (blue-grey text, grey arrows; **structure still old and not seen**, rotating the phone is not allowed); Studio classic list looked at, already on tokens (the yellow dot is the intended "files outside the folder" marker). The serif checkbox lines are IBM Plex Sans, whose capital I has slab serifs: not a bug. Records sidebar seen via Library > Classic Records. Found: the bottom-bar Records pill, pressed while on the Home recorder, showed the Home recorder (reproduced twice, not a Library bug; owner of MainActivity navigation to look). **11-13 phone pass (Note 9, build of the same changes, agent-run):**
  - Watermark in the **saved video file** (ffmpeg frame of a 3 s camera clip) and in a **photo** both read "Captured by Joy Creator - 13/Nov/2026 ..." top-left, no logo
    (`ui1_after_saved_video_watermark_20261113.png`, `ui1_after_photo_watermark_20261113.png`). Style set back to No Watermark afterwards; the preview's "For Real? :(" line now draws `>_<` (garble fixed, `ui1_after_watermark_none_preview_20261113.png`).
  - **Fullscreen preview** seen: dark bars with grey strokes, no teal status bar (`ui1_after_fullscreen_preview_20261113.png`). Still coloured: the green Start and orange Zoom buttons (not touched).
  - **What's New** seen (Settings search "what"): fully Joy Creator look (`ui1_after_whats_new_20261113.png`).
  - **Not done:** screen-recording watermark (Android's screen-capture consent dialog needs a person to tap "Start now"; I cancelled it), revoked-overlay-permission Menu switch (needs a system permission change), a translated screen (needs a language change), the Beta/Pro update sheets, the mode popup, location in a recording (SHELL-13).
- **Remote** looked at: heading reads "ACCESS", server status beside the chip (`ui1_after_remote_access_heading_20261110.png`).
- **Not checked:** any translated screen, What's New, the revoked-permission case of the Menu switch.

## Tablet first run, 11-13 (Tab S8 Ultra, landscape, clean install; roadmap plans item 20)
Shots in `tasks/screens/tablet/`. Agent-run; I did not grant any system permission and did not tick the consent boxes, so the walk stops at the permissions page.
- **Page 1 (welcome):** layout is the phone layout stretched: the title, pitch lines and story hug the bottom-left, "Start creating" is one bar across the whole screen, the top two-thirds is only the glow. The pitch line under the title rotates between two phrases (`intro_line_record` "video recording, even with the screen off", `intro_line_editor` "a real editor"), so the FadCam-era "screen off" line is a rotating line, not a bug in one place; owner's call whether to keep it. The small pencil glyph at the far left is Samsung's floating S Pen shortcut, not the app. Fix made 11-13: on screens 600dp wide or more the words block is a centred 560dp column (`welcome_column_w`); phones unchanged. Compiled and installed on the tablet; **the after shot is owed**: the tablet dropped off Wi-Fi debugging before I could turn the intro back on and look. The lobby on the tablet (`ui1_tablet_lobby_20261113.png`) is stretched the same way (headline strip, buttons across the full width, empty lower third); that is the app-shell lane's screen. Status bar: the green bar the shell lane saw on the intro after Joybot's chat is probably the theme's missing `android:statusBarColor`; added s_surface to `Theme.FadCam.JoyCreator` (compiled, not looked at).
- **Page 2 (permissions):** the four rows stretch the full 2960 px width with the tick circle far right, the "Allow what's missing" bar the same; text is phone-size. Tapping or swiping on this page raised Android's permission prompts one after another (camera, then microphone, ...); I denied each, and the page then says "Please allow the three above to carry on" and does not move on. So a swipe from the empty area does not page forward until the permissions are given (page 3 not seen). Not fixed: needs a max-width column like page 1.
- **Page 3 (consent), folder step, What's New, lobby on the tablet:** not seen (they sit behind permissions and consent ticks, which need a person).
- Still to do for item 20 elsewhere: every wide screen needs a column or a two-pane layout; this card only covers onboarding.

**Tablet, 11-13 evening (build of origin/joy-creator at the time, installed on the Tab S8 Ultra):**
- The choose-a-folder step **now appears** after the 0c5a597dc fix (`ui1_tablet_folder_step_20261113.png`). It is a plain stock-grey screen (system font, flat #2D2D30 background rather than the Joy Creator black), with the heading, paragraph and two small buttons all stuck top-left and the rest of the 2960 px screen empty. Not themed like the rest of the app; the folder lane's screen (`JoyFolderSetupActivity`). Choosing a folder needs the system picker, so the walk stops there; the welcome column, status-bar fix, pages after the folder, What's New and the translated screen on the tablet are still not seen.
- A relaunch from the launcher once left the tablet on its home screen instead of the app (taps then landed on empty launcher space); a second launch worked.

**Tablet, 11-14 (main-line build on the Tab S8 Ultra, no install; folder step already done by the owner):**
- Lobby (`ui1_tablet_lobby2_20261114.png`): the hero is the last project's picture stretched across the whole 2960 px width, the four action buttons span the full width, the Library row sits in the top-left with the right 70% empty. Settings (`ui1_tablet_settings_20261114.png`): rows run edge to edge.
- What's New (`ui1_tablet_whats_new_20261114.png`): on the Joy Creator look, text hugging the left third, "Got it" a full-width bar. Fine to read; wants a centred column.
- Not seen: the welcome column / permissions pages (the intro is off on this install), the translated screen (needs a language change).

## Files and traps
- New screens follow the benchmark packages `ui/library`, `ui/settingshub`, `ui/trash`: thin fragment, bottom dock,
  small classes, tests, own strings file. Keep the legacy screen reachable ("Classic …") until the new one is proven.
- Launching with `am start -n com.fadcam.beta/com.fadcam.SplashActivity` can bring a JoyBrush drawing to the front: look before tapping.

## Checked against the code 2026-11-23 (Sonnet lane, no phone)
Phone-free pass over every open line above; nothing new was built because the rest is already done or needs a person:
- **Wide-screen onboarding / What's New / folder step:** already done by TAB-1: `OnboardingActivity` calls `ContentColumn.watch`, the permissions and human slides implement `ContentColumn.Page`, `WhatsNewActivity` calls `ContentColumn.keep`, `JoyFolderSetupActivity` centres a column (`COLUMN_MAX_DP`) on the Joy Creator ground. The 11-13/11-14 tablet notes describe the screens BEFORE that; a fresh tablet look is owed, not new code.
- **Retire `AvatarToggleView`:** the class is gone from the code (only a comment in `JoybotSwitch` names it). What remains is its eye-colour preference and the `toggle_*_cyan/violet` drawables, mapped in `HomeFragment` and `FullscreenPreviewActivity`. Retiring them is tied to the open owner call on `JoybotSwitch` (see [STYLE-1](STYLE-1_tickbox_and_palette.md)), so I left them.
- **Unused files:** `forensics_board_doodles`, `forensics_doodle_pattern`, `forensics_empty_icon_bg` have no references anywhere in `app/src/main`; `fadcam_server_room_bg_rounded.webp` is still used by `assets/web/css/style.css`, so it stays. The card says remove only with S10, so none were removed.
- **Still needing a person or the phone:** landscape Home structure (rotation not allowed), revoked-overlay Menu switch, screen-recording watermark, Beta/Pro update sheets, mode popup, a translated screen, and the S9 owner calls (About link, Camera label, ring colours, Smart Detection chip colours).

## 11-28 SHELL-08 on the cloud emulator (website lane; script `explore_shell08.sh`, run 46167072216)
- ✅ **The Capture room** (lobby tab, reached by its label after going Home) shows the dark-red camera panel, "Back camera / READY", Record and New, and the Library carousel, in the Joy Creator tokens. ✅ **Settings** (folder, Studio, Recording groups, search, tabs) on the tokens, with the chosen folder shown ("SD card / JoyCreatorTest"). Shots in `tasks/screens/emulator-20261127/`-style run folders `build/cloud/emulator-46167072216`.
- ⏳ **Not reached:** the fullscreen camera preview (the emulator has no real camera feed to open it from; needs the phone) and the classic Studio list (the script's "Classic Studio" tap found nothing under Setup: it needs the real entry point from the app, `ui/FaditorMiniFragment`). Row stays open for those two screens.

## 12-04 (Capture lane, no phone)
- Seven sentences written in code still said "Faditor" ("Edit in Faditor", three clipboard labels, the slide prompt people paste into an AI); renamed. The slide runtime's `Faditor.register` object keeps its name.
- Menu switch: revoking the overlay permission while the app is open now turns it off on return (before, only a rebuilt screen noticed).
- `tools/jvm-harness/run-app-names.sh` guards both (in the Studio suite). Phone check of the revoked case still owed.

## 12-09 (Note 9 agent pass, landed)
- Fullscreen preview: Joybot asleep in place of the mascot; a hold now wakes the camera even when the preview is zoomed in (it was ignored at 1.2x with nothing to pan, `zoomHoldsPan()`), shots `screens/free1-20261208/n9_after_fullscreen_*`. POINTS UI1-b closed.
- 12-09 evening (Tab S8, build 227a0c7a6): **UI1-e fixed and PASS**: 'When to record' strings now exist in all 12 languages (Immer / Bei Bewegung / Bei Ton), Settings' mode chip reads "Alle" (the layout had a hard-coded "All"); **storage card PASS** in landscape (free space and total on their own lines); **mode popup PASS** (All / Joy Creator / Screen, cyan tick); watermark preview in German PASS (FREE-2). Shots `tab_g*.png`. Found: the chips row is still cut off in landscape ("On m"), German cuts the start button's text at its front and breaks the screen title mid-word (UI1-c); Watermark's "5,0 seconds" stays English and the language sheet stays open in the old language after a pick (UI1-f). Still owed: update sheets on a phone.
- 12-09 night (Tab S8, builds 23671ed2b / a0d04fb4a): **UI1-f PASS**: Watermark interval reads "5 Sekunden", the picker is fully German ("1 Sekunde (Minimum)", "5 Sekunden (Standard)", "1 Stunde"); after a language pick there is no stale sheet and the app comes back to Appearance in the new language (`ui1f_4..9`). Found: Appearance "Joy Creator theme", "Lobby pictures" / "Sharp", "Tab lock off", the Security screen and Tab Lock sheet stay English, the Watermark preview date is English-format (UI1-g); a grey dim lingers after app-lock dialogs close (UI1-h). Still owed: update sheets on a phone (UI1-a), landscape Capture (UI1-c).
- 12-09 later: **revoked-overlay switch PASS** on the Tab S8 (Menu on with permission allowed, permission denied, back in: switch OFF; `tab_overlay_*`); **German PASS** from the Note 9 queue (labels translated, nothing clipped; restored to English; `n9_german_*`). Found: the mode chips (Always / On motion / On sound) and Settings' "All" chip stay English (POINTS UI1-e). Still owed: update sheets and mode popup on a phone (UI1-a, 1 point).
- (history) Still owed on a phone: revoked-overlay switch, translated screen (UI1-a). **Queued 12-09** in the overnight phone queue as `C:\Temp\phone-queue\pending\10-free1ui1-overlay-and-german.ps1` (restores the overlay app-op and English). Next session: read `C:\Temp\phone-queueesults-free1ui1-overlay-and-germanesult.txt` + shots; on PASS/good LOOKs close UI1-a in POINTS (-2) and tick here.

## 12-08 (FREE-1 / UI-1 session, cloud emulator; Note 9 not reachable)
- **Mode popup:** in code it is already the house look (s_panel card, solid cyan disc with the check knocked out); it lives only on the classic Settings tab, which nothing ordinary opens now (the widget's Shortcuts link was its last door, re-pointed to the Settings hub). Not looked at on a phone.
- **Update sheets:** rebuilt clean 12-05 (`cc/joycreator/updates`), both prompts seen on the cloud emulators then (FREE-1 card). Nothing left here but a phone look.
- **Revoked-overlay Menu switch:** emulator run with the permission taken away shows the switch off (`screens/free1-20261208/`), but it was never on in that run, so it proves nothing new; still owed on a phone (turn it on, revoke, come back).
- **Translated screen:** the emulator script could not reach Appearance > Language (the hub did not scroll in the run); still owed.
- **Fullscreen preview:** FadCam's mascot there is replaced by Joybot (FREE-1, `CameraJoybot`); the green Start and orange Zoom tints are on/off state and stay. Not seen on a phone (needs the real camera).
- **Retired:** the avatar eye-colour preference's row and the "Header logo" row (they only dressed FadCam's mascot).
- 12-10 (61dd34047, UI1-g): the Tab Lock PIN/password/fingerprint dialogs are drawn by the bundled lock library (`app/libs/AppLockLibrary`), whose strings existed only in English: the app now overrides all 42 in 12 languages (`values-*/strings_applock.xml`; Sonnet-translated, Pashto and Estonian least certain). The Security screen's own strings all had German already, so whatever stayed English there on the tablet was these dialogs. Settings' Appearance line now uses the picker's translated theme name (`AppearanceSettingsFragment.themeLabel`). Not yet seen on a device.

## 12-11 UI1-g closed
- Tab S8 queue 316 r10/r11 in German: Security title, all three rows, Tab Lock sheet German. The PIN dialog was English
  again because 30de79424 deleted the app-side `strings_applock.xml` copies (check_strings saw keys English lacked in
  app/src/main/res). The lock library reads them, so they now live beside its own English file in
  `app/libs/AppLockLibrary/src/main/res/values-*/strings.xml` (passes the UI gate); r11 shows "PIN festlegen".
  Do not move them back to app/src/main/res.

## 12-11 UI1-a closed
- Tab S8 queue 363 (build 3576c1b2f): What's New and both update prompts seen and closed on a real phone. What's New is not
  exported, so phone checks reach it through the debug room door: `am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity
  -e room whatsnew [--es preview_update stable|beta]`. Appearance opens with `--es open_overlay appearance` on MainActivity.
