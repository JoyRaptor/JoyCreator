# Joy Portal: the build spec

**If you have no other context, this page is enough to carry on.** Joy Portal is a room in Joy Creator: one window into all of the owner's devices. Fuller design history is in the owner's notes ("Joy Portal - one window into all my devices"); where they differ, the later owner decision wins. Update the Status table in the same commit as the work.

## Working rules
- Branch `joy-portal`, worktree `C:/Temp/joy-portal`. Never work in the main Joy Creator folder. No pull request or merge into `joy-creator` without the owner's yes.
- PUBLIC repository. No real names, emails, device serials, home addresses. `ui/art/` is public with the owner's yes, 2026-12-25.
- Commit only your own paths. `git push origin joy-portal`, never force. Build output: `CARGO_TARGET_DIR=C:/Temp/portal-target`, one build at a time per crate; the disk is nearly full.
- Never uninstall the app or clear its data on a phone. No Windows drivers, firewall ports or system settings without the owner's yes.
- Tests must not send real keys, move the real pointer or replace the real clipboard while the owner may be at the computer. Mark those `#[ignore]`.
- Say plainly what was not tried on real devices. "Built" and "works" are different words.
- Do not run `crates/trust/tests/windows.rs`: it has a clean-up fault in the real Windows key store. Find the cause first.
- Usage: the owner allowed about 5% of the weekly limit for the first night (start 92%, stop at 97%).

## Shape
| Part | Where | What |
|---|---|---|
| Contract and engine groundwork | `portal/crates/{contract,link,pretend,trust,pen-test}` | From the Surface. Messages, pairing, pretend device. Read `CONTRACT.md` first |
| Engine | `portal/crates/engine` | One Rust library: iroh connection, pairing, files, clips. Used by both apps. Draws nothing |
| Windows abilities | `portal/crates/win-host` | Pointer, keys, scroll, volume, media, clipboard, program in front, folders, small pictures |
| Android door | `portal/crates/android` | JNI wrapper of the engine, arm64 only, 16 KB aligned |
| Phone room | `app/src/main/java/cc/joycreator/portal` | One activity holding a WebView that shows `portal/ui`, plus Share, notifications, keep-alive |
| Look | `portal/ui` | The owner's mixer: seven screens and the settings page. `default-look.json` is the default |
| Windows app | `portal/windows` | Tray icon and a small window: device tiles, drop files, progress, omniclip |

**Why a WebView for the room:** the approved look is already drawn there and becomes the real settings page. Pen drawing can move to a native surface later if delay shows.

## The bridge (both apps, same JSON)
The page calls `portal.cmd(name, args)` and gets a promise; the app calls `portal.on(name, data)`. Rust: `Engine::command(&self, json: &str) -> String` and an event callback taking a JSON string. Replies are `{"ok":true,"data":…}` or `{"ok":false,"error":"plain words"}`.

| Command | Args | Data |
|---|---|---|
| `devices` | | `[{id,name,kind:"phone|computer",state:"online|asleep|offline",path:"direct|relay|none",mine}]` |
| `pair_open` | | `{ticket, qr}`: the waiting side shows it |
| `pair_join` | `{ticket}` | `{}`: then both get event `pair_number` |
| `pair_answer` | `{yes}` | `{}` |
| `forget` | `{id}` | `{}` |
| `send_files` | `{to, paths[]}` | `{job}` |
| `cancel` | `{job}` | `{}` |
| `receive_folder` | `{path?}` | `{path}` |
| `input` | `{to, ev:[…]}` | none. `{t:"move",dx,dy}` `{t:"button",b,down}` `{t:"scroll",dx,dy}` `{t:"key",k,down}` `{t:"text",s}` |
| `media` | `{to, do:"play|next|prev|mute", volume?}` | `{title,artist,playing,volume}` |
| `clips` / `clip_use` | `{id}` | `[{id,kind,preview,at,on:[device]}]` |
| `browse` | `{to, path}` | `{path, items:[{name,dir,size,at,thumb?}]}` |
| `just_now` | `{to}` | same items |
| `fetch` | `{from, paths[]}` | `{job}` |

