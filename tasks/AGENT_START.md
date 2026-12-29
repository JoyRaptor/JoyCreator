# How to work on Joy Creator (every agent, every harness)

Read [ROADMAP.md](ROADMAP.md) first, then this page, then your job card. JoyBrush work also follows
[joybrush/AGENT_START_20261026.md](joybrush/AGENT_START_20261026.md), which is stricter for the engine.

## Who you are working for

The owner, JoyRaptor, is an artist, **not a developer**. He works one-handed, often holding a
baby, on a Samsung Note 9 and Note 20. So:

- **Make the engineering calls yourself** and explain them in what the user sees. Ask him only for
  taste, money, identity or anything permanent (see "Waiting on the owner" in the roadmap).
- **Report in plain words**, usually a short emoji status table. No jargon, no unexplained branch names.
- **Phone-first, never desktop-only.** A web tool is a pilot; the feature is done when it is on the phone.
- **Say what you did not check.** "Built, not tried on the phone" is fine. Claiming more than you
  proved is the one unforgivable thing here.

## Rules that each cost something real

1. **The owner is `JoyRaptor`.** Never his real name, never his personal email, never a phone serial in a
   tracked file. Git hooks block all three; never bypass them with `--no-verify`.
2. **Never `adb uninstall` and never clear app data**: it once destroyed 23 of 24 projects.
3. **Never resolve someone else's merge conflict by guessing.** Stop, keep both sides, and say so.
   Agent merges have silently lost a whole spec before.
4. **Push at the end of every session**, and check the remote has it.
5. **Preview and export must agree.** If you change one, prove the other still matches.
6. **The AI changes projects only through validated EditScripts**, never raw JSON.
7. **Half-built means unfinished, not abandoned.** Recover it; never archive or delete it unasked.

## Before you start

1. **Check the BOARD** ([BOARD.md](BOARD.md)). If someone holds your files, pick something else or
   message them there.
2. **Claim your job** on the BOARD: one row, with your session name, harness, branch and the files you
   will touch.
3. **Check your sources are current.** For every claim you rely on, look at its date and the current
   code (`git log -1 -- <file>`, `git grep`). Anything older than a week is suspect.

## Where to work: never in the main folder

`C:\+Projects\JoyCreator` (the "main folder") is where the owner's build watcher runs and where
older sessions left unsaved work. **Do not pull, reset, merge, stash or switch branches there.**

```
git -C "C:/+Projects/JoyCreator" fetch origin
git -C "C:/+Projects/JoyCreator" worktree add C:/Temp/<topic>-<yyyymmdd> -b <harness>/<topic>-<yyyymmdd> origin/joy-creator
```

- Commit **only your own paths**, by exact path (never `git add -A` across shared folders).
- Commit author is JoyRaptor; end the message with your harness's co-author line.
- **Never commit secrets.** `tasks/api.txt` holds a real key; GitHub blocks pushes that contain one.
  The pre-commit hook also refuses the phone's serial number: write "the Note 9", not the serial.
- To publish: `git pull --rebase origin joy-creator`, then `git push origin HEAD:joy-creator`. Never force.
- After you push, the main folder does **not** see it until the lead fast-forwards it (job HYG-1).
- Files that are CRLF stay CRLF. Write code with your file-writing tool, never through a shell
  (the shell turns `$$`, `$(`, backticks and `\\` into something else).

## Building

