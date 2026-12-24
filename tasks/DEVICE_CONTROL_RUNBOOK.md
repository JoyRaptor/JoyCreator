# FadCam/Faditor — Device Control Runbook (how to see & drive the phone over adb)

**Audience:** any AI/coding agent (Claude, Copilot, Cursor, etc.) working on this app that needs to
**install/update the app, look at what's on the phone, and interact with the app to troubleshoot** — even when
nothing but the launcher home screen is showing. This is platform-agnostic: it's all plain `adb` shell
commands. If you can run a terminal, you can do everything here. **Read this top-to-bottom once; then keep it
open as a reference.**

## 🔒 THE PHONE LOCK — before you install, launch or tap (owner, 2026-10-14)

Several agents (Claude sessions and Codex lanes) share the Note 9. **One drives it at a time.** The lock is the file
`%TEMP%\jb-phone.lock` (`C:/Users/JoyRaptor/AppData/Local/Temp/jb-phone.lock`), beside `jb-gradle.lock`:
line 1 who holds it, line 2 when, line 3 why.

- **Before** any install, launch, tap, swipe, text or key: if the file exists, is under 30 minutes old and isn't
  yours, **wait** (or ask on `tasks/joybrush/AGENT_BOARD.md`). Otherwise write it with your lane name.
- **While working:** rewrite it (refresh the time) at least every 20 minutes.
- **When done:** delete it, and only if it is yours. Leave the phone where the owner can use it (Home or the app).
- Screenshots, logcat and `dumpsys` only look and need no lock. Never drive the phone while the owner is on it.
- PowerShell: `.\tools\phone.ps1 who` / `claim <name> <why>` / `release <name>` (install/launch/tap/swipe refuse while
  someone else holds it; set `$env:PHONE_OWNER` to your name). Bash:
  `L="$LOCALAPPDATA/Temp/jb-phone.lock"; [ -f "$L" ] && cat "$L"` to check;
  `printf '%s\n%s\n%s\n' "<lane>" "$(date '+%F %T')" "<why>" > "$L"` to claim; `rm "$L"` to release.

---

Golden rule: **you cannot see the screen unless you take a screenshot, and you cannot tap unless you compute
coordinates from that screenshot.** There is no accessibility tree on these devices (`uiautomator dump`
returns a null root — see Troubleshooting). So the core loop is always: **screenshot → read pixels → tap by
coordinate → screenshot again to confirm.**

---

## FASTEST PATH — the six commands that always work (added 2026-09-06)

Agents keep getting stuck at step one. These are copy-paste ready and verified on this machine.

**1. adb is NOT on PATH.** Every session starts with this line, or nothing else works:
```bash
export PATH="/c/Users/JoyRaptor/AppData/Local/Android/Sdk/platform-tools:$PATH"
adb devices -l
```

**2. Three test devices exist (2026-11-13). Name the one you mean** — a bare `adb` command fails with 'more than one device'. Never write a serial in a tracked file or commit message (the commit guard refuses them); get it at run time. `tools/phone.ps1` finds each device **by model**, and the default is always the Note 9:

| Device | What it is | Rules | Slot and lock |
|---|---|---|---|
| **Note 9** (SM-N960U, 1440x2960) | The sandbox phone | Install and test freely; never uninstall or clear data; never touch his drawings | default; `jb-phone.lock` |
| **Note 20** (SM-N986U, 1440x3088) | The owner's real projects. **Not in use and not open to any session** | Never install, tap or open anything unless he says so | `$env:PHONE_SLOT = "note20"`; `jb-phone2.lock` |
| **Test tablet** (Tab S8 Ultra, SM-X900, 1848x2960 landscape, Android 15) | Blank test device with nothing of the owner's; for tablet layouts and checks | Throwaway projects named "TEST ..."; never change rotation or system settings; no `monkey`; never uninstall or clear data | `$env:PHONE_SLOT = "tablet"`; `jb-phone3.lock` |