Events: `devices`, `pair_number {number,name}`, `paired {id}`, `job {job,name,done,total,state:"waiting|moving|done|failed",dir}`, `clips`, `focus {id,app,title}`, `media`, `error {text}`.

## Decided by the owner
- Pairing shows the same number on both devices. No questions asked for files between paired devices.
- Newest copy anywhere is what pastes. One list, no duplicates, ordered by time: the omniclip.
- Drawers: Sound, Computers, Files, Omniclip, Controls, Agents. Default Slides open. Drawers share space with the touchpad, never cover it, can be pulled to size and remember it. Left and right hand setting.
- Three ways in: Beside (touchpad), Inside (live screen), Browse (just now). The main area is a slot.
- Tap a computer to jump to it: pointer, keyboard, files and clipboard follow. Hold to arrange. Edge hopping is a switch.
- Pen: pressure, tilt, side button. Every point numbered and in order. The heart of the product.
- Controllers: made by the user, presets offered, shift with the program in front, never change while a finger is down. Sticks smooth, 4 or 8 way. Tap, hold, let-go steps, turbo, sticky, sets.
- Every style option stays in the app; looks export and import. Joybot runs settings, top right.
- Lines and flashes only show what is truly in control or truly changed.
- Files: Share from the phone; drag onto a device's picture on the computer. Resume after a cut. Wait if asleep. Land where he chooses.
- A Mac later. Windows first.

