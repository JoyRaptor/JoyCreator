# The lock screen service: the first run on a real PC (one page)

Nothing here has been done on any PC. Installing asks for administrator rights and is the owner's decision at
each PC. This page is what he would be saying yes to, how it is taken out again, and what the first minute
shows. Design and reasons: `LOCKSCREEN.md`.

## 1. The open question first: does the picture work?

Not known, and not on the Microsoft pages read: whether desktop duplication gives the lock screen's picture to
a program of the system account. The fallback is a plain copy of the desktop's picture, also unproven there.

- **How the first run answers it within a minute.** The watcher (step 4 below) asks the helper once, the
  first time it sees the lock screen: "can a picture be taken here?" The helper tries, on the lock screen
  itself, Portal's own way (graphics chip, hardware encoder, desktop duplication, one encoded picture) and a
  plain copy of a small piece, drops whatever it captured, and answers yes or no to each. Nothing of the
  screen leaves the helper. The watcher writes one line: `picture: ...`. Lock, wait ten seconds, unlock, read.
- **The lines it can write:** `the picture works (duplication and the hardware encoder)` / `duplication does
  not open here; only the plain copy works` / `the hardware encoder does not start here; only the plain copy
  works` / `duplication opens but gave no picture; ...` / `neither: no picture can be taken here`.
- **One thing it cannot tell:** when the hardware encoder does not start, whether duplication alone would
  work. The screen crate opens the two together; telling them apart needs a small change there, which is
  the lead's crate.
- **The picture itself is built the first way only**: through `crates/screen`, never run at a lock screen.
  The slow plain one, the way out, is built only if the line above asks for it.
- **What is taken out if the answer is "neither".** Everything in step 5, at once. Without a picture a
  device would be typing blind into a sign-in box, which is not offered. Nothing of the lock screen work then
  stays on the PC; the code stays in the repository, switched to nothing, until another way is found.
- **If only the plain copy works:** it stays in, with a slower picture (a few a second). A sign-in box does
  not need more.

## 2. What is put on the PC, all of it

| What | Where | Who can change it |
|---|---|---|
| One program, `joyportal-lock.exe` (service and helper in one) | `C:\Program Files\Joy Portal Lock\` | Administrators |
| The service entry `JoyPortalLock`, started by hand for the first run, not with Windows | Windows' list of services | Administrators |
| The service's own key, made by the service at its first start, and beside it the list of his devices | `HKLM\SYSTEM\CurrentControlSet\Services\JoyPortalLock\Key` | The system account only; no copy anywhere |
| Lines in Windows' own event log when a device sits down or leaves | Event Viewer, Application | Windows |

Nothing else: no Windows setting, no policy, no firewall rule, no driver, no start-up entry, no network
port. The service opens no network connection and writes no file. No device is on the list after
installing.

**Portal's end is built now, so mind which Portal is running.** A Portal that has the lock screen part in it
(everything from `claude/portal-folders` 74d871cfeb on) brings every device that is "mine" onto the list by
itself, asking nothing, as soon as it runs as him while the service runs and the screen is unlocked. That is
the owner's ruling, and it is step 2 of section 6. For a first minute in which nobody can sit down and
nothing can be pressed, **quit Portal on this PC before section 3** and start it again only at that step.
Know the price before then: there is no question per device, so a bad program already running as him could
bring a key of its own while the screen is unlocked (`LOCKSCREEN.md`, "The price, plainly").

## 3. Putting it in (administrator PowerShell, three lines)

Build first, as the ordinary person: `cargo build --release --locked -p joyportal-lockscreen`. The program is
not signed; Windows may ask about it once.

```powershell
New-Item -ItemType Directory "C:\Program Files\Joy Portal Lock"; Copy-Item "<build folder>\release\joyportal-lock.exe" "C:\Program Files\Joy Portal Lock\"
```
```powershell
sc.exe create JoyPortalLock binPath= "\"C:\Program Files\Joy Portal Lock\joyportal-lock.exe\"" start= demand obj= LocalSystem DisplayName= "Joy Portal lock screen"
```
```powershell
sc.exe start JoyPortalLock
```

## 4. The first minute (as the ordinary person, not administrator)

```powershell
& "C:\Program Files\Joy Portal Lock\joyportal-lock.exe" watch
```

It asks the service once a second what is showing, for a minute and a half, and writes each change. It asks
nothing else. While it runs: press Windows+L, wait ten seconds, sign in again, read it.

| It writes | Means |
|---|---|
| `your own desktop`, then `the lock screen`, then `your own desktop` | The three unproven steps hold: Windows says when the session is locked; the service may start its helper on the lock screen; the helper can tell where it is. Go on. |
| `Windows did not say` while locked | One of the three fails; the watcher cannot tell which. Take it out (step 5) and bring the lines back. |
| `no service` / `not let in` | The service is not running, or the pipe was made for another account. Take it out. |
| `the lock screen` while it was not locked, or `your own desktop` while it was | Windows' word on the lock is not what the pages say. Take it out; this must never ship. |

Also look after signing in again: Task Manager's Details list must show `joyportal-lock.exe` once only (the
service). A second one would be a helper that stayed; it is meant to be there only while locked.

**Never run on a real PC, so none of this is known to work:** the service starting and stopping, starting the
helper as the system account in the person's session, the helper reading the lock screen's desktop, the
key's place being readable by the system account only, the event log line, a press on the lock screen, the
sign window showing on top of the lock screen, and the picture.

## 5. Taking it out (administrator PowerShell)

```powershell
sc.exe stop JoyPortalLock; sc.exe delete JoyPortalLock
```
```powershell
Remove-Item -Recurse "C:\Program Files\Joy Portal Lock"
```
```powershell
reg query "HKLM\SYSTEM\CurrentControlSet\Services\JoyPortalLock"
```

The last line must answer that the key cannot be found. Not confirmed: that deleting the service also
takes away the `Key` place under it, which only the system account can open. If the line still finds
something after a restart, bring that back before anything else is done; it is one small entry that nothing
reads once the service is gone. Once it is gone, no device works at that PC's lock screen any more: that is meant.

## 6. After a good first minute, in this order, each its own yes

1. The picture question is answered by the watcher's `picture:` line in that same first minute (section 1).
2. Portal bringing his devices by itself (no question on any device). Built, and tried between two Portals
   with a made-up service; with the service in and Portal running, look at Portal's own page `lockscreen`:
   it says "on", and the phone that is "mine" needs nothing done to it.
3. From that phone, watching this PC's screen: lock the PC. The keys come up under the picture, the sign
   "Joy Portal: <the phone> is using this screen" stands on the PC, and one key pressed on the phone lands
   in the PIN box. Not yet tried anywhere real, and two things in it are open until then: whether the
   phone's decoder takes the lock screen's picture in the place of the watch's, and whether Windows' lock
   curtain lets the first key through or wants a tap first (a tap on the picture is sent too).
4. Only then: starting with Windows, and Portal's own settings doing sections 3 and 5 in one question.