**The Note 9 has a real lock (fingerprint / PIN). Never turn its screen off from a script** (`keyevent 26` or `223`, `KEYCODE_POWER`, `KEYCODE_SLEEP`):
only the owner can open it again, and every queued entry after yours runs against a locked phone (12-24, queue 1460). Lock-screen checks belong on the
emulator. `dumpsys trust` shows `deviceLocked=1` when it is locked.

```powershell
.\tools\phone.ps1 serial                       # the serial of the device the tool would use (Note 9 by default)
$env:PHONE_SLOT = "tablet"; .\tools\phone.ps1 serial   # the tablet's
adb -s (.\tools\phone.ps1 serial) shell ...     # raw adb always names the device
```
Over Wi-Fi a device's address changes when wireless debugging restarts: `adb mdns services`, then `adb connect <address>`. The locks are the three files `%TEMP%\jb-phone.lock`, `jb-phone2.lock`, `jb-phone3.lock`; claim and release with `phone.ps1 claim/release` (with the slot set for the Note 20 or the tablet).

**3. Prove an install actually landed.** `Success` is NOT proof — the file can install without the app
restarting, and claiming a fix is on the phone when it isn't wastes JoyRaptor's testing time:
```bash
adb -s <serial> shell dumpsys package com.fadcam.beta | grep lastUpdateTime   # before
adb -s <serial> install -r app/build/outputs/apk/default/debug/app-default-arm64-v8a-debug.apk
adb -s <serial> shell dumpsys package com.fadcam.beta | grep lastUpdateTime   # must have CHANGED
```

**4. READ JOYRAPTOR'S ACTUAL PROJECT DATA. This is the single most useful thing in this file.**
You do not need to see the screen to diagnose a geometry bug — the model is on disk, and it is
the ground truth for what a gesture actually stored:
```bash
adb -s <serial> shell run-as com.fadcam.beta ls -t files/faditor/projects   # newest first
adb -s <serial> exec-out run-as com.fadcam.beta \
  cat files/faditor/projects/<uuid>/project.json > /tmp/live.json
```
`exec-out`, never `shell cat` — `shell` mangles bytes. Then parse it with python and print the
fields you care about (`pinTLdx`.., `rotationDeg`, `sizeFraction`, `flipH`, `pivotX`). On
2026-09-06 this is what identified a corner-pin bug in ten seconds: three corners at ~0.02 and
one at 1.37. **A user's description plus their real numbers beats any amount of code reading.**

**5. NEVER `adb uninstall`.** JoyRaptor's real projects live in app-private storage. Uninstalling
destroys them. `install -r` keeps data. Back up first if you are doing anything unusual:
```bash
adb -s <serial> exec-out run-as com.fadcam.beta tar cf - files/faditor/projects > backup.tar
```

**6. If Gradle will not build at all**, it is almost never your code. Two known causes:
- `Unable to establish loopback connection` → the AF_UNIX bug. The fix is already in
  `gradle.properties` AND both `gradlew` wrappers (`-Djdk.net.unixdomain.tmpdir=C:/Temp`); a
  wrapper upgrade silently removes it. Do not chase it in the app code.
- `A new daemon was started but could not be connected to`, or
  `IOException: Unable to delete directory ...effect/buildout/...` → a `gradlew -t` watcher is
  holding the build. **Only ONE watcher may run.** Three of them racing the same directories
  produced ~200 phantom media3 errors on 2026-09-06 that three separate agents each blamed on
  another lane's code. Check with:
```bash
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { \$_.CommandLine -match 'gradlew' } | Select-Object ProcessId,CommandLine"
```

**Honesty rule:** if you did not run it on a phone, say "compile-verified, NOT device-verified".
JoyRaptor checks, and a wrong claim costs him a test cycle.

---

## 0. Facts you need (this project)
- **Debug package (what you install/test):** `com.fadcam.beta`  (release is `com.fadcam`; you almost always
  want `.beta`).
- **Launcher activity:** `com.fadcam.SplashActivity` (this is the ONLY launchable entry point; it routes to
  `MainActivity`). The video editor `FaditorEditorActivity` is **not exported** — you cannot `am start` it
  directly; you must navigate to it through the UI.
