# Portal at the Windows lock screen: design (2026-12-30; read by the lead, rules built in `crates/lockscreen`; nothing installed)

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
   while the screen is locked, ended the moment it is not (version one: the lock screen only). It follows the desktop
   that takes input (OpenInputDesktop, SetThreadDesktop), copies its picture and puts presses in with SendInput.
   It makes one window: the sign that someone is there from afar.
3. **The channel**: a named pipe, local only (PIPE_REJECT_REMOTE_CLIENTS), first instance only
   (FILE_FLAG_FIRST_PIPE_INSTANCE, so nobody can stand in for the service), with its own security descriptor
   (the default lets Everyone read): only the signed-in person's own account may open it.
4. **Portal** is only the carrier. It passes the picture out to the device and the device's presses in. It
   is not trusted with anything.

## Who may press: the device, not the program
Portal runs as the person, and lies in a folder he can write. Any other program of his can get inside it or
imitate it, so nothing depends on which program is calling. **The device's key is the lock.**
- Each device makes a key pair for the lock screen and nothing else (not the key of its encrypted
  connection). The service has one of its own. Each side keeps the other's public half from the ticking on.
- Phone and service talk through an established two-way handshake with both known keys (Noise KK, through the
  `snow` library; no cryptography of our own). Every press is sealed, checked and cannot be replayed or
  reordered. Portal in the middle carries bytes it cannot read, change or make.
- **The fence around the channel is thin, and that is meant**: local only, first instance only, only the
  account of the session at the PC's own screen, and that account cannot make a further end of the pipe. It
  keeps other accounts and other computers out. It does not tell Portal from another program of his.
- Presses are taken only while Windows says the session is **locked**, asked again before every press.
  A **permission box is refused** in this version: it is a different risk and will be a separate tick with its
  own warning. One device at a time, at a human pace, and a sitting ends by itself when nothing comes.

## Ticking a device: one number on both, as in pairing
Ticking **"Also at the lock screen"** (off at first) asks for administrator rights once, per PC. A program
posing as Portal could hand that step its OWN key, so the administrator window (the program in Program
Files) names the device and shows a six-figure number; the phone shows the same number; he compares.
A number made from the keys alone would not do: with a million numbers a poser tries keys until one fits, in
under a second. So it is pairing's own way and pairing's own two functions: the phone first sends the
fingerprint of a random word, the PC answers with its random word, then the phone shows its word. A poser gets
one guess in a million per opening of the window, and the window takes one ask.