- **Disk (12-09, C: was full):** the cloud-build cache is `C:\Temp\jc-cloud-cache` (never D:, exFAT hangs) (set `JOY_CLOUD_CACHE` to override) and
  never evicts a build a pending queue entry names; `phone-queue-add.ps1 -Apk` keeps its own copy of the APK in
  `C:\Temp\phone-queue\apk\<entry>\` and points the entry at it. **Worktrees go on C: only (12-09): `.\tools\new-worktree.ps1 -Name <topic>` makes `C:\Temp\jc-<topic>` with a timeout, `-Remove <topic>` after landing. D: is exFAT on removable media: `git worktree add` there hangs (a dozen did), so the helper refuses it.**
  **A new worktree leaves out the old pictures and videos under `tasks/` (12-22, `.githooks/post-checkout`; 490 MB instead of 1.1 GB).** They are not deleted: `git status` is clean, and new pictures add and commit as always. Look at an old one in the main folder, or `git show HEAD:tasks/screens/<path> > <scratch>/x.png`. All of them back in this copy: `git sparse-checkout disable`. To replace an old one: `git add --sparse <path>`. **Copies that Claude's own tools make for a helper skip this (seen 12-22: 1,167 MB). In a brand-new copy run `sh .githooks/post-checkout 0 0 1` once: two seconds, 491 MB.**
  **`build\cloud` is cleaned every hour (12-22): builds after 3 days, emulator runs after 7**, unless a queue entry or a file in `tasks/` names the folder or its run number. A picture that is proof belongs in `tasks/screens`; `build\cloud` also goes when the session is archived.
- **No queue entry turns a phone's screen off or locks it (12-24):** no `keyevent 26` or `223`, `KEYCODE_POWER`, `KEYCODE_SLEEP` or lock command. The Note 9
  has a real lock that only the owner can open; one entry closed it and stopped the whole queue. Lock-screen checks run on the emulator; what only the real
  phone can show goes on the owner's checklist as one plain line.
- **Queueing a phone check (12-09):** use `tools\phone-queue-add.ps1 -Script <file.ps1> -Name NN-worker-what -Apk <apk>` instead of
  copying into `C:\Temp\phone-queue\pending\`. It refuses, with a plain message and nothing queued, when the APK was never
  downloaded (`build\cloud\` empty), is a half download, or a path in the script is missing, so no entry burns a slot.
  **It queues to the shared bucket `pending-any\` by default (12-09): any free device takes the oldest entry.** Add `-Device note9|tablet|fold` only for a check that needs that exact device.

- **Phone builds are small downloads now (12-08): use `cloud-build.ps1`, not a local Gradle build.** `fetch` (and `run`)
  downloads only what changed since the last debug build on this PC (usually a few MB, not 295) and rebuilds the full
  APK, papers and all, byte for byte as GitHub made it. All worktrees share it (`C:\Temp\jc-cloud-cache`, newest three):
  a build one session fetched costs the next one a second. A commit that is already built or building is reused
  (`start`, `run` and `emulator`), so do not wait on a second copy; `$env:CLOUD_BUILD_FRESH = "1"` forces a new one.
  A killed `fetch` carries on where it stopped. You need this tool from `joy-creator` of 12-08 or later: rebase first.
- **Build in the cloud** (the default since 11-14): push your branch, then `.\tools\cloud-build.ps1 run <branch>` (or `start`, `wait`, `fetch` as separate steps; run `wait` in the background). It builds on GitHub's free runners (about 16 GB of RAM, no queue on this PC), and `fetch` puts the APK in your worktree's `build\cloud\<name>\`; install it with `.\tools\phone.ps1 install build\cloud\<name>\<apk>`. Play bundles: variant `playRelease`, then `cloud-build.ps1 sign` signs it on this PC. Nothing is ever signed on GitHub, and the logs there are public. Builds are kept 3 days.
- **Test in the cloud too** (the default since 11-15): push, then `.\tools\cloud-build.ps1 test <branch> [suites]` (run it
  in the background). Suites: `all` (default) or any of `jb-core`, `jb-androidkit`, `jb-android` (JoyBrush core,
  androidkit, Android unit tests), `studio` (the Studio JVM harness), `joybot` (Joybot flights, the bench with the fake
  model, the bridge). About 11-13 minutes for all. It prints one line per suite (time, pass count), then each failing
  test (class.method and its message, repeated at the very end), its trimmed stack trace, and puts the failing classes'
  JUnit XML in `build\cloud\<name>\junit\`. Any branch works, even one older than this tool. No live AI model runs there.
- **Every cloud build fails within seconds with "Could not find ....jar" or "Could not find group:name:version" (12-23):** if the
  file opens in a browser at repo.maven.apache.org, Gradle's saved cache remembers an outage; it is not your code. Builds heal
  it themselves now (`gradlew-retry.sh` runs once more with `--refresh-dependencies`), and a failed run saves no cache. If it still
  goes on: `.\tools\cloud-build.ps1 gradle-cache` lists the caches, `gradle-cache clear` deletes them, then run again; the first
  build after that is slower. A new workflow that builds must call `gradlew-retry.sh` and copy build.yml's `cache-read-only` line.
- **Cloud emulator: screen checks without the Note 9** (since 11-27; the phone is no longer a bottleneck for these). `.\tools\cloud-build.ps1 emulator <branch> <script> [phone|tablet|both] [apkRunId]` (run it in the background) builds the debug APK for x86_64, boots Android emulators on GitHub (workflow `emulator.yml`, API 29), runs `tools/cloud/emulator/scripts/<script>.sh` on them with adb `input`, `am start`, uiautomator dumps and `screencap`, waits, and downloads the screenshots and logs to `build\cloud\emulator-<run>\<profile>\`. A whole run takes about 9 minutes the first time (build about 6, emulator about 2 to 4); pass an earlier emulator run's id as `apkRunId` to skip the build when only a script changed (that run must have built its own APK, not reused one). Several scripts in one go: `script1,script2` (comma separated, same emulator, each with its own folder). The `phone` profile is 1080x2220 at density 315 (the Note 9 as the owner uses it), `tablet` a 10 inch tablet, and `both` run in parallel. Every adb call has a timeout, a dead emulator ends the script with a `DEVICE_GONE.txt` note, and the emulator step stops at 20 minutes.
  - Writing a script: helpers in `tools/cloud/emulator/lib.sh` and `lib_app.sh` (`shot`, `dump`, `tap_text <needle>` / `hold_text`, `=Exact` needles, `through_intro`, and **`seed_picture_project`**, which leaves you in a Studio project holding one picture). Find controls by text or description from a uiautomator dump, never by fixed points (the lobby has no text nodes: screenshot first). JoyBrush starts directly with `am start -n com.fadcam.beta/cc.joycreator.joybrush.android.JoyBrushActivity` (the emulator shell is rooted). Ready scripts: `smoke`, `brush_editor`, `puppet_scopes`, `select_bench`.
  - **What the emulator can NOT prove, and still goes to the Note 9:** pen pressure and tilt (and the pen hover outline), the real phone GPU and the paint engine's speed and look (its software GPU draws the paint engine's live strokes blank, which is why the brush editor's test strip is empty there, and a heavy brush once killed the emulator), the camera and microphone (recording), real memory pressure and heat, and the owner's real projects. Layout, taps, dialogs, text and undo counts on screens that are not paint are fair game. It does not replace the owner's look.
- **ARM-only native code kills the app on the `avatar-emu` emulator** (SIGILL in `libndk_translation`): FFmpeg/FFprobe, also when the app calls them (the Library measuring a film, a sound's Details, the export's loudness), the face engine (MediaPipe) and the voice cleaner. Hold it back in the test through the app's own gate (`LoudnessAnalyzer.disabledForTests`) or skip that test when `SUPPORTED_ABIS[0]` starts with x86, use an x86_64 build where that works (`cloud-build.ps1 emulator`; FFmpeg does not start there either), or a real phone; a test class that cannot do without it gets the comment line `// EMU-ARM-ONLY: why`, and `avatar-emu` then refuses to start it.
- **Instrumented tests on the cloud emulator** (Avatar Studio, 11-27; Java tests inside the app, beside the adb scripts above): push, then
  `.\tools\cloud-build.ps1 avatar-emu <branch> [all|draw|room] [none|shift] [pixel_4|pixel_tablet]` (run it in the
  background). `.github/workflows/avatar-emulator.yml` builds the debug app and `app/src/androidTest` in the same run,
  boots an API 30 x86_64 emulator (software GL, `-gpu guest`; host SwiftShader froze it, so it is only an option after
  the device: `[gpu] [msaa]`; the arm64 app runs through ARM translation; about 10 minutes), installs both, runs the
  instrumented tests in `cc.joycreator.avatar.emu` and fetches pictures and logs into `build\cloud\avatar-emulator-<sha>-<fault>\`
  (exit 0 = passed; two runs of one commit and fault land in the same folder, so rename the first). It also runs by itself on a push touching avatar code. Add your own test class there and name it in
  the workflow's `tests` case to run it too. What it cannot prove (Note 9 only): pen pressure and tilt, the real phone
  GPU's precision and speed, camera, mic, temperatures. Fault `shift` must fail (proof the comparison can fail).
- **A local Gradle build or test only when you must** (unpushed code, a quick loop), and only under `jb-gradle.lock` (below).
- The owner's watcher (`watch-build.ps1`) builds the main folder into `build.log` (UTF-16).
- **One heavy job on the machine at a time.** Take `C:/Users/JoyRaptor/AppData/Local/Temp/jb-gradle.lock`
  (create-new; if it exists, someone is building: wait or do something else). Check free RAM first:
  about 2.2 GB for focused tests, 2.8 GB for full tests, 3.2 GB for an APK.
- **Check disk space first.** C: filled up on 10-24 and broke every session's builds. D: has room.
- A quick type check without Gradle: `tools/jvm-harness/typecheck.sh`.
- All Studio test suites in one go: `cloud-build.ps1 test <branch> studio`, or locally `bash tools/jvm-harness/run-studio-all.sh`
  (takes the build lock; one PASS/FAIL line per suite; `run-studio-all.sh timemap fx` runs just those). Run it before
  landing Studio model or export changes.
- One suite alone on Windows: `BASH_ENV=tools/jvm-harness/java-lists.sh bash tools/jvm-harness/run-<name>.sh` (without it, Git 2.56 garbles java's class lists).
- "Unable to establish loopback connection" from Gradle is a Windows socket problem, not your code
  (see the lessons file).

## The phones

| Device | What it is | Rules |
|---|---|---|
| **Note 9** | The sandbox phone and the default | Install and test freely. Never uninstall and never clear data. Never touch his drawings. |
| **Note 20** | His real projects; **not in use, not open to any session** | Never install to it or tap it unless he asks. |
| **Test tablet** (Tab S8 Ultra) | A blank test device for tablet layouts and checks | Throwaway "TEST ..." projects only; no rotation or system-settings changes; never uninstall or clear data. `$env:PHONE_SLOT = "tablet"`. |

- Several devices can be on one adb server, so **raw `adb` must always name one**: `adb -s (.\tools\phone.ps1 serial)`. The tool finds each device by model; never write a serial in a tracked file (rule 1). Each device has its own lock file: `jb-phone.lock` (Note 9), `jb-phone2.lock` (Note 20, `PHONE_SLOT=note20`), `jb-phone3.lock` (tablet, `PHONE_SLOT=tablet`).
- **One agent drives a phone at a time:** `.\tools\phone.ps1 claim <name> "<why>"`, then `$env:JB_PHONE_HOLDER = "<name>"`,
  and `.\tools\phone.ps1 release <name>` when done. Looking (screenshots, logcat, dumpsys) needs no lock.
- **Never raw `adb ... input`, `am`, `install`, `pm` or `settings`: anything that changes a device goes through `phone.ps1`**
  (`tap`, `swipe`, `key`, `text`, `start`, `install`, `launch`, `shell-write`). It refuses with "REFUSED, nothing sent" (exit 3)
  unless you hold THAT device's lock, and each action refreshes your claim. For anything else use
  `phone.ps1 adb <adb arguments>`: looking (screencap, logcat, pull, dumpsys, getprop ...) runs for everyone, any change
  needs the lock. Raw `adb -s` is for looking only.
  `phone.sh` hands these commands to `phone.ps1`, so the rule is the same in bash.
- **Never launch with `adb shell monkey`**: it turns his rotation lock off. Use `am start -n <activity>`.
- If JoyBrush is in front with a drawing open, press Home first: an install kills an unsaved drawing.
- Log the phone's temperature every 30 seconds while testing and say if it throttled.
- Full adb recipes: [DEVICE_CONTROL_RUNBOOK.md](DEVICE_CONTROL_RUNBOOK.md).

## The house style (binding)

The design records in [tasks/design/](design/) are the truth for how things look. Read
`UI-JoyCreator-grand-design.html`, `UI-Studio-final.html` and `UI-The-Marquee_lobby_and-first-run-intro.html`
before any visual work. The short version:

- Old-black ground, zinc greys; colour only to guide. **On = solid cyan with the icon punched out**, never an outline.
- Drawers are see-through (about 55%); "Frost" adds blur, never a solid fill.
- dp values stay as drawn (he prefers the Note 9's dense look).
- **One press = one undo step**, even for a batch.
- **Every button gets a hover label** (stylus and mouse users see them).
- **Keep the old behaviour selectable** when you rework a tool; he picks by comparing.
- An automatic guess always keeps a visible, one-tap way back.
- New code goes in small, single-purpose classes. Keep the legacy version until the new one is proven better.
- Half-built work is unfinished, not abandoned: recover it, never delete it unasked.
- **Joybot**: before you make him move anywhere (chat, lobby, tutorials, transitions), read
  [joybot/JOYBOT_ANIMATION_PRINCIPLES.md](joybot/JOYBOT_ANIMATION_PRINCIPLES.md): the owner's bar, the craft, the tools.

## When you finish a piece of work

In this order, every time:

1. Push your commits, then check the remote has them (`git ls-remote origin <branch>`).
2. **STATE.md**: add or update the feature's row: what the user gets, where they find it, its proof
   level, and its help mapping. Joybot's in-app help and the advertising are built from this file.
   **No STATE row means not done.**
3. **Your job card**: tick what you finished, write what is left, and link your handoff if you wrote one.
4. **The roadmap row**: change the state if it changed, and the "Checked" date.
5. **[POINTS.md](POINTS.md)**: delete the rows you proved done, re-add the totals with a script, and add a
   `-N` line under Changes. Found a bug or got a new ask? Add its row and a `+N` line. Zero points = ship.
6. **The BOARD**: remove your claim, and leave a one-line message if someone needs to know.
7. If the owner corrected you, add the rule to [lessons.md](lessons.md).

## Model tiers (to save usage)

| Tier | Good for |
|---|---|
| Cheap (Haiku, Luna, free models) | Inventories, read-only audits, phone sweeps, mechanical edits |
| Mid (Sonnet, Sol) | Restyles with clear guidance, spec'd features, test writing |
| Frontier (Opus) | Design, whole-screen redesigns, hard engine work, reviewing others' claims |

Verify every subagent's claim yourself before you report it. Agents over-report.