- **Gradle flavor/buildtype:** flavor `default`, type `debug` → tasks `assembleDefaultDebug` /
  `app:installDefaultDebug`. minSdk 24.
- **Installable APK (after a build):** `app/build/outputs/apk/default/debug/app-default-arm64-v8a-debug.apk`
  — which is what `tools/phone.sh` installs, and what both test phones need.

  > ⚠️ **The `universal` APK is NOT universal.** Measured 2026-09-16: `app-default-universal-debug.apk`
  > is **byte-identical** to the arm64 one (same md5) and contains only `lib/arm64-v8a/`. The advice
  > that used to sit here — "use the universal one so you don't have to match the device ABI" — was
  > therefore false, and would fail on a 32-bit phone in a way that looks like a corrupt download.
  > A real 32-bit build exists separately as `app-default-armeabi-v7a-debug.apk`.
  >
  > Every phone from roughly 2017 on is arm64, so the arm64 build is the right default and the one
  > to hand to a beta tester. Reach for the `armeabi-v7a` file only when an install is refused on an
  > old or budget device.
- **Build log:** `build.log` at the project root, **UTF-16 encoded** — read it with
  `tr -d '\000' < build.log | tail -n 40` (the `tr` strips the null bytes so normal tools can read it).
- **Known devices:** work phone `<note20-serial>` (SM-N986U, screen **1440×3088**); backup `<note9-serial>`
  (SM-N960U, **1440×2960**). Only one is usually plugged in. Screenshots come back at full device resolution,
  so all tap coordinates below are in **device pixels**, not dp.

---

## 1. Find adb and confirm the device is alive (do this FIRST, every session)

`adb` is **not on PATH** in this environment. It lives at:
```
C:\Users\JoyRaptor\AppData\Local\Android\Sdk\platform-tools\adb.exe
```

Pick the form for your shell and put it at the front of your commands:

- **Git-Bash / Bash tool:**
  ```bash
  export PATH="$PATH:/c/Users/JoyRaptor/AppData/Local/Android/Sdk/platform-tools"
  adb devices -l
  ```
- **PowerShell:**
  ```powershell
  $adb = "C:\Users\JoyRaptor\AppData\Local\Android\Sdk\platform-tools\adb.exe"
  & $adb devices -l
  ```

Expected healthy output: a serial followed by `device` (e.g. `<note20-serial>   device ...`).
- `unauthorized` → unlock the phone and tap **Allow USB debugging** on its screen.
- `offline` or nothing listed → see Troubleshooting (kill-server/start-server).

If more than one device is connected, target one explicitly with `-s <serial>` on every command, e.g.
`adb -s <note20-serial> shell ...`. The examples below assume exactly one device; add `-s` if needed.

---

## 2. Install / update the app

### 2a. The normal path — ONE COMMAND

```bash
bash tools/phone.sh deploy
```

That is the whole thing. It checks the build is fresh, finds the phone over either transport,
installs, and then **proves the APK on the phone is the one that was just built** by comparing the
package's `lastUpdateTime` against the APK's own mtime.

When it does not work, ask why in one command:

```bash
bash tools/phone.sh doctor
```

which prints adb, every phone it can see and which one it would pick, whether the serial file is
present, when the watcher last wrote `build.log`, and how old the APK is.

**Why `deploy` exists rather than just `install`.** Three separate things can silently leave an OLD
build on the phone, and all three have cost this project time:

1. **the watcher is dead** — `build.log` still ends in `BUILD SUCCESSFUL`, from hours ago;
2. **the watcher builds but does not install** — true since 2026-09-16, deliberately: installing
   from the watcher restarted the adb server and dropped the wireless connection on *every save*;
3. **install ran against a phone that had dropped off, or the wrong one** — wireless debugging
   switches itself off, and `adb` will happily report `Success` against whichever device it picked.

Each ends the same way: an agent testing a build that is not the build, and then reporting a
"fix" that was never on the phone. `deploy` checks all three and REFUSES rather than claiming a
success it cannot support.

