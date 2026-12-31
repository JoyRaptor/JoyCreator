# Portal at the Windows lock screen: design (2026-12-30, for the lead's reading; nothing built or installed)

Owner, first real use: the PIN box showed on the PC but not on the phone, and could not be pressed.

## Why, by Microsoft's own pages
- The lock screen and the permission box (UAC, on the secure desktop by default) live on the Winlogon desktop.
  Its security descriptor "allows access to a very restricted set of accounts, including the LocalSystem
  account" (win32/winstation/desktops). Portal runs as the person, so it can neither see nor press there.
- A service runs as LocalSystem but in session 0 and "cannot directly interact with a user"
  (win32/services/interactive-services). Microsoft's advised shape is a service that starts a helper in the
  person's session with CreateProcessAsUser ("The process is run in the session specified in the token") and
  talks to it over a channel. That is this design.
- NOT on the pages read, so to be proven on a test PC before anything is promised: that desktop duplication
  gives the secure desktop to LocalSystem (fallback: a plain copy of the desktop's picture), that setting a
  token's session needs the "act as part of the system" right (LocalSystem has it), and any Windows 10 against
  11 difference (none is documented; both are built the same way).

## The parts
1. **The service** `JoyPortalLock` (one small program, LocalSystem, starts with Windows). It does three things:
   hears from Windows when the session locks, unlocks or shows the secure desktop; starts and stops the helper;
   owns the channel. No network, no files written, runs no commands, loads no plug-ins. It reads one thing: the
   list of ticked devices (below).
2. **The helper** (the same program in another mode), started by the service in the person's session only
   while the lock screen or the permission box is up, ended the moment it is gone. It follows the desktop
   that takes input (OpenInputDesktop, SetThreadDesktop), copies its picture and puts presses in with SendInput.
   It makes one window: the sign that someone is there from afar.
3. **The channel**: a named pipe, local only (PIPE_REJECT_REMOTE_CLIENTS), first instance only
   (FILE_FLAG_FIRST_PIPE_INSTANCE, so nobody can stand in for the service), with its own security descriptor
   (the default lets Everyone read): only the signed-in person's own account may open it.
4. **Portal** is only the carrier. It passes the picture out to the device and the device's presses in. It
   is not trusted with anything.

## Who may press: the device, not the program
Checking "is the caller our Portal program" is not enough: Portal runs as the person, so any other program of
the person can get inside it or imitate it. If the service believed the program, such a program could press
"Yes" on a permission box and make itself administrator. So:
- Ticking **"Also at the lock screen"** for a device (off at first) asks for administrator rights once, and
  writes that device's public key into a list only administrators can change (the service's own registry key).
- Every lock-screen session starts with a fresh random number from the service. The device signs it with its
  own key; every press carries a counter and a code made from that session. The service checks each one
  against the ticked list itself. Portal in the middle cannot make, change or replay a press.
- The service still refuses any caller that is not the installed Portal program (its file in a folder only
  administrators can write, checked by path and fingerprint; by signature too once Portal is signed) in the
  session at the PC's own screen. That is a second fence, not the lock.
- Presses are taken only while the lock screen or permission box is really up, at a human pace (a limit per
  second, a pause after wrong PINs is Windows' own), one device at a time.

## The PIN
Typed live, key by key. The service and helper keep nothing, write no log of keys (logs say "a key", never
which), and have no way to store or replay. No unlocking by itself: there is nothing to unlock with. On the
phone the field must be a no-suggestions, no-autofill, never-saved field (phone side, not in this piece).
Honest limit: the phone and Portal's encrypted link do carry the keys, as they already do for every key typed.

## The PC shows it
While a device is at the lock screen the helper shows a plain band on the lock screen itself: "Joy Portal:
<device name> is using this screen". It takes no presses. After unlocking, Portal's own sign carries on.

## Putting in and taking out
- In: one administrator question, from Portal's settings on that PC, his decision per PC. It copies the one
  program into Program Files (administrators only), registers the service, makes the empty device list.
  Requires Portal itself to sit in a folder only administrators can write; otherwise the offer is not made.
- Out: unticking the last device, or "Remove" in settings, or uninstalling Portal: stops and deletes the
  service, the program and the list. Nothing else in Windows is changed, no policy, no setting.
- Not in the first version: Ctrl+Alt+Del (SendSAS needs a Windows policy changed, which we do not do; a home PC
  opens with a swipe or a key); the screen after a restart before anyone has signed in (no Portal runs yet).

## What a wrong turn costs
| Wrong turn | Cost | What stops it |
|---|---|---|
| The service trusts the program instead of the device | Any program of his presses "Yes" on a permission box: full control of the PC | Presses signed by a ticked device, checked in the service |
| The pipe left with default rights, or its name taken first | Others read the lock screen, or pose as the service | Own security descriptor, first instance only, local only |
| The helper stays on after unlocking | A LocalSystem program pressing on his desktop | Lives only while locked; ends itself when the input desktop is his |
| The helper's window can be driven | The person signed in attacks a LocalSystem window (Microsoft warns of this) | One window, no input, no messages handled beyond paint |
| The service does more "because it can" | Every extra is a way in as LocalSystem | Three duties, fixed message set, no paths or commands in any message |
| A stolen ticked phone | Whoever holds it reaches the lock screen | They still need the PIN; untick from any PC; Windows' own wrong-PIN pause |
| Keys in a log | His PIN on disk | No key ever reaches a log line; a test reads the logs |

## What can be built and tested without installing
A new crate `crates/lockscreen`: the message set, the session with its random number, signing, counters and
replay refusal, the pace limit, the rule "only while locked", the caller check, all against a made-up desktop;
a real named pipe opened by an ordinary test process, with a second process that tries to get in and is
refused; a test that searches every log line for typed keys. The Windows pieces (service start, helper start,
picture, presses) are written behind the same traits but cannot be proven until he says yes to an install on a
PC: that is stated in the code and here, not hidden.

## Open, for the lead
1. Is an administrator question at ticking acceptable (it is what makes the device list safe)?
2. Where does Portal install today? If in a folder he can write without rights, it must move before this.
3. Which key does a device already have (crates/trust) that it can sign with?
