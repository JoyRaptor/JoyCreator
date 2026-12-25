# REB-REMOTE: Rebuild Remote smaller

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Remote lets another phone or a browser watch and control the camera. It was kept for launch (10-28 ruling) but is
about 6,500 lines of FadCam's code with its own web server, login and streaming.

## Done when
- [x] A list of what Remote must keep (watch live, start/stop, torch, login with throttling) and what is cut.
- [ ] The kept abilities rebuilt in small Joy Creator classes, with a JVM test for login throttling and stream
      start/stop, and a Note 9 + browser check on the home Wi-Fi.
- [ ] Remote ring colours (decided 11-15: rings B) kept.
- [ ] STATE.md Remote row updated.

## Where it stands
- 12-10: options page for the owner's keep/cut calls published (`.claude/artifacts/REB-remote-options.html`); the
  rebuild waits for his picks (POINTS FR1-r).
- FREE-1 verdict "rebuild smaller" ([FREE-1](FREE-1_fadcam_inventory.md)). Files today: `streaming/`
  (`LiveM3U8Server`, `RemoteAuthManager`, `RemoteStreamManager`, `RemoteStreamService`, `LoginThrottle`, about
  4,600 lines) plus the Remote screens and web assets.
- FLD-e (a remote phone as a second camera) is a separate design that may reuse the rebuilt pieces.