> ⚠️ **`bash tools/phone.sh install` still exists and is still fine** — it now auto-reconnects
> too — but it does not prove freshness. If you are about to write down a result, use `deploy`.

**The watcher itself.** JoyRaptor runs a PowerShell watcher that rebuilds on every save. It builds
ONLY. It rebuilds **mid-edit**, so intermediate `BUILD FAILED` lines are normal: **only trust the
final tail line**, which `bash tools/phone.sh build` extracts for you along with the separate
question of whether the COMPILE (rather than the install step) failed.

**Do not start your own Gradle build while the watcher is running** — two builds collide on the
lock, and the resource merge corrupts in a way that reports as "100 class R errors".

### 2a-bis. Which phone, and how it is chosen

`phone.sh` no longer takes "the first device adb lists", which was wrong in the two situations that
actually occur: both phones attached (the Note 20 holds real projects, the Note 9 is the sandbox),
and one phone listed twice under a USB serial and a wireless `ip:port`. The order is now:

1. an explicit `PHONE=<serial>` always wins;
2. then the **sandbox** phone, if it is attached — the one it is safe to install onto;
3. then **USB over wireless**, because USB does not switch itself off mid-session;
4. then whatever is left.

Serials live in `tools/devices.local.sh`, which is gitignored so they never reach GitHub. Without
that file the two phones cannot be told apart — `doctor` says so, and `build-install.sh` refuses
outright.

### 2b. Manual build + install (no watcher, or you need a clean install)
> NOTE: In some sandboxes Gradle fails with a network/loopback error when run by the agent. If
> `./gradlew` errors that way, ask the user to run the build/watcher, or just `adb install` the last-built APK
> (it's still on disk at the path in §0).

```bash
# Build + install + launch in one go (flavor=default, type=debug):
./gradlew app:installDefaultDebug

# OR build the APK then push it yourself (works even if installDefaultDebug can't reach the device):
./gradlew assembleDefaultDebug
adb install -r -d app/build/outputs/apk/default/debug/app-default-universal-debug.apk
#   -r = reinstall/keep data (update in place)   -d = allow version downgrade
```
If `adb install` fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signature/version mismatch): **STOP and ask
JoyRaptor. Never `adb uninstall`.** Uninstalling wipes every project in app storage with no prompt and no
recovery — on 2026-08-29 it destroyed 23 of his 24 projects. Report the error and wait.

### 2c. Confirm what's actually installed
```bash
adb shell dumpsys package com.fadcam.beta | grep -E "versionName|lastUpdateTime"
```

---

## 3. Wake the phone and get to the app (even from a cold launcher home screen)

Do these in order; each is safe to run blind.
```bash
# 1) Wake the screen (no-op if already on)
adb shell input keyevent KEYCODE_WAKEUP

# 2) Dismiss the lock screen / ambient. Swipe up from bottom-center.
#    (coords are for 1440x3088; scale Y to your device height if different)
adb shell input swipe 720 2800 720 1200 200

# 3) If there's a PIN/lockscreen the user must unlock it physically — adb can't.

# 4) Launch the app fresh (brings com.fadcam.beta to the foreground from anywhere):
adb shell am start -n com.fadcam.beta/com.fadcam.SplashActivity
```
`am start` is the reliable way in — it works whether the app is closed, backgrounded, or you're staring at the
launcher. You do **not** need to find the app icon on the home screen. (If you ever do want the icon, that's
fragile — prefer `am start`.)