## The PIN
Typed live, key by key, sealed on the phone and opened in the service. **The phone and the service see the
keys; Portal does not**, on either device. Nothing keeps them: the service's log can say "a key was pressed"
and has no way to say which (the log's events cannot hold one; a test looks). No unlocking by itself: there is
nothing to unlock with. On the phone the field is never saved, suggested or filled in.

## The PC shows it
While a device is at the lock screen the helper shows a plain band on the lock screen itself: "Joy Portal:
<device name> is using this screen". It takes no presses. After unlocking, Portal's own sign carries on.

## Putting in and taking out
- In: one administrator question, from Portal's settings on that PC, his decision per PC. It copies the one
  program into Program Files (administrators only), registers the service and makes its key and the empty
  device list. Portal itself stays where it is.
- Out: unticking the last device, or "Remove" in settings, or uninstalling Portal: stops and deletes the
  service, the program and the list. Nothing else in Windows is changed, no policy, no setting.
- Not in the first version: Ctrl+Alt+Del (SendSAS needs a Windows policy changed, which we do not do; a home PC
  opens with a swipe or a key); the permission box; the screen after a restart before anyone has signed in (no
  Portal runs yet). The settings text says that last one plainly, or he will expect it.

## What a wrong turn costs
| Wrong turn | Cost | What stops it |
|---|---|---|
| The service trusts the program instead of the device | Any program of his types at the lock screen, later presses "Yes" on a permission box | Presses sealed by a ticked device's key, opened in the service |
| The tick takes a key from whoever hands it one | A poser's key is ticked | The number on both, made pairing's way; one ask per window |
| The pipe left with default rights, or its name taken first | Others read the lock screen, or pose as the service | Own security descriptor, first instance only, local only |
| The helper stays on after unlocking | A LocalSystem program pressing on his desktop | Lives only while locked; ends itself when the input desktop is his |
| The helper's window can be driven | The person signed in attacks a LocalSystem window (Microsoft warns of this) | One window, no input, no messages handled beyond paint |
| The service does more "because it can" | Every extra is a way in as LocalSystem | Three duties, fixed message set, no paths or commands in any message |
| A stolen ticked phone | Whoever holds it reaches the lock screen | They still need the PIN; untick from any PC; Windows' own wrong-PIN pause |
| Keys in a log | His PIN on disk | No key ever reaches a log line; a test reads the logs |

## Built so far (`crates/lockscreen`, 49 tests, 37 deliberate breaks each caught; nothing installed, never run as a service)
- `press`: the few messages there are; nothing names a file, program or command. Printing one says its kind only.
- `ticked`: the list, read whole or not at all. `tick`: the number on both sides, with a poser in the middle.
- `guard`: the rules above on a made-up desktop: not ticked, wrong key, changed or replayed message, not
  locked, permission box, second device, flood, idle; and what is written down holds nothing typed.
  The picture is under the same rules. The device says "here" every second; five seconds of silence, or
  Portal hanging up, ends the sitting and takes the sign off the PC's screen. Nobody sits down unless the
  PC could show its sign. A device unticked while it sits is sent away at once.
- **A fresh number before every handshake.** The service gives 32 random bytes; both ends mix them into the
  handshake; good once, ten seconds at most. The phone's first message brought again fits nothing and shows
  no sign.
- `noise`: the real sealed way, Noise KK through `snow` =0.10.3 (25519, AES-GCM, SHA-256), only its own
  handshake and transport calls. A wrong key on either side, something posing as the service, a press
  brought twice, out of order, with one left out, from an earlier sitting, or changed in any single byte:
  all fail and end the sitting. What a carrier holds shows nothing typed.
- `carry`: what Portal may say to the service, one message in and one out: what is showing, a number, a
  device's handshake, one sealed message, the next sealed piece of the picture. Anything else is refused.
  No piece of a picture leaves once the lock screen is gone, also between two pieces of one picture.
- `store`: **the service's own key** is made by the service at its first start, readable by the system
  account only, never passed through the administrator window, no copy anywhere, never written over. Lost
  key = new key = every tick off. A list that is not exactly right means nobody is ticked.
- `helper`: the talk between the service and its helper. The helper looks for itself before it presses,
  shows the sign or gives a picture; one that is gone reads as "Windows did not say"; its sign goes when the
  service does. **The helper is there only while the screen is locked** (started by the first ask after
  Windows says "locked", ended by the next ask after it says otherwise).
- `pipe` (Windows): a real pipe made by the ordinary test process: another account is refused, also from a
  second process; the name cannot be taken twice; the allowed account cannot make a further end; whole
  messages in and out; a hang-up is noticed. After a hang-up a carrier is told "busy" for a moment and has
  to come again.
- `win` (Windows): what is showing from Windows' own two answers (the desktop that takes input, and whether
  the session is locked); a press as Windows' input records, made and never sent in tests; the registry
  calls, tried on a made-up place of the test's own that is taken away again.
- `service` + the program `joyportal-lock`: the service, the helper and a watcher for the first try, one
  program. Tried here: run by hand it does nothing; its real helper, run as an ordinary program on a desktop
  in use, says "his own desktop" and refuses a press, the sign and a picture; the service's own loop serves a
  phone on a real pipe with a made-up desktop and ends the sitting by itself.
- **Compiled, never run** (they need the system account): starting and stopping as a service, starting the
  helper in the person's session, the sign window, a press on the lock screen, the key's system-only place,
  the event log line. First run and removal: `LOCKSCREEN_FIRST_RUN.md`.
- NOT built: the picture (waits for the lead's word on `crates/screen`), the administrator window that
  writes the ticked list, the installer inside Portal's settings, Portal's carrier end, and the phone's end
  (the same crate through `crates/android`).

## For the phone side (names and fields, for the designer)
- **The tick**, per paired PC, in that PC's settings on the phone and in Portal on the PC: "Also at the lock
  screen". Off at first. Under it: "Needs administrator rights on that computer once. Not before the first
  sign-in after a restart." States: off / waiting for the computer / compare the number / on / not offered
  (no service on that PC).
- **The number**: six figures, shown as `123 456`, with the PC's name and "The computer shows the same
  number?" and two answers, Yes and No. It is there for two minutes at most. The PC's window shows the
  device's name, the same six figures, Yes and No.
- **The PIN field**: appears when the PC says it is locked. One line, dots, a key at a time straight to the
  PC (nothing waits in the field to be sent); never saved, suggested, filled in or copied; no "show" eye that
  keeps the text. Beside it: Enter, Backspace, and "Other sign-in" which is only a tap passed on.
- **States the phone must show**: locked (field shown) / someone else is at the lock screen / a permission
  box is showing ("answer it at the computer"; the picture stops too) / not ticked on that computer / ended
  after two minutes without a press / ended because the connection dropped (within five seconds).
- **On the PC's lock screen** while a device is there: "Joy Portal: <device name> is using this screen".