## What is left
- [x] Keep/cut list (code read + owner's 10-28 ruling).
- [ ] Rebuild, one piece per session, old code removed piece by piece.

## Files and traps
- `streaming/*`, `services/RecordingService.java` (stream-and-save names and modes), web assets under `assets/web/`.
- Security: the login and throttling must stay at least as strict; never expose the stream without a password.

## Keep / cut list (code read 12-09)
Read by code only (no build, no phone), against `777579f8f`. Owner rulings that bind this list: 10-17 Remote is a launch
feature; 10-28 LAN Remote kept, FadCam's cloud/relay accounts gone (S19, see BOARD 10-28); 11-15 Remote Studio locked by
default with a pairing code, rings B. The card's must-keep: watch live, start/stop, torch, login with throttling.
Line counts are `wc -l` style counts of today's files. "Whole file" cuts are exact; "part" cuts are my estimate of what a rebuild drops.

### What Remote does today (abilities)
| Ability | Today's code | Call | Why |
|---|---|---|---|
| Watch live (HLS: `/live.m3u8`, `/init.mp4`, `/seg-N.m4s`, browser page) | `LiveM3U8Server` 1829 (playlist/init/fragment, lines 212-405), `RemoteStreamManager` 1765 (fragment ring buffer, lines 381-610), `assets/web` `HlsService.js` 402 | KEEP | Must-keep |
| Start / stop recording from the web page (`/recording/toggle`, pause, resume) | `LiveM3U8Server` lines 162-166, `RemoteStreamManager` 244-345, `RecordingService` hooks | KEEP toggle; CUT pause/resume | Must-keep is start/stop; pause is extra |
| Torch (`/torch/toggle`) | `LiveM3U8Server` line 160, `RemoteStreamManager` 944-966, `TorchService` 347 (shared with the app, stays) | KEEP | Must-keep |
| Login with throttling (`/auth/login`, pairing code, 5 free tries then 30 s doubling to 15 min) | `LoginThrottle` 46, `RemoteAuthManager` 338, `SessionToken` 92, `LiveM3U8Server` 1325-1465 | KEEP all of it, as strict or stricter | Must-keep; card trap: never serve without a password |
| Password change, auto-lock timeout, log-out-all (`/auth/changePassword`, `RemoteAuthManager` password + hash code) | `RemoteAuthManager` ~200 of 338, `LiveM3U8Server` 1466-1560, `RemoteFragment` rows ~900-940 | CUT | Pairing code alone is the 11-15 design; one secret, less code to get wrong |
| Camera switch (`/camera/switch`) | `LiveM3U8Server` line 184 | KEEP (small; a phone has two cameras and the page already shows it) | Owner call welcome, see questions |
| Zoom, exposure, mirror, AE lock, video codec, recording mode, stream quality, battery-warning config | `LiveM3U8Server` lines 168-192, web `DashboardViewModel.js` | CUT (one fixed stream quality) | Not on the must-keep list |
| Audio volume, alarms (ring/stop/schedule, 7 alarm mp3 files) | `AlarmService` 306 (stays if used elsewhere), `RemoteStreamManager` 968-1070, web alarm UI (~211 hits in page + view model) | CUT | Find-my-phone toy, not on the list |
| Battery and status readouts (`/status`: battery %, charging, uptime, recording state) | `RemoteStreamManager.getStatusJson` 626-935 (about 310 lines), `serveStatus` | KEEP a short status (recording, torch, battery %, camera); CUT the rest | Status is how the page knows start/stop state |
| Connected-client stats, event log, data usage, network health, segments, uptime sheets | `ClientMetrics` 130, `ClientEvent` 58, `NetworkHealth` 159, `NetworkMonitor` 283, 6 bottom sheets | CUT | Debug dashboards |
| Cloud / relay accounts, E2E, upload | already deleted by S19 (10-28); `StreamingModeMigration` 27 is the leftover | CUT leftover | Ruling: never bring back |
| File browsing / downloads of recordings over Remote | none found: no such endpoint in `LiveM3U8Server` (only the routes above plus static `/css /js /assets`) | n/a (nothing to cut) | |
| Remote screen on the phone (start server, address, copy link, pairing code) | `RemoteFragment` 1235 + `fragment_remote.xml` 837, `WatchRemoteFragment` 124 + layout 62 | KEEP, rebuilt smaller (ring colours B stay) | Must-keep shell |
| Foreground service, free port, notification | `RemoteStreamService` 482 | KEEP, slim | Needed to stay alive with screen off |
| Web page (index.html 5065, style.css 4527, 9 JS files about 2,900) | `assets/web/` | KEEP page, rebuild smaller | Browser side of watch/start/torch/login |
| Web `assets/avatar` (css/js/demo/readme, 1206), 2 server-room images, spare fonts | `assets/web/assets/avatar`, `images/`, `fonts/` | CUT unless the Avatar lead says the page uses it | Not Remote |

### Lines that would be cut
| Group | Lines | Basis |
|---|---|---|
| Whole files in `streaming/` (`NetworkMonitor`, `NetworkHealth`, `ClientMetrics`, `ClientEvent`, `StreamQuality`, `AuthResponse`, `StreamingModeMigration`) | 866 | exact |
| Whole bottom-sheet classes (client data, details, event logs, segments, battery info, quality preset, orientation, uptime) | 1,238 | exact |
| Whole layouts for those sheets and endpoint lists (9 files) | 978 | exact |
| Web `avatar/` folder | 1,206 | exact |
| Part: `LiveM3U8Server` 1829 down to about 600 | about 1,200 | estimate |
| Part: `RemoteStreamManager` 1765 down to about 600 | about 1,150 | estimate |
| Part: `RemoteStreamService` 482 down to about 250 | about 230 | estimate |
| Part: `RemoteAuthManager` 338 down to about 150 | about 190 | estimate |
| Part: `RemoteFragment` 1235 down to about 350, `fragment_remote.xml` 837 down to about 250 | about 1,470 | estimate |
| Part: web `index.html` and `style.css` (9,592 down to about 1,400) and JS (about 2,900 down to about 1,200) | about 9,900 | estimate |
| **Total** | **about 17,200** (exact 4,288 + estimated about 12,900); Java and XML only about 6,100 | |

Kept and rebuilt: about 1,950 Java + 250 layout + 2,600 web.

### What a small rebuild needs
Write, one piece per session, old class deleted when its replacement is proven:
1. `LoginThrottle` stays as is (46 lines, no Android). Add `PairingCode` (make/verify, constant-time compare) from `RemoteAuthManager`.
2. `RemoteSession` (token make/validate/revoke, in memory plus prefs) replacing the rest of `RemoteAuthManager` and `SessionToken`.
3. `RemoteRoutes` (plain Java: path + method to action, auth gate: every route except the login page and static files needs a valid token) so the gate is testable without NanoHTTPD.
4. `RemoteHttpServer` (NanoHTTPD shell, about 300 lines): login, status, torch, recording toggle, camera switch, playlist/init/segment, static files.
5. `FragmentRing` (the fragment/init-segment buffer pulled out of `RemoteStreamManager`) plus `RemoteControls` (thin calls into `RecordingService` and `TorchService`).
6. `RemoteStreamService` slimmed; `RemoteFragment` slimmed; one small web page.

JVM tests (card asks for login throttling and stream start/stop).
- `LoginThrottleTest` already exists (12-10 correction: it lives in `tools/jvm-harness/remotelock/`, not `app/src/test`)
  and passes 8/8 (`javac` LoginThrottle + the test, run on the PC 12-10). Note the real rule: the 5th miss already locks
  for 30 s (misses >= 5), doubling after, cap 15 min; a right code clears; addresses independent. Keep it when rebuilding.
- `RemoteRoutesTest`: no token gets 401 on every control and stream route (never exposed without a password); wrong code 401 and throttled with wait time; right code gets a token.
- `RemoteStreamStartStopTest`: toggle from stopped starts, from running stops; status shows the new state; init segment and fragments served only while running; ring drops oldest at its limit.
- Then the Note 9 + browser check on home Wi-Fi from the card.

### Questions for the owner
1. Drop password change and log-out-all so the pairing code is the only secret? (I say yes.)
2. Keep camera switch, or only watch/start-stop/torch? (I say keep, it is one route.)
3. Drop alarms, zoom, exposure and mirror from the web page? (I say yes; any wanted later is a new row.)
4. Web `avatar/` folder: the Avatar lead should confirm the page does not use it before it goes.
## Owner's picks (12-10)
Remote picks: mixed · A1 B1 C2 D2 E1 F2 G2 H2 I1 J2 K1

What that builds (owner's words condensed; the build follows this list, not the older keep/cut table where they differ):
- **Browser page (J2: picture fills the page, controls on a frosted strip).** A1 pairing code only; the code stays the same
  until "New code" is pressed and the browser remembers it; the lock-out stays. Record button = the new Capture's shared
  `RecordButton` (Joybot punched out of a circle; recording: happy, colours inverted, red pulsing glow); C2 pause/resume are
  part of it (a tap while recording opens Pause and Stop). D2 zoom by pinch or drag on the video. B1 camera picker = a row of
  small camera icons, one per lens, greyed except the active one, each marked front / wide / telephoto / ultra-wide where known.
  F2 alarm stays but lives with Joybot. E1 focus, exposure, mirror cut. G2 quality picker (Auto default, Low / High) in
  Joybot's panel, live view only. H2 status is read-only information (small mono text or thin band, no button shapes);
  full details (uptime, data sent, watchers, network) in Joybot's panel. Joybot's icon in the top corner right of the
  address and port; his panel holds quality, alarm, full status, camera setup as straight buttons plus the chat line
  ("Can I help you with any of this?"); he warns when storage fills fast or the battery trend looks bad. Background
  behind a picture that does not fill the screen: the trademark canvas wallpaper, not black.
- **Phone Remote screen (K1 one card; I1 debug panels cut).** The power ring turns Remote on, then becomes the readout:
  battery, storage and memory as arcs of that one ring. The same camera-icons row. Fleet view (extra phones popping up
  beside the ring) is NEW work: POINTS row REM-fleet, linked to FLD-e. Not built.
- **Floating helper overlay** (fadrec `FloatingControlsService` and its bubble): camera icons for its webcam bubble and the
  same record button: POINTS row REM-overlay.
- Honour: strings in `res/values` (browser page text in one place), hover label on every control, ON = solid cyan with
  cut-out icon, tick box for on/off, greys fade and colour guides, drawers never opaque, phone-first.
- FR1-r (the owner's four questions) is answered and off POINTS.
### Two more owner asks (12-10, via the coordinator) - they override "A1 code only / password cut"
- **Password stays available** (POINTS REM-pass): the pairing code is the default sign-in; a small "Use password instead" link on the sign-in page; setting or changing the password lives in Joybot's panel. The lock-out applies to BOTH code and password tries. Password stored as a salted hash, constant-time compare, never logged.
- **Trusted home network** (POINTS REM-trust): opt-in "Trust this Wi-Fi" in Joybot's panel, OFF by default, says in plain words that anyone on that Wi-Fi can then watch. Tied to the network name (SSID) and, when readable without a prompt, the gateway; turns itself off on any other network. The decision is made on the phone (opt-in AND network matches AND the request comes from the local network), never from a header the browser sends. Unknown network = not trusted, code required. Caveat: Android 8+ only gives the SSID with the location permission; without it the network is "unknown" and the feature stays off.
- Lens icons come from free1-screens' `LensRow` (distinct shapes: wide, telephoto, front as a phone with a person, fallback); the browser page draws its own matching icons.
## Progress 12-10 (REB-REMOTE worker, branch claude/reb-remote-20261210)
- [x] Browser page rebuilt: `assets/web/index.html`, `css/remote.css`, `js/strings.js` (every word, one place), `js/trend.js`, `js/remote.js`; old 276 KB page, its 8 scripts, avatar folder, spare fonts and the server-room picture removed. `HlsService.js` + `config.js` kept. Needs hls.js from a CDN as before (a Wi-Fi with no internet shows no picture: owed, bundle it).
- [x] Server: pairing code stays until New code and the session lasts 30 days (cookie Max-Age); password = salted PBKDF2 (`RemotePassword`), one lock-out for code and password (`RemoteLogin`), Trust this Wi-Fi decision on the phone (`RemoteTrust`, `RemoteTrustStore`), `/camera/list` (`RemoteLens`, `RemoteLensReader`), `/trust/set`. Old unsalted password hashes no longer match: set the password again.
- [x] Proof so far: JVM `remotelogin` 43/43 with 12 planted faults each caught (`tools/jvm-harness/run-remotelogin.sh`); `tools/check_remote_page.py` (words in one place, hover label on every control, 4 faults caught); `tools/remote-page-tests/run-trend.sh` 11/11 with 5 faults caught. Screens on a PC against a stand-in server (`tools/remote-page-tests/mock_server.py`): `tasks/screens/remote/` (before_ and after_).
- [ ] Not proven: the real stream and controls against the phone; Android build (cloud run owed); lens switching beyond front/back (the recorder only knows front and back, so ultra-wide/telephoto icons show but are not tappable, said in their hover text); "recordings untouched" by the quality picker (setStreamQuality was not audited); Trust this Wi-Fi on a real network (the Wi-Fi name needs the location permission); the owner's look.
- [ ] Assumed: "trademark canvas wallpaper" = the studio backdrop picture (`studio_backdrop_graffiti.jpg`). Owner to confirm.
- [ ] Phone Remote screen (K1, I1) and the floating overlay wait for free1-screens' `RecordButton` and `LensRow` to land on joy-creator (they are on `claude/capture-rebuild`, last seen 5ca1fa707, not cloud-built). Fleet view: REM-fleet, not built.

## Progress 12-10, stages 3 and 4 (branch claude/reb-remote-phone)
- [x] Stage 3 built: the phone Remote screen is one card (`ui/remote/RemoteCardFragment`, `RemoteRingView`, `RemoteRingArcs`), routed from `MainActivity` tab 2; the old `RemoteFragment` is no longer reached. Power ring, address + copy, pairing code + New code, the shared `LensRow` switched through `Lenses`, Trust this Wi-Fi tick box (location asked only at switch-on). Fleet not built (REM-fleet).
- [x] Stage 4 built: the floating helper has the shared `RecordButton` and the webcam bubble the shared `LensRow`.
- [x] Browser page: `/camera/list` and the lens tap go through `Lenses` (`POST /camera/switch {id}`).
- [x] Proof: JVM `remotering` 12 checks, 5 planted faults caught; `remotelogin` 46; cloud debug build 48652439242 and Studio suite 48652472711 (349 passed, 0 failed) on 11c688713.
- [x] Emulator check `capture_remote_card.sh`: BEFORE on joy-creator 1f3ef5422 = run 48663355962 (old screen: every new-card assertion FAILs, fail-first); AFTER on the branch = run 48666864116 (all PASS; three-arc ring, address, pairing code, lens row, Trust tick box, no location ask until ticked, then the plain-reason ask and the system ask, Deny leaves Trust off, ring turns Remote off). Shots in `tasks/screens/remote/` (before_phone_card_*, after_phone_card_*). Emulator only: not a phone.
- [ ] Not proven: the real Remote card on a phone (Note 9 shots-only entry 320-reb-remote-card queued in pending-any), the helper overlay (no check yet), Trust on a real network, the owner's look.

## Progress 12-10 evening, REM-pass and REM-overlay (branch claude/reb-remote-overlay)
- [x] REM-pass seen working: `remote_page_real.sh` (emulator run 48674407616, 19 PASS): the app's own server through an adb forward; the pairing code signs in, a wrong code is refused, a browser cannot set Trust (403), a password is set from Joybot's panel in a real Chrome, the "Use password instead" link then signs in with it, a wrong password is refused, the code still works. Shots `tasks/screens/remote/real_server_page_*`. No planted-fault run (it passed first time); the logic's fail-first is the JVM `remotelogin` suite (15 planted faults). Not on a phone or the owner's browser.
- [x] Found: `FloatingControlsService` is never started (the live helper is `AnnotationService`); the stage 4 record button there was invisible. Reverted it; the shared `RecordButton` now sits inside the live helper's start and stop tiles (`OverlayRecord`, pause tile stays).
- [x] REM-overlay seen on the emulator: the bar's start tile is the shared round record button where the green "Ready to capture screen" tile was (before/after `tasks/screens/remote/*overlay*`), a tap on it reaches the helper's start handler (a first build's tap did not: fixed 725c126fc), the webcam bubble shows the shared camera icons.
- [ ] REM-overlay not proven: the recording-state look (stop tile and pause tile) and a take actually starting: the screen-capture consent cannot pass on the emulator; needs a phone.

## 12-11 More phones: owner's picks, LOCKED (FLD-e + REM-fleet)
Picks line: `More phones picks: mixed · A3 B3 C2 D1 E3 F1 G2` with G changed by his own mock-up to **G4** (G2 + whole
tracks). Design page: [UI-Remote-fleet-and-second-camera-options](../design/UI-Remote-fleet-and-second-camera-options.html)
(opens on "Your picks", L4). No app code until the build is scheduled.
- **A3, join: found nearby, you say yes.** Phones on the same Wi-Fi with "Join as a camera" open show up by name; tap
  Let it join. His words: "automatically finding nearby phones is the best". (Joining still needs this phone's OK.)
- **B3 + C2, the fleet: every phone as its live picture tile** on the Remote screen.
- **D1: a camera-icon row under each phone** (the shared camera-icons row).
- **E3: tick who films.** One record button films on the ticked phones.
- **F1: each phone keeps its file at full quality and sends it after stop** (Wi-Fi only; kept until this phone has a
  whole copy).
- **G4, in Studio (his combined mock-up):** after recording, every angle arrives UNCUT on its own thin track, lined up by
  sound. The angle tiles play side by side on top; tap one while it plays to cut to it. A "Cut" lane below collects
  the cuts, with the sound running under it. One undo per cut. The originals are never trimmed: re-cut any time.
- **The switcher belongs to Studio, not the Remote screen.** It shows whenever the project holds a multi-angle take.

## 12-22 Old Remote against new (the owner's bar: clearly better, nothing lost)
**What the old one did well:** the address was in plain sight with Copy beside it; the numbers (battery, storage, memory,
clients) were all on one screen; the picture quality could be chosen on the phone.
**What was clumsy:** two screens of rows for one job; developer rows (endpoints, segments); four rows that opened a sheet
to say one number; the pairing code sat below the fold; the player came from the internet, so a Wi-Fi without internet
showed no picture; the lock could be switched off for good.

| Job | Old | New |
|---|---|---|
| Turn Remote on and read the address and the code | 1 tap, then a scroll down to the code | 1 tap, all on the first screen |
| See how full the phone is | read three tiles | one ring, three arcs |
| See who is watching | tap Clients (counted strangers too) | a line on the card and in the notice, nothing to tap |
| Turn it off from another app | open the app, find Remote, tap | Turn off in the notice |
| Shut every browser out | scroll, Log out all; the old code still let them back in | New code: every browser out, old code dead |
| Start filming from the browser | menu, then record | one tap on the round button |
| Change camera from the browser | menu, camera section, pick | one tap on its icon |
| Film on two phones | not possible | let it join, tick, one record button (REM-fleet) |

**Kept:** picture, record, pause, torch, zoom, camera change, quality, find my phone, password, status details, battery and
storage warnings. **Cut by the owner's picks (12-10):** focus, exposure and mirror in the browser, endpoint and segment
sheets. **Also gone, because they were unsafe or no page used them:** a browser choosing "watch only" (the take was then
not saved), the auto-lock timer, the alarm's sound files.

## 12-23 Landed (67d6c6470)
- Two phones and angles: emulator run 51258046062 (35/35). Attacks and live picture: 51248214515 (51/51). Card and browser page: 51208052106 (12 and 19). Takes with Remote off: 51235176161 and 51235176349 (one FAIL: the check gave up before the recorder had stopped on a full phone). Suites: 51242849543. All ran before the last merges; the landed code itself was built, not run again.
- A take whose microphone gave nothing left the browser waiting for ever (run 51242848106); fixed, proven with that take's own pieces in a browser. Sound that comes back in the middle is proven by unit test only.
- Owed: a real phone with a real browser; Trust on a secured Wi-Fi; two real phones; lining up by sound.
- Remote is plain HTTP: someone who can listen in on the Wi-Fi could read what is sent.

## 12-23 The Note 9 over USB, and the slow start
- **A real phone with a real browser** (queue `1293-remote-real-phone-r4-note9`, `tools/phone-checks/remote_browser.js`, Edge
  on this PC through a forwarded USB port, code from the card): refused without the code, signs in, Record starts the phone
  0.4 s after the tap, live picture and sound, Stop, the take plays 24 s with its sound, sign-out and Remote off shut the
  browser out, no crash. **The picture, in daylight (9:50 am, build 7ef8da8db, volume 0, 25 of 25):** real in the browser
  (brightness 136 of 255, moving, 29 a second) and in the take (131), sound in both, **4.5 s from the tap** (9.1 s before the
  fix below). No picture kept, only numbers.
- Three tries before it found two faults, both fixed: the server sent Content-Length twice (d90f25ff3), and the code box
  showed before it worked, so a code typed on a slow Wi-Fi was lost (6c65cfdf8).
- **The slow start** (9.1 s from Record to a picture on the Note 9): about 3 s are the camera, 5 s were the page waiting for two
  of the file's two-second pieces, up to 1 s its asking once a second. Now `LiveCutter` cuts the camera's film again, in
  memory, into half-second pieces for browsers (the first a quarter); the take's file is written as before. The page begins with
  the first piece, says "Starting the camera" from the tap on, and rides out a lost answer.
  Emulator, from the camera's first film to a picture: old 5.3 to 6.1 s (run 51304731810), new 1.3 to 1.7 s, then 8.0 s of
  film in 8 s (run 51301882163); somebody joining mid-take 0.3 s. Attack walk again 51/51 (51301978690).
- Under 3 s in all is **not** reached on the Note 9: its camera alone takes about 3 s, in the recorder's own start-up.

## 12-23 The camera phone froze when asked to let another in
- `capture_fleet_two_phones` (phone33) stopped passing: on newer code "JoinCameraActivity is not responding" as the question
  "Let it in?" opened (51308717553, 51314924412, 51325410489, 51330552200). Its glass blurs the screen behind it, and the live
  picture behind made that anew for every frame: 4 to 9 s a frame there, in the versions that still passed too.
- Fix: the picture rests while the question is up (it is dimmed to 12% then anyway) and moves again after; a running take's
  picture is left alone. With it the newest code joins 2 of 2 (51334130552, 51334215446), slow frames there under 3.3 s.
  Also fixed: leaving with the question open left the picture dim on return.
- On a real phone the join screen is light: Note 9, camera on, 652 frames in 20 s, 99% under 17 ms, no freeze (queue 1295,
  build 7ef8da8db). One phone, nobody joining: the question itself over the live picture is not timed there.
- Not explained: why versions up to 828b797d28 joined 7 of 7, the next one (4a9a985f45) once, barely, and later ones 0 of 6. Nothing changed in between runs on this screen.
- Still red now and then on that slow pair of emulators, in old and new code alike: Studio's picture black at the start, when
  paused after a cut, or after an undo. Not looked into; not known on a phone. And "out of reach after leaving" looks after
  4 s, sometimes too soon (strangers were still refused).

## 12-25 Adding a phone: both phones confirm the number
- Both owners are asked whether the number is the same; the camera is added once both said yes, in either order, within a minute
  (`FleetJoin`, tests `run-fleet.sh`). Earlier versions can still join.
- **Known limit:** if the filming phone's owner leaves in the very instant after both yeses, or the camera's name changes within that
  minute, the camera may list a phone that did not add it. That entry lets nobody in. It goes with **Forget the phones I let in**, or
  when that phone is added again. If the same two phones had joined before, that older joining stops and the camera must be added again.

## Owed: checks only the owner can do (steps, 12-23)
These need Wi-Fi, and for the second and third a second phone. Where a step goes differently, that is the finding: say which step.

**A. Remote over real Wi-Fi, and Trust (one phone, one computer or tablet; REM-trust)**
1. Put the phone and the computer on your home Wi-Fi, the one with a password. On the phone: lobby, **Remote**, tap the ring.
2. On the computer, open a browser and type the address the card shows, with `http://`. It should ask for a code.
3. Type the pairing code from the card. Tap the record button on the page, wait for the picture, tap the speaker to hear it, then tap the
   record button again and **Stop**. Look in the Library: the recording should be there, with its sound.
4. On the phone, tick **Trust this Wi-Fi**. Android asks for location: allow it (it is only used to read the Wi-Fi's name), then
   **Trust it**.
5. On the computer, open the address in a private window. It should open without a code.
6. On the phone, change to another Wi-Fi (a phone hotspot will do) and open Remote again. **Trust this Wi-Fi** should have unticked itself.
   Go back to the first Wi-Fi: it should stay off until you tick it.
7. Tap the ring to turn Remote off.

**B. Two phones filming together (REM-fleet)**
1. Both phones on the same Wi-Fi, both with this version. On the second phone: **Remote**, **Join as a camera**. Leave that screen open.
2. On the first phone: **Remote**, **Add a phone**. The second phone should appear by name. Tap **Let it join**.
   If it does not appear, type the number the second phone shows.
3. Both phones show a number and ask about it. If they match, tap **Yes** on the first phone and **Let it in** on the second, in
   either order, within a minute. Its live picture should appear on the first.
4. Tick both phones and tap the one record button. Film about a minute. **Clap once, loudly, near the start**, where both can hear and see it.
5. Tap stop. The second phone says it is putting the take away, and its recording comes over to the first.

**C. The angles in Studio (FLD-e; carries on from B)**
1. Tap **Cut the angles in Studio**. Both recordings should be there whole, one under the other.
2. Play from before the clap. The clap should look and sound like **one** moment in both angles. If it is early or late, say by how much.
3. While it plays, tap the other angle: the film cuts to it. Tap **Undo** once: only that cut goes away.