> ### ⚠ NEVER launch with `adb shell monkey`. It silently unlocks screen rotation.
> `monkey` calls `IWindowManager.thawRotation()` on teardown, which writes
> `accelerometer_rotation = 1` — i.e. it turns the user's rotation LOCK OFF, on their phone, as a
> side effect of launching an app. There is a standing device rule that treats that setting going
> to 1 as "a human may have picked the phone up, STOP", so using `monkey` **manufactures the exact
> alarm that is supposed to protect the user.** It cost at least three sessions of device work
> before it was diagnosed on 2026-07-29 (LEDGER §5): the flip was blamed on the user, then on a
> package event, then on Tasker, and it was the launch command every time.
> Proved by a crossed 2×2 — `monkey` flips it for FadCam **and** for Settings; `am start` flips it
> for neither. Recognise it in logcat as `WindowManagerService.thawRotation` via
> `IWindowManager$Stub.onTransact`, a second or two after launch.
> `monkey` is attractive because it needs no activity name. Use `am start -n` and pay the extra
> word.

To force-restart cleanly (clears a stuck state):
```bash
adb shell am force-stop com.fadcam.beta
adb shell am start -n com.fadcam.beta/com.fadcam.SplashActivity
```

---

## 4. LOOK at the phone (you are blind until you do this)

### 4a. Screenshot (your eyes)
```bash
# Pull a PNG to a temp file, then open/Read it. exec-out streams binary straight to a file:
adb exec-out screencap -p > "/c/Users/JoyRaptor/AppData/Local/Temp/screen.png"
```
Then **Read that PNG** (the Read tool renders images). The image is full device resolution (e.g. 1440×3088), so
every pixel you see maps 1:1 to a tap coordinate.
- ⚠️ Do **not** use `adb shell screencap -p /sdcard/x.png` and then `cat` it through the shell on Windows — the
  shell mangles binary/CRLF. `exec-out ... > file.png` is the clean way.
- To crop/zoom a region for detail, read the PNG with an image tool (PIL/Pillow) and inspect the area you care
  about; coordinates are unchanged.

### 4b. What activity/screen is in front (cheap, no screenshot)
```bash
adb shell dumpsys activity activities | grep -E "ResumedActivity|topResumedActivity"
```
Tells you e.g. `FaditorEditorActivity` vs `MainActivity` vs the launcher — useful to confirm a tap actually
navigated.

### 4c. App logs (crashes, your own FLog lines, exceptions)
```bash
adb logcat -d -t 400 | grep -iE "fadcam|faditor|AndroidRuntime|FATAL"
# live tail while you reproduce a bug:
adb logcat -c            # clear first
adb logcat | grep -iE "fadcam|faditor|AndroidRuntime"
```
`AndroidRuntime`/`FATAL EXCEPTION` lines are crashes with a stack trace — read the trace to find the file/line.

### 4d. Audio engine state (you cannot HEAR audio over adb)
To verify playback/pause of ExoPlayer + MediaPlayers, inspect the audio service instead of listening:
```bash
PID=$(adb shell pidof com.fadcam.beta)
adb shell dumpsys audio | grep "/$PID"
```
Each player line shows `state:started` / `state:paused` — that's how you confirm e.g. "music stopped when
video stopped" without ears.

---

## 5. INTERACT with the app (drive it like a finger)

All coordinates are device pixels read off your latest screenshot. **After every interaction, take another
screenshot (or check §4b) to confirm what happened — never assume.**

```bash
# Tap
adb shell input tap <x> <y>

# Swipe / scroll / drag  (last number = duration ms; longer = slower/more controllable)
adb shell input swipe <x1> <y1> <x2> <y2> <ms>

# Type text into the focused field (use %s for spaces, escape special chars)
adb shell input text "hello%sworld"

# Hardware keys
adb shell input keyevent KEYCODE_BACK        # back
adb shell input keyevent KEYCODE_ENTER       # confirm
adb shell input keyevent KEYCODE_DEL         # backspace
adb shell input keyevent KEYCODE_WAKEUP      # wake
```

### 5a. Capturing a transient overlay (HUD that only shows mid-gesture)
Some UI (e.g. a volume HUD, a drag fader) only appears **while your finger is down**. A normal `swipe` finishes
too fast to screenshot. Use low-level motion events to hold the gesture, screenshot mid-hold, then release:
```bash
adb shell input motionevent DOWN 720 1500
adb shell input motionevent MOVE 720 1200
adb exec-out screencap -p > "/c/Users/JoyRaptor/AppData/Local/Temp/mid.png"   # capture while held
adb shell input motionevent UP   720 1200
```