## Careful defaults until the owner answers
A yes on both devices when pairing. A new device may only send files until marked as his own. Browsing only allowed folders, read only. Relay address is a setting (iroh's free relays are for hobby use).

## Jobs, in order
| # | Job | Done when | Who |
|---|---|---|---|
| 1 | Bring in the Surface code | merged, tests run here, trust fault found | lead |
| 2 | Engine: connect, pair, send files both ways, resume | two engines on one PC pass a 1 GB file with a cut in the middle, same checksum | lead |
| 3 | `win-host` | unit tests pass; ignored tests listed for a person | Sonnet |
| 4 | Phone room shell: WebView, bridge, Share, entry | app builds; room opens and shows the look | Sonnet |
| 5 | Windows app: tray, window, drop | builds; dropping calls `send_files`; works on a stub engine | Sonnet |
| 6 | Android door: engine in the app | arm64 library loads in the room | Sonnet, after 2 |
| 7 | **First goal:** drop on Windows, lands on phone, and back | done between the Samsung and a real phone | lead |
| 8 | Touchpad, keys, media live | the Trackpad and Sound screens move the PC | Sonnet |
| 9 | Omniclip | copy on one, paste on the other, no duplicates | Sonnet |
| 10 | Files and Just now drawers | allowed folders browse, fetch works | Haiku |
| 11 | Program in front, controller layouts, runner | layout shifts with Krita and ZBrush | Sonnet |
| 12 | Pen proof, then pen lane | pressure and tilt draw in Krita | lead, owner tries |
| 13 | Live screen proof, then lane | numbers for delay and load | lead |
| 14 | Edge hopping; agents drawer; phone file picker | after 7 to 11 | later |
| 15 | Remote PC in a window on another PC (owner, 2026-12-25) | after 13: far screen in the Windows app, pointer and keys go through |
| 16 | Drop into the far screen | far side finds the folder under the point (Explorer window, folder icon, desktop) and the file lands there; if unsure, a window shows the path to confirm or change first. Never guess, never overwrite |
| 17 | Pen on that window | the PC's own pen sends pressure, tilt and button through the same pen lane as the phone |
| 18 | Wake a computer | a paired device awake on the same home network sends the wake signal, asked from anywhere; prove sleep first, fully off second; no system setting changed without the owner's yes |
| 19 | Clean typing and dictation (owner, 2026-12-26; HIGH, comes with job 8) | the phone composes in its own text box; ONLY committed text goes out, never composing text. A later correction of words already sent replaces exactly that range, and only while nothing else changed that field; otherwise leave it alone. Test with a scripted keyboard that revises its guess a dozen times: the computer receives one clean sentence. Then by voice on a real phone. Same promise from a PC to a phone |
| 20 | Text field tapped on the PC opens the phone keyboard | UI Automation focus tells "editable" or "password"; small new contract message; never the field's contents |
| 21 | Messages: see and reply on the PC | Android notification access plus the notification's own reply action; owner chooses which apps; text is private, never logged or kept; off until `mine` |
| 22 | Phone in a window on the PC | MediaProjection (asks every time) for the picture, an accessibility service for touch and text (separate consent, explain plainly; check store rules first). Type or dictate from the PC into it |
| 23 | Every device shows its own wallpaper or home | PCs read their own. Android may block reading it: let the owner pick a picture once. Preview small, only to `mine` devices |
| 24 | Bluetooth link | pointer, keys and text only, chosen by itself when no better link exists; its own proof first |
| 25 | Syncthing shown in Portal (owner said yes, 2026-12-26; AFTER the pen, his voice test and the PC window) | Portal does not contain or replace Syncthing. It reads the one already installed through its local interface: up to date, files waiting, paused, two versions clash; pause and resume. Its key is read with the owner's OK, never logged or sent to another device. Computers first; which phone app he has is unchecked. Never change its folders or settings |
| 26 | "Always send" folders (same yes, same place in line) | one way, new files only, chosen folder to chosen device, by our own engine: new screenshots or finished drawings arrive by themselves. Never deletes, never overwrites (a second name instead), waits for Wi-Fi if he says so, skips half-written files. Two-way sync stays with Syncthing |

## Status
| # | State |
|---|---|
| 1 | In, 11aa228deb. Built on the Samsung: all tests of contract, link, pretend and pen-test pass, trust's own library tests pass, clippy clean. `crates/trust/tests/windows.rs` is still not to be run. Likely cause of its fault, unproven: when a test fails, the second copy it started is not stopped before the clean-up, so that copy can write its entries again. Fix: a guard that kills and waits first |
| 3 | Built, 0fb524f8fd. 18 tests pass. Seven ignored tests (pointer, keys, typing, volume, media, clipboard, program switches) have never been run for real |
| 4 | Built on a pretend engine, 1f34884756 and f9c11d1071. 7 bridge tests pass; the app builds in the cloud. Tried on the Note 9 (build fbfed4663): opens from the lobby, the whole look draws, the drawer closes on a tap, Orbit pad with the 3D robot runs, back returns to the lobby, no crash. Share, rotation and the feel in the hand are untried. The room still opens as the design page with its option trays; in use it should open full screen, with the trays behind Joybot. Builds before the art was added lack fonts and pictures. Opened by a new "Portal" word on the lobby's bottom row. **Gap:** nothing keeps a transfer alive after Share closes; needs a foreground service with job 6 |
| 2 | `portal/crates/net` built, 8e1da06e3f: 13 tests pass, including pairing and then a file, on one PC. 1 GiB in 9.6 to 13 s; cut twice, resumed at 303 and 610 MB. Android library builds. Untried: phones, two machines, real Wi-Fi, home discovery, relays, full disk. Open: input once waited 170 ms behind a lagging disk. `crates/engine` BUILT (97956c1c13): 8 tests pass on one PC, builds for Android; keys stay under 8 ms behind a 1 GiB file; not built: pen, edge hopping, picture and file clips, folder fetch. Its README lists what the shells must do. API: `Engine::start(Config, on_event)`, `command(json)`, `stop()`, and a `Host` trait for what each computer can do |
| pen | `crates/pen` built (f9adf4f033), not wired in. On its own window: every point arrived, pressure, tilt, turn, button and eraser exact, place within 0.53 px; delay median 1.5 ms, 99th 50 ms, worst 83 ms (find the cause of that tail). Untried: real pen, Krita, ZBrush, several screens. The old `pen-test` misplaces screens left of or above the main one |
| far | `two_ends` with `JOYPORTAL_FAR=1` runs without a window and uses the free public relays. Two processes on the Samsung paired and passed 50 MB intact, by the direct path; the relay path itself is unproven. The Surface's desktop is locked, so its first test uses this; it builds it itself. Its owner must say yes in that session, and compare the number |
| REAL | 2026-12-26 00:40, Samsung laptop on home Wi-Fi (`two_ends`, far mode) and Note 9 on weak 4G (build 7b7400778): paired first try, same number, 1.6 s, relay first then DIRECT. To phone: 1, 8, 1, 10 MB, all hashes match, one cut and resumed; 10 MB in 23 s. From phone by Share with the app left: moved in the background with its notification; cut at 6,750,208 bytes, resumed from exactly there after Portal was reopened, hash matches. No crash |
| gaps | From that test: (1) after a cut, a phone with Portal closed does not come back by itself; it must be reopened. (2) phone to PC only about 60 to 100 KB/s, cause unknown (weak 4G, or us). (3) the first screen still waits on "Is it yours?" after pairing, fine. (4) the page asks for one missing asset at start. (5) the Windows app itself has not met the phone yet, only `two_ends` has |
| apps | Windows app on the real engine, 928b73fcc1; phone room, service and first screen, 7b7400778. Not tried: a real mouse drag, real pointer and keys, home discovery, QR scan |
| surface | The locked Surface has the steps and the file (run 51903052531, commit 833aa0d7e0, sha256 fe15a934...e7cd). It waits for the owner's yes in its own chat. Google Messages is the first messaging app for job 21 |
| screen | `crates/screen` proof (4bdc2dd710), not wired in. Change to decoded picture on this laptop, no network: 1080p median 41 ms, worst 54; full size 45, worst 60 (p95 64 in other runs). 33 to 51 pictures a second, light load, nothing sent when still. So the 40 ms target is for the pen's own path and a line drawn at once on the phone; the far picture itself will be later than that. Hide is possible without a driver as a curtain only (its README lists the risks). Lock untried. Lane 3 needs its messages written into the contract: start and stop, pieces, key frame request, link report, pointer, a "see screen" right, hide and lock |
| lessons | (1) Two houses: the number must stay up long enough for one person to compare two chats; about 90 s was too short. Show the time left and renew in one tap, without weakening the check. (2) Windows shows a firewall question for each new copy of the program ("Windows Security") and blocks incoming calls until answered. Portal connected DIRECTLY all the same (laptop to 4G phone). So the Windows app should explain it beforehand and work whichever way he answers; home discovery with the block on is untested |
| TWO HOUSES | 2026-12-26 01:07, Samsung laptop and the Surface in another home, both `two_ends` far mode, owner compared the number himself: DIRECT. 1 MB and 50 MB each way, all four hashes match. Laptop to Surface 400 KB/s where the line gives 740; Surface to laptop about 250 KB/s (its line unmeasured). Cut at 18,350,080 bytes, came back by itself in 10 s over the relay, then direct, resumed from there. Speed is handed to the net job. Not tried: a break on the Surface's side, long relay use, 1 GB, sleep |
| worktree | Several agents share this folder. Never `git pull --autostash` or `git stash`: it hid one agent's edits (restored). Commit own paths, fetch, push only when it fast-forwards |
| BOTH APPS | 2026-12-26 01:26, the real Windows app (test data, `JOYPORTAL_DRY=1`) and the Note 9 on 4G (build 67609fe4c6): paired, own device on both, 5 MB sent in 11 s, then by real touches: trackpad swipe, tap, Left button, and typed text arrived ONCE as one clean sentence, then Enter. `JOYPORTAL_DRY_DETAIL=1` writes made-up input in full, for tests only. Not tried: his voice, the real pointer, two fingers, volume. To fix: the typing screen's default grey buttons cannot be read; the page title ran under Joybot (fix in ui/app.js, not yet seen on the phone) |
| OWNER TRIED IT | 2026-12-26 02:08, by hand, Note 9 (on 4G) and the real Windows app: "all works!" Paired himself, dragged a picture onto the phone and it landed, trackpad, tap and hold to select, two-finger scroll. **Voice: an intentional stammer arrived "exactly right", once.** Complaint: "mouse was laggy" (the phone was on mobile data, so every move went out through the internet; also no merging yet) |
| caret | Owner's wish: on his Note 20's Samsung keyboard, hold and drag on the space bar moves the text cursor; it should move the cursor on the far device. Design: no need to send typing live. Words still go only when settled; CARET MOVES go at once, as arrow keys (with selection if held). The box must keep the last sent text, or a neutral run of characters, because an empty box gives the keyboard nothing to move through; never send that filler. Hold caret moves while words are unsettled. See how the Samsung keyboard reports it (selection change or arrow keys) on the Note 20 |
| lag, by hand | 2026-12-26 02:20, Note 9 and Samsung on the same Wi-Fi: "still laggy". Measured: page 52 frames a second, but moves left the phone 31 a second, 1 gap in 10 over 65 ms, because each move waited for its answer. Trial without waiting: 57 a second, 23 ms; owner: "better, still somewhat stutter but much more consistent and responsive". Built in as f4873371a2 (up to 6 moves unanswered, a click waits for all before it; drawing every other frame while controlling). Phone was also overheated by Play Store updates. Left to try: datagrams for movement, smoothing on the computer |
| speed, lab only | Net agent done: file speed as a share of the link, before to now: good Wi-Fi 76 to 93, poor Wi-Fi 9 to 89, 4G 29 to 80-90, awful 22 to 66-73. Pointer delay NOT better alone, and worse while a file moves (poor Wi-Fi median 41 to 74 ms, 4G 85 to 111). Not tried on real devices. Needs: Windows `Host::field()`, Android `network_changed`, contract `MediaWatch`/`MediaNow` (proposed) |
| drawers | ab06abda3b: typing screen in the owner's look, Omniclip, Files, Just now, Sound. Emulator and mock engine only. Needs from engine: `clip_use {id,to}` (now types the text), full clip text, folder fetch, resume of a cut fetch, remote title and volume. PortalRulesTest 7/7 when rerun with all its libraries |
| OWNER'S ORDER | 2026-12-26 03:10, before bed: "i told the designer to desighn. you and it build it to completion. - get the screens and all the hard stuff working too!" then "you can use upto 98% of usage . get bothe pc and mobile fullt built out". PC look, SUPERSEDED note: Edge plus Map was only advice. Weekly usage stops at 98%. New builds f4873371a2 (phone) and the matching Windows app are installed and found each other |
| overnight split | A: contract, net, engine, screen, pen, win-host (live screen lane first, then pen lane, clip_use, media). B: portal/windows (Shelf first, then the far screen, then Edge and Halo as options). C: phone app and portal/ui (screen viewer, pen, needs of the drawers). Designer: `Joy Portal demos/pc` only. Nobody edits another's folders |
| phone 159b45f9c | 2026-12-26 03:35, Note 9 on Wi-Fi against the Windows app in dry mode: new typing screen good; space bar held and dragged on the Samsung keyboard sends arrow keys (12 for one drag); Files browses and fetches, 3 MB, hash matches; Omniclip opens. Contract 1.2 (live screen and pen shapes) is 064ed65afc |
| PC LOOK, HIS PICK | 2026-12-26 03:09, to the designer: "I'm going to go with shelf ... let's have the default be shelf with Edge and Halo being options." Map "as a sub option to help with cursor". Loves the animation when crossing between computers. Omniclip and Omniplay: rows or squares, one gray button; a tiny colored dot per device that holds a clip, pin and trash. Joybot shows lost and found connections, about 20 lines each. Then: "finish the app!" Full list and codes: `Joy Portal demos/pc/HANDOFF.md`. Ready window files: `pc/app/ui` |
| LIVE SCREEN | 2026-12-26 04:08: the Samsung's real screen shown live on the Note 9 over Wi-Fi (phone ca08ed13a, Windows f69d267d4b in dry mode). Taps land exactly on the far pixel; about 38 pictures a second with something moving; portrait and turned. First opening once said "It stopped." without a reason, the second worked: with the phone builder. Delay not measured. Untried: 4G, pen, real clicks, hide, lock, two screens |
| engine 1.4 | 0606e6b501, fake screens and pen only: pen lane, hide, way out, lock after, folder and resumed fetch, clip pin, undo, clip_use, media report, drop into a far folder. Datagrams for movement not tried |
| Windows | Shelf page 33b9d6860c on the real engine, seen with the real phone. Far screen window f69d267d4b, tried between two dry copies on one PC |
| MORNING STATE | 2026-12-26 04:35. In place for the owner: phone 3fd398088c, Windows a4ecea9339 (`C:/+Projects/Joy Portal app`, previous exe kept beside it). Tried on the real phone with the dry copy: live screen opens the first time, also through a relay; a folder with a folder inside arrives whole; clip_use sets the PC's clipboard; Omniclip shows real clips. The Note 9 is held by joy-portal and its queue stopped (STOP-note9) so the regular build does not replace this one: release and restart when he is done |
| still open | By his hand: real pen, hide, lock, drag out, second PC. To build: Halo (needs a mouse hook, left out), crossing between computers, Omniplay history, real wallpapers, end one watch without unpairing, clip_text in the PC page, sound tried on the phone, texts (21) and phone in a window (22), jobs 18, 24 to 26; datagrams for movement |
| 05:10 update | 9052ac77e4 (contract 1.6) on both the owner's devices, replaces MORNING STATE's versions: watch ends with Stop and stays paired, own PC wallpaper (seen working), crossing (off, hooks only while on), texts to the PC (off, needs his notification access and ticked apps), firewall note no longer blocks. Lead read the text listener and the hooks: nothing logged, only ticked apps. Crossing, texts, Stop and wallpapers on a phone are untried on real devices. Android neither sends nor shows wallpapers yet |
| OWNER'S SECOND LOOK | 2026-12-26 morning, on 9052ac77e4. Likes the PC look. Asked: graffiti wall as one slider; How it opens as small drawings (Shelf, Edge, Halo); no Change button, the folder path is a link in the theme's gradient; screenshots must reach the omniclip (only text was ever offered); the phone's own home wallpaper on its picture; text copied on the phone (YouTube) must reach the omniclip; the phone still shows the plain pages: "Whole room" is the designed home and must become the first screen, tapping the big title goes up a level. Two builders on it: engine and Windows, phone. Halo opens by a shortcut key, so no mouse hook |
| Omniclip colors (owner, 2026-12-26) | Long copies: type shrinks in steps to fit, then about 6 lines, a fade and "Read all". Every device has its own gradient, the one nearest its wallpaper's main hue, no two alike, leftovers go to the rest; the engine decides so all devices agree. A copy's text wears the gradient of the device it was copied on. All gradients blend like light (OKLCH), never gray in the middle |
| ONE BRIDGE (owner, 2026-12-26; NEXT after the running builders, before 22) | "If you own both of them, they should act like one device, completely bridged", at the library too. **Found by the lead in the code:** the lasting key and rights are sound, redial goes on by itself (0.5 to 30 s), direct proven between two houses and 4G to Wi-Fi. Gaps: (a) `net` uses `presets::Minimal`, no look-up, and `peers.json` holds the address from the pairing ticket, so a device whose nearest relay changed (travel) may not be found; (b) the phone's engine stops when the room closes and nothing moves; (c) pairing is one to one, devices do not introduce each other; (d) no Bluetooth. **Build:** (a) own devices tell each other their present addresses and relay at each connection and change, kept on disk, and a caller tries EVERY relay of the configured set, so no look-up server and nothing new published; prove with a test where the relay changed while both were apart; (b) a "Stay connected" switch on the phone with one quiet notice, battery measured on the Note 9 before it is on by default; start with Windows stays his switch; (c) devices marked own introduce each other, signed by the one that vouches, shown on both, and "Forget everywhere" works for a lost device; attack tests, lead reviews before it ships; (d) Bluetooth (24) remembers the paired partner. Wi-Fi passwords are never copied. Untested: a public network that hides devices from each other or blocks UDP (relay over 443 should carry it) |
| 18, 25 parts | 2b349b59e2: crates `wake` and `syncthing`, 9 tests pass, NOT wired into the engine or any page. Nothing real was woken and no real Syncthing was read. `wake::check` on the Samsung says its Wi-Fi adapter may not wake it: a Windows setting only the owner changes |
| Phone, second look | 09d46eedfc, adcc434b05, b49cc2d5c4: the designed UI is the whole app, connection screen when nothing is paired; three ways to add a copy; pictures; device colors; "Stay connected", off. 30 UI and 52 Java tests pass, NOTHING of it tried on a real phone. **Before Stay connected is recommended** the engine must rest: today a 4 s keep-alive per device, redial every 0.5 to 30 s and 50 to 100 ms loops keep a phone awake. Belongs to ONE BRIDGE (b): sleep until something happens, long keep-alive while idle in the background, redial on network change and then rarely, measured on the Note 9 |
| Who does what | Designer session: the look and motion of Halo and Edge, the three drawings for "How it opens", then the crossing animation and Omniplay's look. Engine and Windows builder: Halo's window, shortcut, Edge's line, bridge. The owner is also asking the Joy Creator operator to help with Joybot |
| Joybot in Portal | Being worked out by an agent of the Joy Creator operator, at the owner's wish: `portal/JOYBOT.md` and `portal/joybot-options.html` on branch claude/joybot-portal-design. Portal's builders leave Joybot's part alone until the owner has chosen, then take those files over |
| Halo | The designer's finished Halo, the three drawings and power icons are accepted and being lifted. Opens by Ctrl+Alt+J. The owner's own idea was to pause while dragging: asked him, a switch "Pause to open", off at first, awaits his answer |
| ONE DESIGNER (owner, 2026-12-26) | Building and designing are split. The designer session owns `portal/ui`, `portal/ui-test` and the look of both sides, audits the phone against the original vision, writes `portal/LOOK.md` and fixes, screen by screen. Builders do not edit those paths and add no look of their own. Against clutter: fewer things, clear shapes, room around them; computers as pictures in a lineup, away and asleep at its edges, never a list |
| next wave | (a) typing screen in the owner's look, then Omniclip, Files, Just now and volume real in the room (jobs 9, 10); (b) net: speed, input merging, `FieldNow` (contract 1.1), then speed test again; (c) after the owner's PC pick: the Edge or other window; (d) lane 3 messages and the live screen; (e) pen lane into the engine and room |
| now | In progress 2026-12-26, one agent each: (a) Windows app and (b, c) phone room, service and full screen use. Also (12) `crates/pen` and (13) `crates/screen` proof, each its own crate, not wired in yet. Plan: (a) Windows app uses it in `make_engine`, with `win-host` as its `Host`; (b) `crates/android` JNI, Keystore-backed vault, multicast lock for home discovery, foreground service so sends survive leaving Share; (c) room opens full screen, trays behind Joybot; (d) first goal on the Note 9: take the phone with `phone.ps1 claim`, or queue with `phone-queue-add.ps1`. A queue script must treat `install skipped` as success, or the runner stops |
| 5 | Built on a stub engine, 4826bd85cc. 6 tests pass. A real drag, the tray menu, the pickers and start-with-Windows are untried; the QR is a placeholder. Swap the engine in `make_engine`, `src/engine.rs` |
| others | Not started |

## The bar for "finished" (goal set by the owner, 2026-12-25; numbers are proposals)
Pair in under a minute unaided. A photo lands within 2 s at home, 20 of 20. A 5 GB file survives a closed lid, a restart and a network change. Copy here, paste there within 1 s, 20 of 20. Pen under 40 ms at home with true pressure and tilt in Krita and ZBrush, every point in order through forced drops, and the owner would choose to draw with it. Controls follow the program within half a second, never under a finger. Hardly any processor use when idle; 1% battery or less per hour with the screen off. Pairing and encryption checked by someone outside. The owner stops using the apps it replaces for two weeks. The full goal is in the owner's notes: "Joy Portal - the review we are building toward".

## Notes for job 18 (wake), 2026-12-25
StarDesk uses Wake-on-LAN with a helper device (Android or PC) awake on the same LAN, and claims wake from shutdown; needs firmware WOL, the adapter allowed to wake, start with Windows (stardesk.net/blog/how-to-set-remote-power-on-with-stardesk.html). The build laptop is Wi-Fi only, S0 standby (network connected), Wake on Magic Packet enabled, but the Wi-Fi card is not in `powercfg /devicequery wake_armed`. Try first: does Portal stay reachable in S0 with no magic packet at all? Then magic packet from sleep, hibernate, off. Changing any of these settings needs the owner's yes.

## Notes for the live screen and remote window (jobs 13, 15 to 17), 2026-12-26
From another open project's plan (github.com/roomler/roomler-ai, docs/plans/stardesk-teardown-program.md). Its claims are unchecked by us; ideas only, no code copied.
- Build the ruler first: measure the time from a touch or pen move to the change on the far screen, and report the spread, never only an average. Prove the measuring tool can fail before trusting a pass.
- Keep the picture on the graphics chip from capture to encoder. They measured 10 to 12 ms per 1080p-class frame for the encode stage on Intel and NVIDIA through ordinary memory. Check the capture and the encoder are on the same graphics chip.
- Two mouse modes: point-at, and relative movement (3D orbiting, games). Switch only on the next gesture, never mid-drag.
- Someone may be sitting at the far computer: never change its screen size or blank it on them.
- Worth offering: hide the far screen while in use, and lock it when the session ends. OWNER SAID YES to both, 2026-12-26: hide the far screen while in use, lock when finished. Someone sitting there must always have a way out.
- Sessions must bind the video connection to the paired identity (ours does this through iroh keys; the live screen must not open a second, unbound path).
- A virtual display needs a signed Windows driver: out of scope unless the owner says otherwise.

## Poor Wi-Fi and distance (owner, 2026-12-26)
The owner's home Wi-Fi is poor, and "if portal works better than" StarDesk there, "that will be a solid win". Treat a weak link as the normal case, not the exception: input first, pictures shed detail before they fall behind, files give way, strokes late but whole, copies resume. Test with added delay, loss and dropouts on one PC before the real house. Compare on the same Wi-Fi, same minute, same two devices, by the owner's hand and by our ruler; the comparison stays private.
Planned real test, when the features are in: his Note 20 (he will turn on debugging) and the Surface in another house, for true distance. The owner wants Claude on the Surface to install it (2026-12-26); its session has been asked for a look-only readiness check. Send it the exact file, hash and steps once a file has crossed between the Samsung and a phone. No admin rights, driver, startup entry or firewall rule.
PC window: a separate design session is making options in `C:\+Projects\Joy Portal demos\pc` (see its HANDOFF.md). Build no new Windows layout until the owner picks one; the plain draft only has to work.
