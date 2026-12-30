# FREE-1: Every FadCam-derived part: rebuild, replace or cut

**Milestone:** M3  ·  **State:** 🟡 inventory done 10-28 → [`audits/fadcam_inventory_20261028.md`](../audits/fadcam_inventory_20261028.md); first clean rebuild landed 12-05 (d02bf8502; Note 9 look owed); S19/S20 answered  ·  **Owner:** lead  ·  **Checked:** 2026-12-09

## 12-06 evening: Note 9 check (owed-checks session)

- ✅ Classic doors landed on `joy-creator`. Note 9: Capture bar Records → Library on Recordings, Studio → Library on Projects, Settings › Storage Location › Recently deleted → Recently deleted; leaving the editor also lands in the Library. Library options › Classic Records not re-tried on the phone (the cloud run opened Classic Studio list).

## 2026-12-08: Joybot replaces FadCam's camera mascot; classic doors audited; Library sheet re-checked (branch `claude/serene-mclaren-9c12d2`, NOT landed)

- **Owner, 12-08:** "replace all of the FadCam mascots with our own" (FadCam's mascot slept on the camera preview and woke the camera; Joybot has his own sleep and wake).
- **Built:** `ui/lobby/CameraJoybot` (one small class). On the Capture screen (Camera and Screen tabs, both `HomeFragment`) and the fullscreen preview, the resting preview area now holds the real animated Joybot, asleep (his own sleeping act). A hold still wakes the camera, as before: Joybot wakes with a start ("oopsies!"), the screen waits 850 ms (was 480) so you see it, then the picture irises open; closing the camera, he nods off again. A tap on him (Capture screen only) is his own, as in the lobby: asleep, he wakes with a start. The fullscreen preview reads holds and taps over its whole area itself, so there he lets touches through. FadCam's grey ball, its eye overlay, the "zZZ" letters, the moon and the sun are hidden (their views stay in the layout until S10).
- **Also retired with the mascot:** Appearance's "Eye colour" and "Header logo" rows (both only dressed the mascot; a saved "Avatar" header now shows the Joy Creator banner). The home-screen widget's Shortcuts link opened the classic FadCam Settings tab underneath; it now opens the Settings hub.
- **Classic doors audit (code):** every `switchFragment` to tab 1 or 3 goes through `ClassicTabs.replaced`; the only ways to the old screens are the Library's "Classic Records" / "Classic Studio list" rows and Recently deleted's "Classic trash" (owner ruling f), and the hub's "Classic Settings" row. `ViewPagerAdapter` (would build the old tabs) has no caller. Leftover `import TrashFragment` lines in `LibraryFragment`, `LobbyFragment`, `SettingsDestinations` are unused imports, not doors. The classic screens themselves are not restyled (they are the compare-with-old copy, still FadCam-looking, see shots).
- **Proof:** cloud emulator, script `free1_screens` on the same app before (run 48109408734) and after (run 48109408098). After: Joybot asleep, a tap startles him (log `tapped awake`, `opened oops`), a hold wakes him then the camera opens, a second hold closes it and he falls asleep. Library item sheet on a recording lists Open, Save to gallery, Open in Studio, Details, Share, Move to Trash; **Save to gallery passed on both builds** ("1 item(s) saved to gallery"). Not reached by the script: Open in Studio after the save (the sheet did not reopen), Appearance (the hub did not scroll), the German screen. One crash in the run is emulator-only (FFmpegKit has no x86 library, classic Studio list's source sheet). Shots: `screens/free1-20261208/`.
- **Not done:** Note 9 check (the phone was not on adb at 12:15; nobody held it). The clipping fix (`a79c37a60`, Joybot was cut off at his box edge) is after the emulator run. APK `build/cloud/joycreator-defaultDebug-a79c37a60`.
- **S10 list refreshed (nothing deleted):** classes with no caller: `WidgetsBottomSheetFragment`, `VideoPlayerSettingsBottomSheetFragment`, `ViewPagerAdapter`, `AdvancedSettingsFragment`, `BehaviorSettingsFragment` (named only in a comment), `MiniAppInfoBottomSheetFragment`, `RecordsOptionsBottomSheet`, `AppIconGridBottomSheet` (its layout is shared), `StreamOrientationBottomSheet`. Of the 10-27 list, `WebViewActivity` is already gone and `LocationPrivacySettingsFragment` now has a Settings row (keep). Unused drawables: `forensics_board_doodles`, `forensics_doodle_pattern`, `forensics_empty_icon_bg` (`fadcam_server_room_bg_rounded` is still used by the web page CSS). New for S10 once the owner has seen Joybot there: the mascot art (`toggle_*` drawables, `ic_sleep_ambiance`, `ic_wake_sun`) and the dead mascot code in `HomeFragment` / `FullscreenPreviewActivity`.

## What is left, block by block (12-24)
`python tools/fadcam_share.py` counts it (FREE-1's own way since 10-28: lines of ours that git still finds in the fork's last commit). Today
123,393 of 703,794 lines, 17.5% on 12-25 (10-28: 160,576 of 436,804). `--files "Camera Home"` names the files of a block.

| Block | FadCam lines | Row | What ends it |
|---|---|---|---|
| Players and classic screens | 24,162 | FR1-classic | the file jobs under them move over; the screens go after the owner's yes |
| The rest | 15,609 | FR1-tools, -bits; CAP-OVL | one row each since 12-25 (POINTS); the settings store, the film index, the stamp, the clock and the one-tap doors are ours; 1,240 lines are the hover button's old parts and wait for the Fan |
| Recording engine | 19,312 | FR1-engine | rebuilt part by part behind the take tests, the old one selectable until ours has run on real phones |
| Camera Home | 20,078 | FR1-home | nothing in Capture leans on it any more; it goes after the owner's yes |
| Screen drawing | 14,408 | FLD-f | step 1 landed 12-25 (its drawings open in JoyBrush); step 2 planned, waits for its go-ahead |
| Old settings pages | 12,656 | FR1-pages | films and space (the owner's pick), then the kept "old pages" go after the owner's yes |
| Detection | 7,558 | FR1-detect | the settings pages, then the finder, its list and gallery |
| Studio | 6,913 | FR1-studio | bits of the fork's first editor |
| Watch | 2,309 | FR1-watch | the watch app |
| Remote | 388 | FR1-bits | leftovers of the old server |

Nothing classic is taken out before the owner says so.

## Why it matters
The owner wants Joy Creator completely and legally free of FadCam: take the ideas, not the code, and
rebuild every feature he values with full parity so the tie can be cut. FadCam is licensed under the
**GPL version 3** (the repo's `LICENSE`). While any FadCam-derived code remains, Joy Creator stays a GPL
fork and must keep that licence. Cutting the tie means every FadCam-derived file is gone or rebuilt
clean. **This is not legal advice:** before relying on it (for example to change the licence), the owner should ask a lawyer.

## Done when
- [ ] `tasks/audits/fadcam_inventory_<yyyymmdd>.md` lists every package, screen, service and resource that came from
      FadCam, each with a verdict: keep-for-now, rebuild clean, replace with existing Joy Creator code, or cut.
- [x] Each "rebuild" and "replace" verdict has a job card (12-09): [REB-CAM](REB-CAM_camera_recorder_rebuild.md), [REB-REC](REB-REC_records_and_player_rebuild.md), [REB-REMOTE](REB-REMOTE_remote_rebuild_smaller.md), [REB-TRASH](REB-TRASH_classic_trash_rewrite.md). Owner-call blocks (annotation, Smart Detection, dual camera, Wear, S10) get cards once he decides.
- [ ] The owner has seen the list and the plan.

## What we already know
- FadCam-era packages and screens include recording (camera, dual camera, FadRec screen recording), Remote
  streaming, cloud upload, Smart Detection / forensics, motion detection, the clock widget, MiniApps, the
  watermark, 30 disguise icons, the "verify you are a human" screen, Records (old version), Home, onboarding,
  What's New, FadCam Pro, and `AvatarToggleView` (to be replaced by the Joybot switch).
- Joy Creator's own code is large and separate: Studio (`ui/faditor/**`, despite the old name), studiokit,
  JoyBrush (`cc.joycreator.joybrush`), VisLab, Joybot, the Joy Creator folder, Library v2, Settings hub, Trash v2.
- 11 FadCam classes have no caller at all and 4 drawables are unused: [legacy_screens_audit.md](../audits/legacy_screens_audit.md)
  and [UI-1](UI-1_app_ui_leftovers.md) (removal needs S10).
- Package names are still `com.fadcam.*` and the app ID `com.fadcam.beta`: [FREE-2](FREE-2_names_and_ids.md).
- Joy Creator-only features to keep and promote (STATE §1): the webcam overlay while screen recording, auto-hiding recorder controls.

## What is left
- [ ] The inventory (read-only): walk `app/src/main/java/com/fadcam/**` and resources; mark what is FadCam origin
      (`git log --diff-filter=A --format=%ad -- <file>` on the oldest commits shows what arrived with the fork).
- [ ] Verdicts with the lead; the owner reviews.
- [ ] Rebuild the most user-visible parts first (they also serve [DOOR-2](DOOR-2_lobby_landing.md)): Records → Library v2 (mostly done), Home recorder, onboarding.

- No-loss map 2026-11-04 (what the owner would lose if each old screen went): [audits/fadcam_no_loss_map_20261104.md](../audits/fadcam_no_loss_map_20261104.md)

## 2026-11-04: first gap from the no-loss map closed

"Embed GPS location in the video file" had no door (its screen `LocationPrivacySettingsFragment` was opened by nothing). Settings hub now has a "Location in video files" row under Recording that opens it (361ae97a3). Agent-checked on the Note 9: the row shows and opens "Location & Privacy > Embed Location Metadata (Disabled)". Not checked: switching it on and a real recording carrying the location. Its glyph is the Watermark one; pick a location glyph when the next hub pass runs. Remaining gaps: see [the map](../audits/fadcam_no_loss_map_20261104.md).

- No-loss gap 3 (2026-11-04): Library item sheet now has "Save to gallery" and "Open in Studio" (shared helper `ui/RecordsMediaActions`, also used by classic Records). Not compiled, not tried on the phone. Still open: multi-select/batch, recording sub-filter, details sheet.

## 2026-11-04: Library item sheet actions, agent phone check (Note 9)

The build with `ad0665199` compiles (Gradle) and installed in place. On a video export (VL Review full) the Library item sheet lists Open, Save to gallery, Open in Studio, Share, Move to Trash, each with an icon. Open in Studio opened the Studio editor on a new project ("Untitled 2") with the export as a 30 s clip and its audio bars; Undo count 0. Not checked: Save to gallery (a copy lands in Downloads/FadCam, not run), a photo item, a missing-file item. Side effect: one extra sandbox project "Untitled 2" on the Note 9. Still open from the map: multi-select and batch, the Camera/Screen/Stream/Dual sub-filter, the details sheet.

- No-loss gaps 4 and 5 (2026-11-04): Library item sheet has a Details row for videos (opens the classic VideoInfoBottomSheet via LibraryActions.showDetails); Recordings chip shows a second chip row All/Camera/Screen/Stream/Dual with counts (LibrarySourceChips, LibraryCapture, filter narrowing). Not compiled, not tried on the phone. Still open: multi-select and batch bar (gap 2).

## 2026-11-04 (later): Tips row and Library sub-filter, agent check (Note 9)

- Settings hub "Tips" row (About and help) finds itself in Settings search and opens the tips carousel (11 tips). Pushed ec57b6f8d. Closes no-loss gap 7.
- Library Recordings kind now shows a second chip row All / Camera / Screen / Stream / Dual with counts. On the Note 9: All 5 = Camera 1 + Screen 3 + Stream 1, Dual 0 greyed; tapping Screen shows 3 items. Closes gap 4 (the sheet's "Details" row, gap 5, built in the same commit, is not yet tried). Multi-select and batch (gap 2) not started.
- The tips themselves are FadCam-era camera tips ("Long press preview to disable it"); rewrite them for Joy Creator when the tips are next touched.

- No-loss gap 2 (2026-11-04): Library multi-select. Header "Choose several" button switches choosing on; long-press keeps opening the item sheet until then, then it toggles. Cards show a solid-cyan check disc; a batch bar replaces the dock with count, Save to gallery, Open in Studio (one video only) and Trash (two taps). Reuses TrashSelection, RecordsMediaActions and the Library trash path (new LibraryActions.trashAll and saveAllToGallery). Library trash has no undo (Restore in the Trash screen is the way back), so none was invented. Not compiled (typecheck.sh cannot run here: no R.jar or media3), not tried on the phone. Not built: the old Records deletion ETA dock and background batch service.

## 2026-11-10: phone checks owed, not run

Note 9, build of 11-10, agent-run on throwaway items: the item sheet on an export lists Open, Save to gallery, Open in Studio, Details, Share, Move to Trash. **Save to gallery PASS** (Untitled.mp4, 1.1 MB, landed in Download/FadCam). **Details PASS** (name, size, path, duration, 1280x720, 30 fps, H.264, bitrate, location). **Batch Save to gallery PASS** on two chosen exports: the one with a file copied; the other export has no file on the phone (a stale Library entry) and was skipped, and the toast said "Saving 1 video" without saying one was left out (minor). Not run: batch Trash (would touch real items) and batch Open in Studio. Also 11-10: Library search now finds a project by its stored name ("Untitled"); JVM-tested and compiled, not seen on the phone.

## 2026-11-04 (4:25 am): Library multi-select, agent check (Note 9)

Build of `753751c96` + naming `14fdbf502` compiles (Gradle) and installs in place. The Library header has a "Choose several" button; in selection mode each card shows a ring, chosen cards a solid-cyan disc with the check punched out and a dimmed picture; the bottom bar shows "2 chosen", a save button and a red Trash pill; the header button turns into a cyan close. Closing selection returns to normal. Not run: Save to gallery on a batch, the two-tap Trash, Open in Studio from the bar, the list layout. Closes gap 2 pending those. Compatibility: an older project ("VL Review full", a visualizer lane over a clip) opens and draws normally on the build that has the new per-item `name` field (BOT-4); renaming itself is not tried on the phone. Phone 27.5 C.

- Settings no-loss recheck (2026-11-04): gap 6 was a stale comment, not a loss. The hub NOTIFICATIONS row opens NotificationSettingsFragment, which already has the preset picker (5 presets), the custom title/text editor, the live preview and the hide-stop-button switch; all four keys (notification_preset, custom_notification_title, custom_notification_text, hide_notification_stop_button) reachable. Advanced: only two rows (Motion Lab, Digital forensics), both hub rows (MOTION_LAB, SMART_DETECTION). Watch settings: three rows (Video, Audio, Security), all hub rows; the watch screen itself is only reached from WatchMainActivity. Behavior: show_onboarding and auto_update_check_enabled reached by hub rows SHOW_INTRO and UPDATE_CHECK. Only comments corrected. Not compiled.

## 2026-11-23: inventory refreshed (build queue job 15)
Addendum at the end of [fadcam_inventory_20261028.md](../audits/fadcam_inventory_20261028.md): app module 483k lines, 31.6% still the fork's (was 36.8%); every recorder, Records, player, Remote, forensics and motion area still 90-100% FadCam's own lines; Studio 3%. The developer's cloud URLs are gone; FadCam Pro and Ko-fi leftovers mostly gone. Verdicts unchanged. Owner has not seen the plan.

## 2026-12-05: first clean rebuild (What's New and the update prompt), and cuts

- **Rebuilt clean:** the What's New page, the update prompt (release and beta), the update check and the release-notes reader are now `cc/joycreator/updates/` (26 small classes). Method: a [behaviour-only spec](../specs/FREE1_updates_cleanroom_spec.md) written from the old screens, built by a session that never opened the old files. The old Java, three layouts, the rocket animation, eight drawables and twelve strings (13 languages) are deleted. Entry points unchanged: after an update, Settings hub "What's new", Capture side menu, About "Check for updates", the automatic check on the Capture screen.
- **Changed on purpose:** no five-second wait before "Got it"; plain native text, no web view; a plain heading instead of the four joke paragraphs, no rain or rocket; a check that cannot reach GitHub now says it failed (it used to say "up to date"); the second "Pro" feed (the same address) is gone. Kept: the Play build never checks or fetches; the "Show intro" and automatic-check settings are read as before; no stored data changes.
- **Cut:** eight FadCam pictures and animations nothing loaded (store badges, a FadCam Remote demo picture, six animation files).
- **Proof:** `run-updates.sh` failed first (13 of 43) then passed 73/73; all Studio suites 150/150 in the cloud; `updates_screens` on the phone and tablet emulators: page, scroll, both prompts, close buttons, "Got it" as only screen and over the running app, no crash. Not seen: a real newer release (none is published), "Visit GitHub" opening a browser.
- **Landed** on `joy-creator` at `d02bf8502` after a rebase over 12-05 main: studio suites 153/153 and the phone emulator script re-run on that merge (no crash, same screens). **Note 9 check not done**: the phone was in use by other sessions all evening; APK `build\cloud\joycreator-defaultDebug-d02bf8502`. Check: Settings hub "What's new", About "Check for updates".
- **Share:** same method as 10-28 (it reproduces 436,804 / 160,576 at `d28d73ba3`): before 152,236 of 549,989 app lines (27.7%), after 150,815 (27.4%); on the landed merge 150,781 of 552,420 (27.3%). The fall from 31.6% (11-23) is mostly new Joy Creator code.

### Still FadCam's, and why this pass did not take it (lines still the fork's, 12-05, rounded)

| Block | Lines | What it needs first |
|---|---|---|
| Camera recorder (Home screen, recording service, GL pipeline) | 26,000 | Its own jobs and a recording-safety test on phones; the screen first, the engine last |
| Screen-recording annotation and its screens | 19,000 | Owner: replace with a small JoyBrush drawing layer, or cut |
| Classic Records and players | 15,000 | Library parity proof, then a rebuilt index and player |
| Smart Detection and motion | 9,500 | Owner: keep or cut |
| Remote | 6,500 | Rebuild smaller (kept for launch by the 10-28 ruling) |
| Classic Trash | 3,500 | Parity check of Recently deleted, then re-point the hidden doors; `TrashManager` holds the user's deleted recordings, so its rewrite needs its own careful job |
| Dual camera | 3,000 | Kept: the owner had two files built on it; Capture films with it since 12-23 |
| Wear watch | 2,400 | Owner: cut for launch? |
| Classes nothing calls | about 4,500 | S10 (owner's yes) |

## 2026-12-06: classic doors re-pointed (branch `claude/free1-classic-doors-20261206`, NOT landed): resume note

- **Built (75e871beb):** the ordinary ways in no longer open the classic FadCam screens. The Capture screen's bottom bar (Records, Studio), a swipe across the tabs, the recording-saved notification, the Records shortcut and the Capture stats card now open the Library on Recordings or Projects. The classic Studio list's "view in Recordings" opens Exports. Storage settings' "Recently deleted" row now opens Recently deleted (it used to open the classic Trash). The Library's "Classic Records" and "Classic Studio list" rows still reach the old screens (`MainActivity.openClassicTab`), and so does Recently deleted's "Classic trash" (owner ruling f). The classic Records is no longer built hidden at every start. Code: new `ui/ClassicTabs` (pure), `MainActivity` (bar listener, `switchFragment`, `openRecordsTab`, `openClassicTab`), `LibraryFragment.leaveFor`, `StorageSettingsFragment`.
- **Proof so far:** `run-classictabs.sh` passes 14/14, and 2 fail without the classic-door check. Cloud emulator run 47709119801 (script `classic_doors`): the APK compiles, nothing crashed, and the log shows "classic tab 1 replaced by the Library" for the notification and shortcut doors. "Classic Studio list" from the Library's options opened the classic list, so that door works. **Not settled:** the screen dumps after the bar taps, the notification, the shortcut and the Storage row show the screen underneath (Capture or the lobby), not the Library. Either the overlay is missing from uiautomator dumps or the Library did not show. The screenshots could not be downloaded from the cloud session (artifact host blocked), so look at `build\cloud\emulator-47709119801\phone\` on the PC first. The bar taps on Records/Studio logged no "replaced" line, because the bar listener opens the Library itself and never calls `switchFragment`.
- **Left:** (1) read those screenshots; if the Library is missing, fix it and re-run `classic_doors`. (2) Note 9 check: Capture bar Records and Studio, Settings > Where recordings are saved > Recently deleted, and Library options > Classic Records. (3) Land it on joy-creator, add a STATE row, update the roadmap row. Still open from before: restyling the classic screens themselves is not planned. They stay reachable only behind the "Classic" rows until S10.

### 12-09: Note 9 pass and landing
- Landed on joy-creator after a Note 9 agent pass on 8d5d86fbd (shots `screens/free1-20261208/n9_*`): Joybot asleep on the Capture preview, a tap wakes him ("oops"), a hold opens the camera and closing it puts him back to sleep; fullscreen preview Joybot asleep and hold-to-wake (also when zoomed in, fixed this pass); Appearance shows only Theme / Language / App icon; Library sheet Save to gallery (copy lands in Download/Joy Creator) and Open in Studio (opens a 16.6 s project) pass.
- [x] FR1-a Library sheet checks. [x] FR1-c replaced by Library / Recently deleted; the classic copies stay behind the Classic rows (owner call FR1-h: restyle or retire).
- Left: owner look at the camera Joybot; S10 removals list (below); a job card per rebuild/replace verdict.

### Resume note (12-08, usage limit; superseded by 12-09)
- Branch `claude/serene-mclaren-9c12d2` is pushed and NOT landed: the Note 9 was never on adb (no USB; Wi-Fi reconnect found nothing), and the brief says phone pass before landing.
- Clip fix confirmed on emulator run 48117181080 (Joybot whole, "oopsies!" over his head); after shots replaced. Its one crash is FFmpegKit with no x86 library (emulator only).
- Next: claim the phone (`tools/phone.ps1 claim`), install `build/cloud/joycreator-defaultDebug-a79c37a60` arm64 APK, check Capture Joybot (asleep, tap, hold opens camera), fullscreen preview, Appearance rows gone, Library Save to gallery + Open in Studio; release; then land on joy-creator.
- 12-08 16:42: Note 9 pass started on 8d3a91624 (branch merged with joy-creator). Passed: Joybot asleep on the Capture preview (`n9_after_capture_joybot_asleep*.png`). Stopped: an owner-account sign-in prompt came up on the phone; workers keep off it until the orchestrator says clear. Left: tap, hold opens camera, fullscreen preview, Appearance rows, Library sheet Save to gallery + Open in Studio; then land.

## 12-10 S10 removal (FR1-e) done
Removed `VideoPlayerSettingsBottomSheetFragment`, `ViewPagerAdapter`, `AdvancedSettingsFragment`, `BehaviorSettingsFragment`, `MiniAppInfoBottomSheetFragment`, `RecordsOptionsBottomSheet`, `AppIconGridBottomSheet`, `StreamOrientationBottomSheet` and the drawables `forensics_board_doodles`, `forensics_doodle_pattern`, `forensics_empty_icon_bg` (`WidgetsBottomSheetFragment` was already gone). `AppIconChoicesTest` now checks only the shortcut picker. Proof: debug build and Studio suite 333/0 on GitHub, `tools/check_dead_fadcam.py` (in `check_ui_gate.py`; failed first on the old tree, and on a planted reference). Still open from S10: the mascot art (`toggle_*`, `ic_sleep_ambiance`, `ic_wake_sun`) and the dead mascot code in `HomeFragment` / `FullscreenPreviewActivity`, once the owner has seen Joybot there. Layouts only those classes used are left in place (unused resources, harmless).

## 12-11 FR1-l closed
- The App icon picker seen on the Tab S8 (queue 363): Legacy (Joy Creator art), Notes, Calculator, Clock, Weather, black;
  no FadCam icon or name. Still worth a look later: the black icon has no name under it (empty label in
  `AppearanceSettingsFragment`).

## 12-22: the bar for every replacement

- **Owner, 12-22:** "Make sure when you're replacing these fad cam things to take a look at how stylish, sexy, and gorgeous our new app is,
  and make sure to do it at least that good."
- So a replacement lands only when all of these are true: it does everything FadCam's did, in as many touches or fewer; it loses no recording;
  and it looks at least as good as the best rooms of Joy Creator, judged by eye with FadCam's, ours and one of those rooms side by side.
  Look at current pictures of those rooms first, and build from their own parts.
- The hover widget has its own promise: [HOVER_WIDGET_CONTRACT.md](../HOVER_WIDGET_CONTRACT.md).
- Its new look (12-22): three working designs, Rail, Fan and Card, wait for the owner's pick: https://claude.ai/artifact/MCqF1MuZ1A3FQ42erJqPsz (source `tasks/design/hover-widget/index.html`). Nine everyday jobs take 26 touches today, 19 in the rail and the card, 10 in the fan. No code until he picks; then it is built beside today's with a switch.

## 12-23 Scoreboard: Remote (landed 67d6c6470)
Touches for the main jobs, old against new. The full table, what the old one did well, and what was cut and why, are on
the [REB-REMOTE card](REB-REMOTE_remote_rebuild_smaller.md).

| Screen | Job | Old | New |
|---|---|---|---|
| Remote card | Turn on, read the address and the code | 1 tap and a scroll | 1 tap |
| Remote card | See who is watching | 1 tap, strangers counted too | 0, a line on the card |
| Remote notice | Turn it off from another app | open the app, find Remote, tap | 1 tap in the notice |
| Browser page | Start filming | 2 | 1 |
| Browser page | Change camera | 3 | 1 |
| Several phones | Film on two phones at once | not possible | let it join, tick, record |

**Cut:** focus, exposure and mirror in the browser (owner's picks, 12-10), "watch only", the auto-lock timer, the alarm's sounds.

## 12-23 Hover widget: the owner's picks (built 12-23)
Owner: "I really like the interface. I think you did an excellent job. The organization, I do think it is actually better. And easier and more accessible."
**Exact:** Hover widget: Fan. Tab: Glass sliver. Panel: Doodled glass. Joybot: He sits on it. (page https://claude.ai/artifact/MCqF1MuZ1A3FQ42erJqPsz)

- [x] 1. Record button while recording: a red, happy Joybot in the black circle, pulsing. No red square.
- [x] 2. Quiet tab: the slant in black with only a caret, in the magenta gradient. Recording: the caret pulses red. Paused: full yellow, pulsing.
- [x] 3. Paused, everywhere: the Joybot in the record button goes from pulsing red to blinking yellow. "It's very important that people understand what mode they're on."
- [x] 4. Joybot peeking as the tab is an option in settings. Off: magenta gradient with Joybot knocked out. Recording: a red pulsing Joybot on a black tab. Paused: Joybot blinking yellow.
- [x] 5. The tab's corners are fully rounded, so it hugs the record button's edge.
- [x] 6. "Nearly black" becomes real black with Studio's film graffiti texture (Studio's own, reused).
- [x] 7. Opening by tapping the edge is a settings option (edge swipes fight with some Samsung phones).
- [x] Red and yellow also differ in movement: a slow pulse for recording, a distinct blink for paused (colour-blind people). Look at what the film itself catches of the tab and Joybot.
- [x] The lobby's switch wears the widget's own mark, the same as the tab's: a tapping finger does not say "screen recorder" (project lead, 12-23). Reuse an icon we already have. Same mark on the Quick Settings tile and the Capture room's Overlay pill.
- [x] No "Annotation Disabled - Use phone normally" message when the widget is switched on (seen 12-23): it reads as a fault.
- [x] One touch back to the app after drawing, as on the page: the X stops drawing and the panel leaves.
- [x] All 104 contract lines pass on the new one; the old widget stays selectable until the owner has used the new one on their phone.

**Built and landed 12-23**, emulator only. Pictures: `tasks/screens/hover-fan-20261223/`. How three points were read:
- 7: a tap on the tab always opens the fan. "Slide out of the tab to pick" is the choice that can be switched off, for phones where edge swipes fight.
- The film catches the small tab and what you draw. The open fan holds the take (setting G1), so it is not in the film.
- Left: the owner's own use, a real take on a real phone, and the small bar, which still looks classic.

### Scoreboard: the floating recorder
Touches from the closed tab, the app in front.

| Job | Classic | Fan |
|---|---|---|
| Record | 2 | 1 (slide) or 2 |
| Pause, stop | 2 | 1 or 2 |
| Start drawing | 3 (open, switch on, close) | 1 or 2 |
| Change colour | 3 or more (open, unfold the tools, colour, close) | 1 or 2 |
| Stop drawing, back to the app | 3 (open, switch off, close) | 1 or 2 |
| Layers, pages, boards, clear | 3 (open, unfold, tap) | 3 (open, More, tap) |

## 12-23 "Start recording?" asked every time
Owner: "that blasted screen recording warning showing up every time... It should be that it asks for permission once."
- **Our fault, Android 13 and older:** the recorder ended its own capture after a take, heard that as the person's withdrawal and threw the yes away. Mended (landed 12-23).
- **Android 14 and newer:** one yes per capture. "Stay ready to record" (setting, off as it comes) keeps one capture resting between takes. Test: `AskOnceTest`.

## 12-23 Full-screen camera (FR1-f)
Not a second screen: Capture's own picture grows to the edges and its record row moves onto it, so a take, the teleprompter and sleeping
Joybot carry on. It wears the Capture look the owner already picked. Code: `ui/capture/CaptureFull.java`. FadCam's view
(`FullscreenPreviewActivity`) stays with the Classic Capture screen.
Pictures: `tasks/screens/capture-full-20261223/` (old, new and the room side by side).

**FadCam's does well:** hold to hide the picture, change camera during a take, focus lock, light lock, front mirror. All kept.
**Clumsy:** no Stop at all, sheets for focus, light and zoom, two Backs to leave, a heavy dock over the picture, and a zoom that also enlarged
the picture on the screen, so it showed less than was filmed.

### Scoreboard: full-screen camera
Touches, the buttons showing.

| Job | FadCam | Ours |
|---|---|---|
| Start, pause, go on | 1 | 1 |
| Stop | 2 or 3 (leave, then stop) | 1 |
| Photo, torch, other camera | 1 | 1 |
| Pick a lens | not there | 1 |
| Hold focus | 2 (sheet) | 1 |
| Hold light | 3 (sheet, switch) | 1 |
| Brighter or darker | 2 or more (sheet, slider) | 1 slide |
| Zoom | pinch, or 2 (sheet, slider) | pinch |
| Zoom or light back to normal | 1 or 2 | 1 |
| Tap to focus on or off, mirror | 1 | 1 |
| Hide or show the picture | hold | hold, or 1 |
| Read the teleprompter | not there | 1 |
| Leave | 1, or Back twice | 1, or Back once |

**Cut:** dragging a zoomed picture about and its little map. They made up for the enlarged picture; ours shows exactly what is filmed.
**Left:** a real phone.

## 12-23 Recorder settings pages (FR1-f): "See it while you set it"
The owner picked B: the live camera on top, so both cameras, the shape and the way up are seen at a glance, "so long as it actually saves
the way it shows". Four pages in one family: Camera and video, Sound, Watermark, Screen recording. FadCam's four stay one touch away, at the foot of each.
**What FadCam's did well:** every choice in one place, each with its value on the row. All kept.
**Clumsy:** each choice opened a sheet; the bitrate was typed; nothing showed what it would do; sizes the phone cannot film were offered.
**The picture is the film:** the same frames, shape, zoom and way up that are saved. A choice the phone cannot film is not offered.
**Found on the way, all FadCam's, mended:** a sideways film was squashed; the starting zoom was forgotten; noise suppression was never
switched on; the place's accuracy, and speed, height and weather, needed the place itself ticked to work; the old watermark preview
showed the place on screen recordings, which never have it; a watermark whose words never change ("Joy Creator", or your own words with no
clock) was never in a camera film at all; the stamp of a turned screen recording lay on its side.
**One choice gone from the new page:** FadCam's "Orientation" for screen recordings. It had no effect since a turned screen is filmed whole
(12-16): a film plays the way the screen was for most of it. The old page still shows it.
**Limits:** two cameras at once never start a new file and film 30 pictures a second; both pages say so.

### Scoreboard: recorder settings
Touches from the open page.

| Job | FadCam | Ours |
|---|---|---|
| See what your next film will look like | not there | 0 |
| See both cameras before a take | not there | 0 |
| Quality, pictures a second, camera | 2 | 2, and the picture changes as you tap |
| The same row again, to compare | 2 | 1 |
| Detail (bitrate) | 3 and typing | 2 |
| Shape: wide, 4:3, square, full screen | mixed into the sizes | 2 |
| Way up, camera | 2 | 2 |
| Way up, screen recording | 2, and it did nothing | 0, it follows the screen |
| Start a new file at a size | 3 | 2, and it says how many minutes that is |
| Hear whether the microphone works | not there | 0, a moving level |
| Hear the last 5 seconds | not there | 1 |
| Quieten noise | 1, and it did nothing | 1, and it works |
| See the watermark on a real picture | a drawing | 0, on the live camera |
| See the size and shape of a screen recording | not there | 0 |
| Ask Joybot | not there | 1 |

Pictures, FadCam's beside ours: `tasks/screens/recorder-settings-20261223/before_after.jpg`.

**Proof (emulator, at 06efbf0f1, run 51476048153):** CameraPageTest 6/6 films by each shape, way up, zoom and with both cameras (one film, two
files) and compares the film with the page's picture; LivePagesTest 5/5; ScreenPageTest 1/1; BothCamerasTest 2/2; FanMenuTest 24/24; HoverMenuTest
17/17. The whole hover widget contract 88/88 and FilmlessTakeTest 6/6 at dfa4093d8 (run 51455883326).
**Left:** every choice filmed on the Note 9 (queue 1450; three tries lost every touch to the phone's own stuck status bar); two cameras on a phone
that runs both. **Seen on two emulator runs, not explained:** a film whose later pictures decode green. Its labels are right wherever they were read;
the test now fails on it and keeps the film.

## 12-23 The Library's Details sheet (FR1-f)
Ours: `ui/library/DetailsSheet` (what it looks like), `DetailsReader` (reads the file), `DetailsFacts` (how it is written; pure, `run-detailsfacts.sh`
31/31). FadCam's `VideoInfoBottomSheet` is deleted; its layout stays, a scan sheet of ours still uses it. Picture, left to right: FadCam's and
ours on the same film on the Note 9, ours with a place, Studio's export sheet as the room to match: `tasks/screens/details-20261223/old_new_place_room.jpg`.

**FadCam's does well:** everything on one page, and one touch copies it all. Kept.
**Wrong or clumsy:** a film held upright was given its sideways size; from the player it said "-1 B" and 1970; films only; ten lines of equal weight with
an icon each; it crashed the app where FFmpeg cannot run; no word that the copy was made could be seen (the message came up under the sheet).

### Scoreboard: Details
Touches, the item's own sheet open.

| Job | FadCam | Ours |
|---|---|---|
| Read a film's facts | 1 | 1, the three most asked for large beside its picture |
| Read a photo's or a sound's | not there | 1 |
| Its sound: kind, channels, rate | not there | 1 |
| The day it was filmed, not only saved | not there | 1 |
| Copy it all, the whole path with it | 2 | 2, and the button says Copied |
| See the place on a map | not there | 2 |
| A damaged, empty or vanished file | blanks, or a crash | says so; a vanished one's card leaves the list |

**Cut:** seconds in the date, "(SD)" and "(HD)" after the size, the path on the page (Copy all still gives it whole).
**Proof:** emulator `library_details` (run 51368330908, all PASS; on the old build run 51361006429 it crashes, that build having no FFmpeg);
Note 9 queue 1297 r2: the facts agree with ffprobe on the PC.
**To know:** the town's name comes from the phone's own place service, which is sent the coordinates when the sheet opens. FadCam's did the same; the
privacy text should say it.

## 12-23 Two cameras at once, in Capture (FR1-f)
Not a new screen: Both is the last choice in Capture's lens row, and the small picture is a thing you touch. Code: `ui/capture/BothBox.java`,
`BothRule.java`. The film is still made by `dualcam/`. Pictures: `tasks/screens/capture-both-20261223/`.

**FadCam's does well:** corner, three sizes, border, round corners, margin, swapping during a take, and pause, torch, zoom and photo. All kept.
**Clumsy:** hidden three levels down in Settings, no picture at all before a take, and the corner and size only on a settings page with a mock picture.

### Scoreboard: two cameras at once

| Job | FadCam | Ours |
|---|---|---|
| Choose both, from the camera | 5 or more (Settings, three levels) | 1 |
| Back to one camera | the same again | 1 |
| See the picture before filming | not there | yes, the big camera |
| Swap the cameras before a take | settings page, sheet | 1 |
| Swap during a take | 1, and it could end the take | 1, with no gap |
| Move the small picture | settings page, sheet | 1 drag, also during a take |
| Size it | settings page, sheet | 1 pinch, also during a take |
| Border, margin, one or two files | settings page | hold the small picture |
| Start, pause, go on, stop | 1 | 1 |
| Full screen | shows no small picture to touch | 1, with it |

**Fault found and closed:** FadCam's swap set both cameras up again on each other's surface. When one had not let go yet, the take stopped
and the app closed (emulator run 51368694395). Now both keep filming and only the drawing changes.
**Second fault, older than this work:** after a slow last frame the camera's drawing thread and the stopping code could free the same
picture context, and the app closed (emulator run 51385162090). Now the encoder stops first, the thread lets go, and only then is it freed.
**Proof (at 1555956c3a, emulator):** BothCamerasTest 2/2, FullCameraTest 5/5, FilmlessTakeTest 6/6. BothRuleTest 4/4 on the PC.
**Left:** a real phone that can run both cameras; the finished film watched there after a swap.

## 12-24 Safe takes, the rest (REC-rest, REC-kill)

What FadCam's recorder did when something went wrong in the middle of a take, and what ours does now. "Emulator" is a cloud Android 11;
each test in the last column failed on the code before it.

| What happens | FadCam | Ours | Proof |
|---|---|---|---|
| The film splits at the chosen size | sound was left out of the count, so a camera file could grow to nearly twice the size asked for | at the size, with nothing missing in between | `LongTakeTest` |
| The folder or card goes away mid-take | the take ended | it goes on inside the app, and says so | `LongTakeTest.theFolderGoesAway` |
| The file takes no more | the take ended | on in a new file, and says so | `LongTakeTest.the...FileTakesNoMore` |
| Another app takes the camera, or it breaks | the take ended | black picture, sound goes on, the camera is asked for again; both are said | `TakenAwayTest` |
| The microphone is taken and given back | silence, nobody told | told when it goes and when it is back | `TakenAwayTest` |
| Film stops arriving later in the take | noticed only at the start | on in a new file, and says so | `StallTest` |
| Hot phone, empty battery, switching off | nothing said; the last seconds lost | said in time; switching off finishes the film first | `PhoneInTroubleTest` |
| The phone fills up | the take ended | film kept, and says why | `PhoneInTroubleTest` |
| One of two cameras goes | both lost | the big one goes on alone | `TwoCamerasInTroubleTest` |
| Two cameras are the first thing ever recorded | the app closed | it films | `TwoCamerasInTroubleTest` |
| The app was closed by Android mid-take | nothing said | the next start says how much was kept | `EmptyTakeTest` |

Warnings also leave a silent notification, for a person who was not looking. Classes: `media/PhoneCare`, `FilmWatch`, `RecorderSays`,
`services/EmptyTake`.

**For the owner to weigh:** on Android 10 and later the camera's microphone stays open in a pause and what it hears is thrown away, so the
sound after the pause is exactly in step. Android's microphone dot therefore stays on in a pause, as it already did for screen recordings.

**Limits:** heat, low battery and a full phone are played on the emulator, not real. A lecture on a real phone: `LectureOnPhoneTest`.

## 12-24 Video player, lock and notification pages (FR1-f)
Three more of FadCam's settings pages, in the family the owner picked ("See it while you set it"): the top of each shows what is set below it.
**What FadCam's did well:** every setting in one list with its value on the row; the notification page already showed the notification. All kept.
**Clumsy:** every on or off opened a sheet with a switch in it; nothing showed what a speed, a skip or a lock looks like.
**Found on the way, mended:** our own player ignored three of these settings (sound off, the shape of the sound, keep the screen on), because only
FadCam's player ever read them. Someone who never touched them sees no change. When sound is off, a button beside Joybot brings it back.
On the Watermark page the keyboard went away after the first letter typed; a finger on the keys now types whole words. The PIN dialog never brought up its keys by itself; now it does.
**Plain words:** FadCam's help said the lock asks again when you come back to the app. It asks once each time the app starts, and the page says that.

### Scoreboard: video player, lock, notification
Touches from the open page.

| Job | FadCam | Ours |
|---|---|---|
| See what a speed, a skip or hiding the buttons does | not there | 0, a small player does it |
| Speed, or speed while you hold | 2 | 1 or 2 |
| Skip, hide the buttons, stop after | 2 | 2 |
| Any on or off | 2 | 1 |
| Sound off, plain line, screen may sleep in our player | 2, and it did nothing | 1, and it works |
| Lock the Library, no PIN yet | 2 and the PIN twice | 1 and the PIN twice |
| Change or remove the PIN | 2 and the PIN | 2 and the PIN |
| Hide from open apps | 2 | 1 |
| Ways out of the black screen | 3 | 2 |
| Try the black screen | from the old camera screen only | 2, from here |
| Style of the notification | 2 | 1 |
| Your own words on it | another sheet | typed on the page, and the card follows |
| Told that Android hides it | not there | 0, with the way to turn it on |

Pictures, FadCam's beside ours: `tasks/screens/settings-pages-20261224/before_after.jpg`. FadCam's three stay one touch away, at the foot of each.

**Proof (emulator):** SettingsPagesTest 5/5 and LivePagesTest 6/6 at be353d322, HoverMenuTest 18/18 and FanMenuTest 25/25 at 58c85af8a, all on joy-creator as of a514b90ae. The typing and player tests fail on the old code (339cb3568), the PIN keys at 205e59ae6. The hover widget tests now count the recorder's words in their own time only; a full phone log had failed a right one.
**Left:** a look on a real phone. Storage was rebuilt 12-25 as design 3 (below, "12-25 Films and space"). Not rebuilt:
shortcuts, appearance, motion lab, smart detection, place in films, settings backup.

## 12-24 Fill and Fit (owner: "I personally hate black bars")
A screen recording in another shape than the screen (FHD, HD, 480p) had black bars and no choice. Now two equals, drawn as this screen in
this film: **Fill** (the default for such a size: edge to edge, what does not fit is cut off) and **Fit** (all of the screen, black around it).
The film itself is cut, in the middle, sharp and not stretched, also after a pause, in a new file and when the phone turns halfway.

### Scoreboard: Fill and Fit
| Job | FadCam | Ours |
|---|---|---|
| A film without black bars, in a TV's shape | not there | 0, it is what you get |
| Keep all of the screen | the only way | 1 |
| See what will be cut off | not there | 0: half strength, over the page, with Studio's own value |
| The same for the camera | words | 0: what the camera sees beyond the film, live; nothing extra is drawn while a take runs |

Somebody who had such a size before keeps their bars until they pick again. Films that exist are untouched.
**Found on the way:** with nothing ever chosen the recorder filmed 1920x1080 (so, with bars) while the page said Whole screen. It is the whole screen now.
**Left on purpose:** a whole-screen film whose width is no multiple of 16 has a black hairline of 4 pixels at each side (1080 is stored as 1088);
with two cameras at once the page shows only the film.
Pictures: `tasks/screens/fill-and-fit-20261224/before_after.jpg`. **Proof:** emulator, Android 11: `FillFitTest` 5/5, `ScreenPageTest` 1/1, `CameraPageTest` 7/7, `FilmTruthTest` 3/3, `ScreenTurnRecordingTest` 1/1; hover widget `HoverMenuTest` 18/18, `FanMenuTest` 25/25, `HoverPanelsTest` 10/10, contract 118 lines. Two faults found by the tests and mended: on Android 12 and older a screen turned during a take was squeezed into half of the film with black beside it, and a slow phone could fall back to plain filming, bars and all, when the drawing part took over 3 seconds to start. **Left:** a look on a real phone.

## 12-24 Four more pages: Motion Lab, Smart Detection, Shortcuts, Appearance
Each shows the thing itself on top and changes it as you touch. Every old page is one tap away ("The old page").

### Scoreboard: Motion Lab
| Job | FadCam | Ours |
|---|---|---|
| Set how easily it starts | row, sheet, second sheet, type a number, OK (5), then film to find out | 1 slide, with the live camera, a glow where something moves and the mark where filming starts |
| How long it films on, looks a second, the wait | 5 each | 2 each |
| Know why it did not film | not said: 60 pictures a second or two cameras switched it off in silence | said on the page |
| Film a little before the movement | a setting that did nothing | left out |

### Scoreboard: Smart Detection
| Job | FadCam | Ours |
|---|---|---|
| See what it knows | a made-up moving picture | frames and names on your own live camera |
| Which kinds are kept | 2 to 3 | 2 |
| Names in the film | promised by the page, only ever on the live picture | said as it is |

### Scoreboard: Shortcuts
| Job | FadCam | Ours |
|---|---|---|
| Put a button on the home screen | 1 | 1 for the first, 2 for another; seen on a home screen first |
| Its name, its picture | row, sheet, type or pick, OK (4 to 5) | 3, and buttons already on the home screen follow |
| The clock's date and look | a list under the page, 2 to 3 each | 1 to 2 each, on the real clock |
| The pictures | FadCam's, with "FADREC" on one | ours: `tools/art/home_buttons.py`, they take the phone's own icon shape |

### Scoreboard: Appearance
| Job | FadCam | Ours |
|---|---|---|
| Theme, language, icon | 2 to 3 each, names in a sheet | 1 to 2 each, seen as cards |
| After the change | the app starts again somewhere else | it comes back to this page |
| The icon | for a moment the app had no way in | the new one opens before the old one shuts |
| Languages | flags (French with another island's) | each in its own words |

**Also fixed:** on a computer-type processor (some Chromebooks) smart detection could end the app in the middle of a take; there it is off and says so.
Pictures: `tasks/screens/fadcam-pages-20261224/`. **Proof:** emulator, Android 11: `ScenePagesTest` 4/4, `HomePageTest` 3/3, `LookPageTest` 4/4, `SettingsPagesTest` 5/5, `LivePagesTest` 6/6. **Left:** a look on a real phone.

## 12-24 A new file no longer stops the picture
Writing, closing and opening files happens on a line of its own, for the camera, the screen and the webcam. Note 9, 8 minutes, four files in the
chosen folder: the longest hole is 0.12 s in the picture and 0.02 s in the sound (it was 0.5 to 0.8 s), and nothing is missing between two files.
A screen take whose folder cannot be reached goes on inside the app. **Proof:** Note 9, queue entry 1405, measured from the four files themselves; emulator `SlowCardTest` 2/2.

## 12-24 The intro and the settings backup are ours; the watermark needs nothing more
**Watermark:** our stamp page already does everything FadCam's does (style, own words, place and format, UTM, speed, height, compass, noise,
weather). FadCam's is only "The old page" now.

### Scoreboard: Intro
| Job | FadCam | Ours |
|---|---|---|
| Into the app | swipe or arrow, then "Let me in" (2) | the same 2 |
| The second page | words on black | the lobby's light and Joybot |
| Back | the arrow only; the phone's own Back left the app | both go back a page |
| What it is built on | two libraries (AppIntro, Lottie) and a permission page nobody saw | our own page; both libraries are out of the app |

### Scoreboard: Settings backup
| Job | FadCam | Ours |
|---|---|---|
| Save | 2 and the phone's file page | the same |
| Look at a file before it is used | 3, and then its raw text | 2: how many settings change, by room |
| Go back afterwards | not there: a load or a reset was for good | "Put my old settings back" |
| Start fresh | type DELETE | 2, as it can be undone |
| What is in the file | the remote's password, pairing code and signed-in phones too | choices only |
| Another app's file | wiped every setting | refused, nothing changed |
| The app lock | a load or a reset could switch it off, no PIN asked | never touched, nor where films are kept |
| Which settings | the app's own store | also Capture's prompter and gadgets, the hover button, Studio, Joybot, the clock |

FadCam's files, typed and older, are still read.

## 12-24 What still leaned on the old camera Home
Looked for with a list of every name only its files use. Since Capture became the way in (12-10) these had silently stopped, or worked by
the old Home alone. Each is now where it is used:
| What | Before | Now |
|---|---|---|
| **A muted screen take** | muted once (or the microphone refused once), **every later screen film was silent**, and Capture had no way to change it | a new take is always heard |
| Mute in the middle of a screen take | the old screen Home only | Capture, one touch, solid while muted |
| Asking Android to let a long take run | the old Home only, unasked | "Let long takes run", camera and screen page |
| The sound drawn on a screen film | the old Home, a hold on a button | "Show the sound" on the screen page, seen on the film; VisLab looks too |
| "Auto Update Check" | said On, did nothing | off until you turn it on (the privacy page promises nothing leaves unasked); then it looks once a day, tells of a version once, only in the lobby; the Play build never |
| The other camera will not open | a word from the old Home; in Capture nothing | told by the recorder, wherever you are |
| Which lamp the torch button lights | the old Home, a hold on the torch | Shortcuts page, on phones with two lamps |

**Goes with the old Home, on purpose:** the clock's and the counter's look (twelve sheets), the header logo, the live picture of your own
screen inside the app, the error text to copy (the debug log has it).
**Still tied to it by name only, goes in the same step:** `StorageSettingsFragment` and `TrashFragment` (tell it to count again), the classic
settings page (its "coming soon" sheet), the old two-camera page (its help sheet), `MainActivity` (keys, the side sheet).
**Stays until the watch app is rebuilt:** `HomeSidebarFragment`, which the watch opens.
**Not proven by a test:** the words for a camera that will not open (read in the code only).
Pictures: `tasks/screens/fadcam-pages-20261224/` (`intro_before_after`, `settings_backup`, `capture_without_old_home`). **Proof:** emulator, Android 11:
`HomeLeanTest` fails 4/4 on the app before and passes 4/4 now; `UpdateDailyTest`, `IntroTest`, `SettingsFileTest` 3/3. **Left:** a look on a real phone.

So `HomeFragment`, `FadRecHomeFragment`, `FullscreenPreviewActivity` and their helpers (about 18,000 lines) can go the day the owner says yes.

## Where it stands, 2026-12-24 (free1-ui1)
**Waiting for the owner:** the watermark
logo, the Fan or the small bar, and taking out the Classic screens. **Next that needs nobody:** the FR1 rows in POINTS, one block each.
**Detect** is the Cloud jobs session's now (FR1-detect). The recorder tells it where each next file of a camera take begins, at the cut itself
(`onNextFile`; `SlowCardTest`: within 0.6 s of the film with a card that needs 6 seconds).

## 12-25 The settings store is ours
`SharedPreferencesManager` was 2,880 lines, 2,705 of them FadCam's, and 201 files read or write their settings through it. It is now 790 lines
of ours: one door a line, saying what a setting is called in the file and what it is before anybody chose. What was no storage moved out:
`cc.joycreator.settings.Disguise` (what a disguised notification says), `LensReach` (how far a lens zooms), `ClockColour`; icon names come from `AppIcon`.

| What FadCam's did | Clumsy about it | Ours |
|---|---|---|
| Kept about 180 settings under fixed names | - | The same names and values, to the letter |
| Moved two old settings over when read (one frame rate for both cameras; "city_country") | - | Kept |
| Wrote zoom, light and focus at once, because the recorder reads them in the same breath | - | Kept |
| 24 doors and 21 names nobody used | they looked alive | gone |

**Proof:** `SettingsStoreTest` ran on the old store first and wrote down 1,725 answers: every question asked in about 110 saved states (odd and broken
ones too), and every change made from an empty and from a full file (`androidTest/assets/settings_store.txt`, `old_settings.xml`). Ours gives the same
answers. Two mistakes put in on purpose (one default, one key) were both named, and nothing else (run 51733331124). Emulator run 51727954974, 20 of 20 with the settings, look, camera, screen and lean-Home tests.
**Not done:** the same on a real phone's own settings file. `Constants.java` stays: most of it is names people's phones hold, and shuffling them would
only please the count.
**Also gone:** 20 files, 4 layouts, 18 names and the FadSec Lab launcher icon, which nothing opened (3,265 lines).

## 12-25 The film index is ours
Which files are takes, and as what, is asked by the lobby, the Library, the classic lists, Fleet and "is there room". Three FadCam classes answered
(`FastFileScanner`, `VideoIndexRepository`, `RecordingStoragePaths`); now `cc.joycreator.takes.TakeKind` says what a file is by its folder and
name, `TakeFinder` looks in the places, and the repository keeps the list. The saved list on a phone is used as it is.

| What FadCam's did | Clumsy about it | Ours |
|---|---|---|
| Kept a list, so the screens open at once | - | The same list, the same speed |
| Looked in every place anew and dropped what it did not see | A folder out of reach for a moment (card out, permission lost) emptied the list of its films | A place that cannot be read keeps its films in the list |
| Removed what was gone | 2,300 films gone at once closed the app on Android 11 | 500 at a time |
| Knew front, back, both and screen by the folder | A film lying elsewhere was "other", though its name says which | Folder first, then the name |
| Read a chosen folder | A "FadCam" folder in it hid the films lying beside it | Both are listed |

**Proof:** `FilmIndexTest` ran on the old index first: a folder tree of odd names written down, file by file (`androidTest/assets/film_index.txt`), and
its two faults above failed there (run 51729454950, 3 of 4). On ours 4 of 4 with the record, screen, lean-Home and settings-file tests (run
51731486841), and all 26 recorder tests that check a take's place, trouble and rescue (run 51731562291). 189 lines of the record were changed
on purpose, all of them the last two rows of the table.
**Not done:** a real phone with a real folder on a card.


## 12-25 Small tools: the picture viewer, the torch, the QR scanner (FR1-rest, branch `surface/fr1-small-tools`)
Written before any code changed. FadCam share before: **133,994 of 710,251 lines (18.9%)**, "The rest" 23,374 in 96 files.

### Who opens them
| Tool | Doors (class names and extras stay as they are) |
|---|---|
| Picture viewer, `com.fadcam.ui.ImageViewerActivity` | Library and lobby cards (`LibraryOpener`), other apps' "Open with" (`OpenWithActivity`), Detect's gallery (`ForensicsGalleryFragment`, every `EXTRA_*`), classic Records, both Recently deleted pages; `detect_gallery.sh` reads `imageViewerMeta` |
| Torch switch, `com.fadcam.TorchToggleActivity` | the phone's app shortcut (`res/xml/shortcuts.xml`, `MainActivity`), our home button (`HomeShortcut.LIGHT`), classic Shortcuts page |
| Torch service, `com.fadcam.services.TorchService` | old camera Home, the remote (`RemoteControls`), the torch switch, `TorchToggleReceiver` (`com.fadcam.TOGGLE_TORCH`, no sender left in the app) |
| Torch page, `ui.miniapps.TorchToolFragment` | Settings hub, classic settings page, old Home's side sheet; `KeyboardSheetsTest` |
| QR scanner, `ui.miniapps.QRScannerActivity` | Settings hub, classic settings page, old Home's side sheet; `hyg5b_rows.sh` |

Settings and marks they share with others, kept as they are: `PREF_TORCH_STATE`, `PREF_SELECTED_TORCH_SOURCE`, `PREF_BOTH_TORCHES_ENABLED`,
`BROADCAST_ON_TORCH_STATE_CHANGED`, `torch_tool_pattern`, `torch_prefs/screen_light_brightness`, notification 1002 (9001, the page's own, is gone: one torch, one notification), a scan's folder
(`MiniApps/QRScanner/<time>/metadata.json` and its JPEG), `ACTION_RECORDING_COMPLETE`.

### What each does today
**Picture viewer:** shows a picture whole on black, moving GIFs move; pinch 1 to 5 times about the fingers; drag while zoomed, never past an edge;
a double tap goes back to whole; fits again when the phone turns; one tap hides or shows the bars; close, name, details (a scan's own sheet for scans, Detect's
sheet for everything else); for a Detect picture: what, how sure, when, the moment's other pictures in a row, "Play the video from here"; says so when a picture will not open.
Faults: the words are "Couldn't take the photo"; an ordinary photo's details are Detect's empty lines; a double tap on a whole picture does nothing.

**Torch:** the switch works without a page: lamp on or off, through the recorder while filming or streaming, a word when it fails; both lamps or the
chosen one; a notification that turns it off; the lamp goes off with the service. The page: big switch with glow and words, Steady / Strobe / SOS (kept, and explained),
Screen light (white screen, brightness kept, screen stays awake), auto-off 30 s to 1 h or your own time with a countdown, a notification, follows a change made elsewhere;
close and Back both leave the lamp on (first written here as "Back turns it off": the page asks for that, but the room closes it before the page hears of Back). Faults: the page ignores the lamp chosen in Shortcuts; "on" is written down even when the lamp refused;
both lamps stay lit when the service ends; after close the lamp burns with no notification and no timer; the service's words are English only.

**QR scanner:** asks for the camera (refused: says so, closes); back camera with a dimmed frame and drifting dots; reads QR, EAN-8/13, UPC-A/E, Code 39/93/128,
Data Matrix, Aztec, PDF417 at any turn; a find: buzz, beep, torch off, a card with the kind and the words, Copy, Share, Scan again; reads one from a picture;
torch button; close; every find is kept in the Library. Faults: the camera goes on scanning after a find from a picture; a link cannot be opened.

### The files
1. **Viewer:** `ui/ImageViewerActivity.java` (written anew), new `cc/joycreator/look/` (`PictureFit`, `PictureView`, `PictureCaption`), new `layout/activity_picture.xml`,
   new `strings_look.xml` in each language; out: `ui/ZoomableImageView.java`, `layout/activity_image_viewer.xml`. Tests: `tools/jvm-harness/run-picturelook.sh`,
   `PictureLookTest.java`, `androidTest/.../PictureViewerTest.java`.
2. **Torch:** `TorchToggleActivity`, `receivers/TorchToggleReceiver`, `services/TorchService`, `ui/miniapps/TorchToolFragment` (anew), new `cc/joycreator/torch/`,
   new `strings_torch.xml` in each language, the manifest's torch rows; out: `ui/miniapps/TorchManager`, `TorchNotificationReceiver`, `fragment_torch_tool.xml`,
   `overlay_torch_screen_light.xml`. Tests: `run-torchbeat.sh`, `TorchBeatTest.java`, `androidTest/.../TorchPageTest.java`, `KeyboardSheetsTest` (its torch half).
3. **QR scanner:** `ui/miniapps/QRScannerActivity` (anew), new `cc/joycreator/scan/`, new `strings_scan.xml` in each language; out: `ScanOverlayView`,
   `ScanParticleView`, `activity_qr_scanner.xml` and the drawables only it used. Tests: `run-scanread.sh`, `ScanReadTest.java`, `androidTest/.../ScanPageTest.java`.
4. `tools/jvm-harness/run-studio-all.sh` (one line for each suite), this card, `tasks/STATE.md`.

### What was built (12-25)
| Job | FadCam's | Ours |
|---|---|---|
| Picture viewer | Detect's empty lines for an ordinary photo; "Couldn't take the photo" when one will not open | Looks and moves like our player: close, name, film, share, details; a double tap goes close and back, a whole picture is pulled down to put it away; a photo's own details; plain words when it will not open; the moment you picked stays when the phone turns; a picture too large for the memory is read smaller |
| Torch | "On" written down when the lamp refused; the page ignored the chosen lamp; no time and no notification once the page was closed | One lamp for the page, the home-screen button, the remote and the notification (`cc.joycreator.torch.Lamp`); our page (`LivePage`); any time you like; it blinks and goes out by itself with the screen off; a light lit elsewhere is shown and can be put out; the notification counts down |
| QR scanner | Went on scanning after a find; a link could not be opened; closed itself without the camera | Says what a code is and opens the right page of the phone, filled in (link, Wi-Fi, number, message, mail, place, contact, event, product); white on black, on its side, grainy; two fingers zoom; without the camera it still reads pictures |

**Two faults found in review and fixed** (the tests of both failed on the code before: 51748959947)
1. **The scanner took the camera from a take** (FadCam's did too). It now leaves the camera to a take that runs or stands paused, says so, and reads pictures;
   lets go when a take begins; looks again when it ends. `cc.joycreator.filming.Filming` answers "does a recorder have the camera?" for the scanner and the torch.
2. **A scan could be lost without a word**: the second in one second, no folder, a full phone. Each has a folder of its own (`_2`, `_3`), nothing half is left, and the card itself says so.

**What "a recording is on" (`PREF_IS_RECORDING_IN_PROGRESS`) is worth, for the next one who needs it**
- One camera: true from before the camera opens, **false in a pause**, false at the end. Front and back: true only once both cameras run, so late; true in a pause.
- **After Android ended the app in a take it stays true** until the next take ends: nothing sets it back at the start, and the recorder is started again with nothing to do. Never lock anything by it alone.
- The one-camera recorder answers `BROADCAST_ON_RECORDING_STATE_REQUEST`; that is the truth. The front-and-back and the screen recorder cannot be asked: "in the foreground" is the best sign. `Filming` does all this.
- A screen recording uses a camera only while the webcam bubble stands (`FloatingWebcamService.isRunning`); its own saved word can be old in the same way.
- Not closed: the phone may refuse the front camera to a front-and-back take begun from outside in the very moment the scanner lets the back one go.

Share: 133,994 of 710,251 lines (18.9%) before, 131,264 of 709,958 (18.5%) after.
Proof on the PC: `run-picturelook` 28/0, `run-torchbeat` 25/0, `run-scanread` 46/0 and 11/0, `run-filmrule` 22/0.
Emulator: viewer 10/10 (51732648240; the old one failed 5), scanner 6/6 and torch 7/8 at f71f351f8 (the eighth expected Back to put the lamp out, which it never did).
Before the rebase, all green: `ScanTakeTest` 7 and `ScanPageTest` 10 (f91e199d6, 51755676855), `TorchPageTest` 12 (71a6e9448, 51755183452), `PictureViewerTest` 10 and `KeyboardSheetsTest` 2 (abd41bbfa, 51749001960). A take of 15.4 s with the scanner opened over it is a film of 15.8 s.
Never tried: a real camera, a real lamp, the webcam bubble, zoom, a real network joined.

## 12-25 The stamp, the home-screen clock and the one-tap shortcuts are ours
One `cc.joycreator.stamp.Stamp` writes on every film and photo (it was written three times: camera, two cameras, screen); `cc.joycreator.clock` draws
the clock; `cc.joycreator.quick` holds the doors that film, stop, photograph or save the screen at one tap. Settings, chosen words and clocks already on
a home screen carry on.

### Scoreboard: what the stamp says
| What | FadCam | Ours |
|---|---|---|
| Map grid (UTM) | about 640 km too far north at the Eiffel Tower | right, against published places |
| Compass | where the phone's top edge points | where the camera looks |
| Address | the last one, kept for up to about 1 km | asked again as you move |
| Speed and height on a photo | always 0 | the real ones |
| Weather | the exact place sent, and asked again every second after a failure | a rounded place, and a pause after a failure |
| After leaving the settings page | the place finder went on | it stops |

### Scoreboard: clock
| What | FadCam | Ours |
|---|---|---|
| A long date in a small clock | cut, on some days of the year | whole at every size, with large text too; under the time when there is no room beside it |
| Islamic date | a picture, with a made-up date when it failed | words, worked out |
| Phone held the other way | the same size | its own size |
| The Joy Creator mark behind the time | full strength, words lost on its white stripes | stands back, words read first |

### Scoreboard: one-tap shortcuts (touches: 1 each, as before)
| What | FadCam | Ours |
|---|---|---|
| Photo with the phone on its side | the picture lies on its side, about 2 MP | upright, at the camera's own size |
| First use, when Android asks for the camera | the answer never arrived | it goes on after the answer |
| Film, after a recording ended badly | said "started" and filmed nothing | films |
| Stop | the camera film only | the screen film too |
| "Photo saved" | said before it was | said when it is |

**Proof:** `StampTest` (6), `ClockFaceTest` (4: every size, three text sizes, every day of a year), `QuickDoorsTest` (3) on the emulator, with the
recorder's own tests (record state, look page, both cameras, the film tells the truth). The FadCam column is read from its code, except the UTM distance,
which was worked out.
**Not done:** a real phone. The logo on films waits for the owner. The two old icon-picker pieces (270 lines) go with the old pages.

## 12-25 FadCam's tool grid ("Mini Apps"): what is on it, and what goes if it goes (FR1-tools)
A list only; nothing was built or taken away. Read from the code at afad77b2d, not tried on a phone.

**The grid stands in two places, with the same 11 entries.** The cards on the classic settings page (`SettingsHomeFragment.setupMiniAppCards`; Settings › About ›
Classic settings), and the side sheet of the old camera Home (`HomeSidebarFragment`; its menu button or a swipe there, only while "The old camera screen" is ticked).
The watch app's camera opens that same sheet.

| Entry | What it does | Where else today | Lost without the grid |
|---|---|---|---|
| Torch | our torch page | Settings › Torch; the lobby's Bits floor. The lamp alone: Capture's torch button, the home-screen button | nothing |
| QR scanner | our scanner | Settings › QR scanner; the lobby's Bits floor | nothing |
| **Compass** | a switch: a compass drawn over the camera picture and into the film | **none.** Near it: the stamp can write the heading as words | **the drawn compass** |
| **Sound meter** | a switch: a moving loudness bar, seen and filmed | **none.** Near it: the stamp can write the noise in dB | **the moving bar** |
| **Level** | a switch: shows how far the phone leans, seen and filmed | **none, and nothing near it** | **all of it** |
| **Metal finder** | a switch: a magnet meter, seen and filmed | **none, and nothing near it** | **all of it** |
| Sensor dashboard, Speedometer, Pedometer, Parking marker, QR generator | nothing: never built, always hidden (`LaunchList.GADGET_STUBS`) | the stamp can write the speed | nothing anybody has seen |

**The four switches work with today's Capture**, not only the old camera: one camera or two (`GLRecordingPipeline`, `CaptureGadgets`), not the screen recorder. Yet neither
Capture, Settings, search nor Joybot can turn them on or off. **So the grid must not go first: a switch left on would stay in every film, with no way to turn it off.** The settings backup carries these choices too (`SettingsFile`), so a restore can bring one back on.

**The rest of the old Home's side sheet**
| Entry | Where else today | Lost if the sheet went |
|---|---|---|
| Camera picture on or off | Capture's eye button | nothing |
| "Preview quick actions always visible" | none, but it only changes the old Home | goes with the old Home |
| New version cards, stable and beta | Settings › About, and the daily check; beta: the About page's own answer | nothing, only the shorter way to a beta |
| What's new, Tips | Settings | only the "new" mark beside What's new |
| Profiles | none; says "coming soon", was never built | nothing |
| "About Mini Apps" sheet | none; explains the grid itself | nothing once the grid is gone |

**Advice, for the orchestrator to decide**
1. Give the four switches one home of ours first, "Over the picture", in Capture's settings, beside the stamp; and one Joybot action to turn each on or off.
   Same saved choices (`GadgetPrefs`, file `capture_gadgets`), so what a person has on stays on. The drawing (`com.fadcam.gadgets`) is not part of the grid and stays.
2. Then the cards can leave the classic settings page, and with them the five that were never built.
3. The side sheet waits: the old Home and the watch camera open it, and the watch app waits for the owner.

## 12-25 Films and space (front door + files): design 3, "All in one", is the page
Settings has one row, Films and space, where it had two (Space, and where recordings go). The page says how much film still fits, shows what takes
the room as one bar, says where films go, and frees some up in place: empty the Trash, clear previews, move films no project uses.
Nothing is deleted without asking, and unused films only go to the Trash. A film counts as used when a damaged project names it too.
Designs 1 and 2 stay as drawings (`tasks/screens/settings-pages-20261224/films-and-space-options.png`): the owner says if they'd rather have one of
those. The old page is one touch away at the foot. Before and after: `tasks/screens/settings-pages-20261224/films-and-space-built.jpg`.
**Code:** `cc/joycreator/space/`, `SpaceParts`, `TrashRoom`. **Proof:** `space_page`, `owed_space_trash` on the emulator (51765118742).
**Left:** a look on a real phone.

## 12-25 The kept old settings pages: who still opens each (remote-freedom; a list, nothing removed)
Read from the code at 3be35bba3e: every place that names the class, comments left out. Lines are FadCam's, by `tools/fadcam_share.py`.
"The old page" is the row at the foot of our own page. "Gear tab" is the classic Settings tab in the bottom bar.

**A. No door at all in the app people get**
| Piece | Lines | Proof |
|---|---:|---|
| `TextInputBottomSheetFragment` | 155 | only `DialogBenchActivity` makes one, and that is in the test build only; two other files merely mention it |

**B. Only an old door left: these can go together, after the owner's yes**
| Old page | Lines | Its doors | Ours |
|---|---:|---|---|
| `VideoSettingsFragment` | 1,833 | The old page | `CameraPageFragment` |
| `VideoPlayerSettingsFragment` | 1,469 | The old page | `PlayPageFragment` |
| `WatermarkSettingsFragment` | 994 | The old page | `StampPageFragment` |
| `ShortcutsSettingsFragment` | 962 | The old page, gear tab | `HomePageFragment` |
| `SettingsHomeFragment` | 629 | the gear tab itself (`MainActivity`, place 4) | `SettingsHubFragment` |
| `ScreenRecordingSettingsFragment` | 582 | The old page | `ScreenPageFragment` |
| `AppearanceSettingsFragment` | 541 | The old page, gear tab, and `MainActivity` after a theme change; two of our files borrow its `themeLabel` | `LookPageFragment` |
| `MotionLabSettingsFragment` | 462 | The old page, gear tab | `MotionPageFragment` |
| `AudioSettingsFragment` | 399 | The old page | `SoundPageFragment` |
| `StorageSettingsFragment` | 325 | gear tab only | `FilmsSpaceActivity` |
| `NotificationSettingsFragment` | 226 | The old page | `NoticePageFragment` |
| `DigitalForensicsSettingsFragment` | 217 | The old page, gear tab | `DetectPageFragment` |

8,639 lines. If the gear tab goes, the bottom bar's gear must open our Settings instead.
Some tests open old pages to photograph them beside ours (`LivePagesTest`, `SettingsPagesTest`, `LookPageTest`, `HomePageTest`); `HoverMenuTest` reads
`ScreenRecordingSettingsFragment`, so the recorder lane is asked first about that one.

**C. Still the live one: not "old", and must be replaced before it can go**
| Piece | Lines | Who needs it |
|---|---:|---|
| `DualCameraSettingsFragment` | 501 | "More" in Capture's two-camera controls, and "Edges" on our Camera page |
| `LocationPrivacySettingsFragment` | 102 | Settings, "Location in video files": there is no page of ours |
| `SecuritySettingsFragment` | 369 | an old door on the phone (`LockPageFragment` is ours), but the watch app opens it |
| `WatchSettingsFragment` | 66 | the watch app |
| `PickerBottomSheetFragment`, `OptionItem` | 1,877 | our Settings' switch sheets, the full-screen camera, the player, the classic screens, the Trash |
| `NumberInputBottomSheetFragment` | 216 | seven of our own pages and the player |
| `InputActionBottomSheetFragment` | 376 | the Trash and the classic Records |
| `ShortcutsManager`, `ShortcutsPreferences` | 355 | our Home-screen page, the app icon, the shortcuts |

So "all are ours but films and space" was not quite true: Location is not, nor the two-camera "More", nor the choice sheets our pages open.

## 12-25 Where remote-freedom stopped (the owner asked for a slower pace); nothing below has landed or passed its tests
**Next step, in this order: read each run, rebase, run again what is red, then land.** Helper scripts: the side-session notes, `remote-freedom-resume/`.

| Branch | Holds | Runs to read |
|---|---|---|
| `claude/detect-wall` | Detect d4 to d7 (`detectdocs.py`, then `pairs.py` for fresh pictures) | walks 51798955553, suites 51808428004 |
| `claude/recordings-move` | FR2-d, the move, with its button on Films and space; TEST films only (`movedocs.py`) | walks 51808427624, suites 51808428081 |
| `claude/classic-take` | FR1-classic: film chooser, sound bar, play-on, take record; stands on detect-wall. Still owed: the Note 9 | phone tests 51808428228, suites 51808428124 |
| `claude/old-pages` | FR1-pages: the Location row opens our Camera page; our own number and choice sheets | phone tests 51809822329, suites 51809822332 |
| `claude/detect-motion` | FR1-d3: must not land before free1-screens says yes | none |

FR2-d's day-after check on the Note 9 passed 12-25 (`1459-fr2d4-dayafter-r2-note9`): 32 of 32 films whole in the folder with their dates, no wrong link in any

FR2-d's edges (12-30): the last known fault of the hunt is mended. Where the folder already had a take's film, the move writes down which projects played the folder's film before it sends the take's own projects there; putting back, or a move that takes itself back, sends only those home. Hunt 1549 ok, 0 failed (13 failed without the mend). Not on a real phone; `REAL_TAKES` stays off until the orchestrator says so.
project. The PC copy stays until told otherwise. FR1-pages landed 12-29 (8563e5023a): the Location row, the two-camera "More" (`CameraPageFragment.both`, `BothSketch`) and our own sheets (`cc.joycreator.ask`), with `CameraPageTest`, `LocationRowTest` and `AskSheetsTest` green on a cloud phone. Left: the twelve old pages, after the owner's yes; not yet looked at on a real phone.

## 12-25 What was left of the fork's first editor in Studio is ours (FR1-studio)
Small sheets, crop, undo, the clip, the timeline, the project and its file, export and its copies, taking the sound out of a film, the timeline
view with its ruler, little pictures and Reorder window. No look, place or number of touches changed; what is listed here is what was wrong before.

### Scoreboard
| What | FadCam | Ours |
|---|---|---|
| One drag of Speed | an Undo step for every tick of the slider | one step for the whole visit |
| "Maintain pitch" and Reset of Flip | no step; two steps | one step each |
| 1.25x | read "1.3x" | reads "1.25x" |
| Crop's handles | could be caught 40 screen dots away, a few millimetres on a sharp screen | the same on every phone |
| Crop on an uncropped film, then Done or Cancel | the film counted as cropped from then on, with an empty Undo step after Done | nothing changes, no step |
| A crop shape on reopening | stayed locked though the row said "Free" | free, as it says |
| Crop with nothing chosen; Cancel after choosing another clip | the app closed; the old crop went into the wrong clip | does nothing; the right clip |
| Moving a clip's film to another place | found silences and moving layers were lost | nothing is lost |
| A copy of an export that stops half-way | a cut-off film stayed in the chosen folder | none is left |
| An export of sound alone | listed as a film | listed as sound |
| Taking the sound out, stopped half-way | a cut-off sound file, used again later | none is left |
| 24-bit and HE-AAC sound | its line in the timeline was wrong | right |
| Deleting a project | its working copies stayed on the phone for ever | they go too |

### Proof
Old and new side by side on this computer: 2,400 random and damaged projects come out byte for byte the same, 1,800,000 undo steps without a
difference. In the real editor on the emulator by its own buttons: `StudioSheetUndoTest`, `StudioSheetsTest`, `StudioCropAndTakeSoundTest`, with the
older `ClipLastFrames`, `CutShort`, `EditBracket`, `FrameZoom`, `Relink`, `SoundOnly`, `Speed` and `FilmstripStepsAside`. Not seen on a real phone.

Left as they were, because changing them would be seen: with a locked crop shape the lower edge cannot be dragged and the far corner drifts.

## 12-25 For the owner to decide: the old camera Home, or Capture alone
The old Home (camera and screen) opens only while "The old camera screen" is ticked in Settings. Taken from the lists of 12-24 and 12-25 above
and the code, not from a new side-by-side on a phone.
| What the old Home still does | In Capture | If the old Home goes |
|---|---|---|
| Compass, sound meter, level and metal finder drawn into the film (its side sheet) | drawn when on, but no switch there; the classic settings page has one | the switch must get a home in Capture first (FR1-tools) |
| Shows your own screen live inside the app (screen Home) | no | gone |
| Twelve looks for its clock and recording counter, and its own logo | no | gone; the home-screen clock is another thing and stays |
| Shows a recorder error's technical text to copy | plain words; the text is in the debug log | gone from the screen |
| "Preview quick actions always visible" | not needed: the buttons are always there | gone |
| Recording, two cameras, mute, sound on the film, long takes, torch lamp, webcam and hover controls | yes | nothing |

**Goes at the same time:** about 18,000 lines. **Stays:** the side sheet itself, until the watch app is decided. **No recording is touched either way.**

## Resume here (12-25, stopped for the owner's light pace)
Next step: read the emulator runs of `claude/free1-engine` d70e8f851b (runs 51813278578, 51813285134, 51813292252, 51813300849), fix, rebase, and push
as `claude/free1-engine-land-1` for the full suite. That branch has our file writer, painter, camera, screen and two-camera recorders and the screen
recorder's service, the old ones one tick away; none has run on a phone or emulator yet. After it: `RecordingService`. Small, after that: our fonts on the home-screen clock.