### 5b. Long-press (arms keyframe modes, opens delete confirms, etc.)
A long-press is just a `swipe` that doesn't move, held ~600ms+:
```bash
adb shell input swipe 720 2560 720 2560 700
```

---

## 6. App-specific navigation (Faditor video editor)

Coordinates below are for the **work phone (1440×3088)**. Re-screenshot and adjust for other devices — never
hard-trust coordinates, the layout shifts with project content.

1. **Open the editor:** from the app's main screen, tap the **Faditor** bottom-nav icon ~`(840, 2915)`.
2. **"Welcome Back / Continue" is BROKEN** — if you see it, tap **New Project** to clear it, or `am start` the
   app fresh. Don't tap Continue.
3. **Open a project:** tap a project row ~`(720, 1150)`.
4. **Play / pause:** ~`(720, 2050)`.
5. **The bottom tool row (~y2950) SCROLLS horizontally.** Swipe LEFT *on that row* to reach
   Split / Delete / Duplicate / Add / **Text** / Visualizer, and further for Transcript / Transitions / Volume.
   - ⚠️ Swipe the tool row at **~y2950**, NOT at ~y2560 — y2560 is the timeline and swiping there scrubs the
     playhead instead of scrolling the tools.
6. **Timeline layer rows** (audio lanes, VISUALIZER, CAPTION) sit just **below** the main clip track; tap a row
   to select/open it, long-press to delete.
7. **New dialogs must be built with bare `new MaterialAlertDialogBuilder(this)`** (no theme-overlay argument) —
   otherwise they crash with `InflateException` because the editor theme lacks the M3 dialog attributes. (This
   is a coding note for when you add UI, not a navigation step.)

**Backup phone (1440×2960):** Faditor icon ~`(835, 2755)`; project ~`(720, 1170)`; Volume tool ~`(375, 2895)`.

---

## 7. Headless edits via ADB (advanced — apply AI EditScripts without the UI)
The **debug** app (`com.fadcam.beta`; no release build since 12-23) exposes an exported headless activity for applying validated EditScripts from the command line:
```bash
adb shell am start -a com.fadcam.APPLY_EDITS -n com.fadcam.beta/com.fadcam.ui.faditor.ai.ApplyEditsActivity \
  --es payload '<edit-script-json>'
```
This is how the AI mutates a project programmatically (it validates the script before applying). Use it only if
you understand the EditScript schema (see `ChatAssistantActivity` / `EditScriptApplier`); otherwise drive the
UI as in §5–6.

---

## 7b. Read the LIVE project state (ground truth for diagnosis — do this before guessing)
The debug build is debuggable, and the app is installed under **user 0** (NOT Secure Folder — a
`user 150 / Secure Folder` entry may show `installed=false`; ignore it). So `run-as` works and you can read
the exact project JSON the app is editing — clips, transcripts, keyframes, caption flags/positions, transitions:
```bash
adb -s <note20-serial> shell run-as com.fadcam.beta ls -t files/faditor/projects   # newest dir = active project
adb -s <note20-serial> shell run-as com.fadcam.beta cat files/faditor/projects/<id>/project.json > proj.json
```
Then parse `timeline.clips[]` / `timeline.audioClips[]` / `timeline.transitions[]`. Key JSON fields:
`inPointMs/outPointMs/sourceDurationMs`, `loopMode/loopAfterMs`, `captionsEnabled/captionStyleId/
captionCenterX,Y/captionSizeFraction/activeTranscript`, `volumeKeyframes(t,v)`, `opacityKeyframes(t,o)`,
`captionStyleKeyframes(t,s)` (`s:"hidden"` hides), `transcripts[].words[](t,s,e,x=struck,b=forceBreak)`.
This is how you confirm what's actually on the timeline instead of guessing from the screen.
NOTE: audio-clip `captionSizeFraction` is NOT persisted (uses the AudioClip default), unlike video clips.

## 7c. Probe a source clip's resolution / color (canvas-size & "washed out" bugs)
Export composes at a 9:16 canvas inferred from the first decodable clip; a clip whose native res/aspect or
color metadata differs explains mis-sized overlays and desaturated output. `ffprobe` is on the host:
```bash
FF="C:/Users/JoyRaptor/AppData/Local/Microsoft/WinGet/Packages/Gyan.FFmpeg_*/ffmpeg-*/bin/ffprobe.exe"
adb -s <note20-serial> pull "/storage/0000-0000/+Projects/Fadcam video assets/<file>.mp4" clip.mp4
"$FF" -v error -select_streams v:0 -show_entries stream=width,height,pix_fmt,color_space,color_transfer,color_primaries -of default=noprint_wrappers=1 clip.mp4
```
(`color_*=unknown` on a clip is a red flag for export color shifts vs the ExoPlayer preview.)

## 7d. Capture an EXPORT failure (errors scroll off the noisy main buffer)
Filter to the app pid and save to a file, THEN export, THEN grep:
```bash
PID=$(adb -s <note20-serial> shell pidof com.fadcam.beta)
adb -s <note20-serial> logcat --pid=$PID -v threadtime > export_cap.txt   # run, then tap Export, then stop
grep -nE "ExportManager|CompositeExportOverlay|GlTransition|ExoPlaybackException|ExportException|Source error|overlay summary" export_cap.txt
```
The real Media3 failure shows as `ExoPlaybackException: Source error` / `UnrecognizedInputFormatException` /
`ExportException: Video frame processing error` — NOT as any "asset loading" string. `CompositeExportOverlay`'s
`getBitmap ... canvas=WxH` line tells you each clip's true frame size; `Export overlay summary` prints per-clip
caption/text/waveform frame counts.

## 7e. adb reliability
The **Bash tool's** adb intermittently prints `no devices/emulators found` mid-script. The **PowerShell tool**
with the full adb path and `-s <note20-serial>` is reliable; prefer it for adb. `adb kill-server; adb start-server`
recovers a wedged server.

## 7f. Building from inside the agent — **SOLVED 2026-08-06. The agent CAN build.**

```bash
bash tools/build-install.sh          # build + install onto the sandbox phone
```

**The old advice here was wrong, and the error message is what made it wrong.** Gradle failed with
`java.io.IOException: Unable to establish loopback connection`, which reads as "the sandbox blocks
localhost" — so three sessions concluded the agent could not build and waited on the user's watcher.

Loopback is fine. Bind, connect, and cross-process accept on `127.0.0.1` all succeed from the agent
shell (checked, with a JVM on each side). The real failure is one level down: `Selector.open()` on
JDK 17 / Windows builds its wakeup pipe from an **AF_UNIX socket pair**, and AF_UNIX
`bind`/`connect` fails with `Invalid argument` when `java.io.tmpdir` is an **8.3 SHORT PATH** —
which it is in the agent's shell (`C:\Users\JOYRAP~1\AppData\Local\Temp`). Gradle opens a Selector
to talk to its daemon, so every invocation died in the same place and blamed the network.

The whole fix is one property pointed at a non-short temp dir:

```bash
export JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=C:\\Windows\\Temp"
```

`JAVA_TOOL_OPTIONS`, not `GRADLE_OPTS`: the **daemon** JVM needs it too, and Gradle does not forward
`-D` flags into `daemonOpts`. With only the launcher fixed you get one step further and then
`A new daemon was started but could not be connected to` — which is the daemon hitting the identical
`Selector.open()` failure. `JAVA_TOOL_OPTIONS` is inherited by every child JVM, so it covers both.

Diagnosis worth keeping: `Selector.open()` in a three-line JVM program reproduces it in one second,
where `--stacktrace` on Gradle only gets you as far as `SocketConnection.<init>`. When a tool blames
the network, check whether the network is actually broken before believing it.

**You still must confirm the APK is fresh** (`lastUpdateTime` vs now — `build-install.sh` prints
both). The user's watcher can die silently while `build.log` keeps showing an old
`BUILD SUCCESSFUL`; that happened on 2026-08-06 and cost ~20 minutes of testing against stale bits.

## 8. Troubleshooting (the things that get agents stuck)

| Symptom | Fix |
|---|---|
| `adb` not found | It's not on PATH — use the full path in §1. |
| Device `offline` / not listed | **Try wireless first** — see `tasks/WIRELESS_ADB_CONNECT.md` (phone is already paired). Then `adb kill-server && adb start-server`, re-run `adb devices`. |
| Device `unauthorized` | Unlock phone, tap **Allow USB debugging** (check "always") on its screen. |
| `uiautomator dump` returns null root / "could not get hierarchy" | Expected on these devices. **Don't rely on it.** Navigate by screenshot coordinates instead (§4a). |
| Screenshot file is corrupt / 0 bytes | You used `shell screencap` + `cat`. Use `adb exec-out screencap -p > file.png` (§4a). |
| Build log looks like garbage / null chars | It's UTF-16. Read with `tr -d '\000' < build.log | tail -n 40`. |
| Saw `BUILD FAILED` but app seems fine | The watcher rebuilds mid-edit; that line was an intermediate save. Only the FINAL tail line matters — wait for `BUILD SUCCESSFUL`. |
| Screen is black / asleep / ambient charging clock | `input keyevent KEYCODE_WAKEUP` then swipe up (§3). |
| App is in landscape and coords are wrong | Force portrait: `adb shell settings put system user_rotation 0`. |
| Can't get into the editor (stuck on Welcome Back) | Tap **New Project**, or `am force-stop` + `am start` fresh (§3). |
| Tapped but nothing changed | Re-screenshot; your coordinate was off (layout shifts with content). Recompute from the fresh PNG. Confirm the front activity with §4b. |
| Every tap lands nowhere, though `input` reports no error (Note 9, 12-23) | The phone's own status bar has stayed spread over the whole screen, unseen. `dumpsys input`: the `StatusBar` window's `touchableRegion` reaches the bottom. Free it: `cmd statusbar expand-notifications`, 2 s, `cmd statusbar collapse` (`Free-Touch` in `tools/phone-checks/joybot/last_landings_walk.template.ps1`). |
| A check needs Joybot without the owner's AI account | Debug builds: `RoomDoorActivity --es ai_standin none` (no AI) or `http://127.0.0.1:<port>/v1` (`tools/cloud/emulator/pretend_ai.py` through `adb reverse`). It lasts until the app closes; the saved key is neither read nor sent. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Signature/version mismatch — **STOP and ask JoyRaptor. Never uninstall** (it wipes every project, with no prompt and no recovery). |
| Can't verify audio | You can't hear it — inspect `dumpsys audio` player states (§4d). |
| Gradle errors with a network/loopback error when YOU run it | The sandbox blocks it; let the user's watcher build, or just `adb install` the last APK (§2b). |

---

## 9. The autonomous "build → verify on device" loop (how this all fits together)
For each change you make:
1. **Edit source** (keep the tree compiling — always-green).
2. **Wait for the build** — `tr -d '\000' < build.log | tail -n 40` until the FINAL line is `BUILD SUCCESSFUL`
   — then install it: `bash tools/phone.sh install` (the watcher builds but does NOT install).
   If there is no watcher at all, build+install per §2b.
3. **Get on screen** — `am start` the app, wake/unlock if needed (§3), navigate to the feature (§6).
4. **Look** — screenshot (§4a), and for non-visual state use logcat (§4c) / dumpsys audio (§4d) / front
   activity (§4b).
5. **Interact** — tap/swipe/type to exercise the change (§5), screenshot again to confirm the result.
6. **Diagnose failures** from logcat stack traces; fix; repeat from step 1.
7. **Report what you actually observed** (with the screenshot/log evidence), not what you assume happened.

That's the whole game: **install → wake → `am start` → screenshot → tap by coordinate → screenshot → confirm.**
Everything else is detail. When in doubt, take another screenshot.
