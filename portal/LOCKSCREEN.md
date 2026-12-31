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
   owns the channel. No network, no files written, runs no commands, loads no plug-ins. It keeps two things in
   a place only the system account can open: its own key, and the list of his devices (below).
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
imitate it, so nothing depends on which program is calling. **The device's key is the lock.** (Which keys
are on the list is another matter since the owner's ruling: see "The price, plainly" below.)
- Each device makes a key pair for the lock screen and nothing else (not the key of its encrypted
  connection). The service has one of its own. Each side keeps the other's public half from the first swap on (below).
- Phone and service talk through an established two-way handshake with both known keys (Noise KK, through the
  `snow` library; no cryptography of our own). Every press is sealed, checked and cannot be replayed or
  reordered. Portal in the middle carries bytes it cannot read, change or make.
- **The fence around the channel is thin, and that is meant**: local only, first instance only, only the
  account of the session at the PC's own screen, and that account cannot make a further end of the pipe. It
  keeps other accounts and other computers out. It does not tell Portal from another program of his.
- Presses are taken only while Windows says the session is **locked**, asked again before every press.
  A **permission box is refused** in this version: it is a different risk, it stays out, and the list of devices
  below may never be used for it. One device at a time, at a human pace, and a sitting ends by itself when nothing comes.

## One switch on the PC, and nothing per device (owner's ruling, 2026-12-30)
His words: the devices are already paired, "that should be a one and done ... it should just work". So:
- **No number, no code, no question on the phone, ever, for this.** The comparing of a number that stood here
  is taken out, in the page and in the code.
- **One switch on the PC: "Works at the lock screen"**, with Windows' own administrator question once per
  computer, because putting the service in needs it. No tick per device.
- After that **every device that is his own and may control that PC** works there, also ones he pairs later,
  with no further question. Guests never. A device he removes, or whose control he takes away, stops at once.
- How, in the background: each of his devices makes its lock-screen key by itself and sends the public half
  to the PC's Portal over the encrypted link the two already have; Portal hands it to the service and sends
  the service's public half back. Both remember. Portal does this again at every start and whenever its own
  list of devices changes, and takes away whatever is no longer his or may no longer control.
- **The service takes a device only while Windows says the screen is unlocked**, never at the lock screen,
  never when Windows does not say. Taking one away is done at any time and at once, also while it is sitting.
  Sixteen devices at most.

### The price, plainly
The list is no longer something only an administrator can change. Whatever runs as the signed-in person can
bring a device, because the service cannot tell Portal from another program of his (see above).
- **A bad program already running as him** could bring a key of its own, or stand between at the first swap
  (give the phone its own key as "the service" and the service its own key as "the phone"). It would then
  **see the lock screen's picture and learn the PIN or password he types from afar**. Typed at the PC itself,
  Windows keeps that from such a program; typed through us, in this case, it does not.
- It still **could not get in without that PIN**, cannot type at the lock screen without it being shown on
  the PC and written in Windows' log, and can do none of this while the screen is locked.
- It needs to be running as him already, on that PC, while he works. Someone on the network, at the relay,
  or holding another of his accounts cannot do it.
- **"His own" is whatever Portal calls his own, however it came to.** Devices will soon come to know each
  other by introduction, also through one another, and an own device can be demoted or replaced by its
  reinstalled self (`claude/portal-know-each-other`, contract 1.22). A device that becomes his own that way
  lands on this list by itself, with no step at this PC and no question anywhere; one that is demoted or
  replaced comes off at once. So the lock screen is exactly as well guarded as the word "mine" is: whoever
  can get a device called his own, by any road Portal offers, can sit at this PC's lock screen (and still
  needs the PIN to get in). Every place where "own" changes must set the list right (`lockfar::relist`).
- **This price is acceptable only because version one does the lock screen alone.** With the permission box
  the same bad program could answer "Yes" for itself and take the whole computer. So the permission box stays
  out, and nothing of this list may ever be used for it. The guard refuses a permission box whatever the list
  says, and a test holds that.

### What narrows it, in the background, asking him nothing
- **Pinning after the first swap.** The phone keeps the service's key from the first swap and takes no other
  for that PC; a later stand-in gets nothing. Only turning the switch off and on at the PC (the administrator
  question) makes a new key the phone will take. This closes everything but the very first swap.
- **Portal's list as the source.** At every start Portal asks the service nothing it cannot check itself: it
  brings its own list and takes away every key it does not know. A key a bad program brought lives until
  Portal next looks, and Portal can say afterwards, as a notice and not a question, that a device it did not
  know was on the PC's lock-screen list.
- **The PC always shows it.** Every sitting puts the device's name on the lock screen and a line in Windows'
  log; nobody sits down if the sign cannot be shown.
- **A signature by the paired device's key: looked at, and it does not help here.** `crates/trust` holds an
  Ed25519 key per device but offers no signing call, and adding one would be using that key for a second
  purpose. More to the point, the service would learn which paired keys are his from Portal's own files,
  which the same bad program can write. It would keep out someone on the network, whom the encrypted link
  keeps out already. Left out.
- Not possible without asking him: telling a bad program from Portal at the first swap. That is the number
  he ruled out; the price above is what is left.

## The PIN
Typed live, key by key, sealed on the phone and opened in the service. **The phone and the service see the
keys; Portal does not**, on either device. Nothing keeps them: the service's log can say "a key was pressed"
and has no way to say which (the log's events cannot hold one; a test looks). No unlocking by itself: there is
nothing to unlock with. On the phone the field is never saved, suggested or filled in.

## The PC shows it
While a device is at the lock screen the helper shows a plain band on the lock screen itself: "Joy Portal:
<device name> is using this screen". It takes no presses. After unlocking, Portal's own sign carries on.

## Putting in and taking out
- In: the switch "Works at the lock screen" in Portal's settings on that PC: one administrator question,
  his decision per PC. It copies the one program into Program Files (administrators only) and registers the
  service; the service makes its own key at its first start. Portal itself stays where it is.
- Out: the same switch off, or uninstalling Portal: stops and deletes the
  service, the program and the list. Nothing else in Windows is changed, no policy, no setting.
- Not in the first version: Ctrl+Alt+Del (SendSAS needs a Windows policy changed, which we do not do; a home PC
  opens with a swipe or a key); the permission box; the screen after a restart before anyone has signed in (no
  Portal runs yet). The settings text says that last one plainly, or he will expect it.

## What a wrong turn costs
| Wrong turn | Cost | What stops it |
|---|---|---|
| The service takes presses from whatever program calls | Any program of his types at the lock screen with no trace, later presses "Yes" on a permission box | Presses are sealed by a key on the list and opened in the service; a program that brought its own key (the price above) is shown on the PC and in the log, needs the PIN, and never reaches a permission box |
| A bad program of his brings its own key, or stands between at the first swap | It sees the lock screen and learns the PIN typed from afar | Accepted by the owner's ruling for the lock screen alone; narrowed by: only while unlocked, pinning, Portal's list as the source, the sign and the log |
| The list of devices is used for the permission box | That bad program answers "Yes" for itself: the whole computer | Never: the permission box stays out; the guard refuses it whatever the list says |
| The pipe left with default rights, or its name taken first | Others read the lock screen, or pose as the service | Own security descriptor, first instance only, local only |
| The helper stays on after unlocking | A LocalSystem program pressing on his desktop | Lives only while locked; ends itself when the input desktop is his |
| The helper's window can be driven | The person signed in attacks a LocalSystem window (Microsoft warns of this) | One window, no input, no messages handled beyond paint |
| The service does more "because it can" | Every extra is a way in as LocalSystem | Three duties, fixed message set, no paths or commands in any message |
| A stolen phone of his | Whoever holds it reaches the lock screen | They still need the PIN; removing the device in Portal stops it at once; Windows' own wrong-PIN pause |
| Keys in a log | His PIN on disk | No key ever reaches a log line; a test reads the logs |

## Built so far (`crates/lockscreen`, 62 tests, and 5 between two real Portals in `crates/engine`; 68 deliberate breaks made over the work, each caught; nothing installed, never run as a service)
- `press`: the few messages there are; nothing names a file, program or command. Printing one says its kind only.
- `ticked`: the list of his devices, read whole or not at all. (The comparing of a number, `tick`, was
  built and is taken out again by the owner's ruling.)
- `guard`: the rules above on a made-up desktop: not on the list, wrong key, changed or replayed message, not
  locked, permission box, second device, flood, idle; and what is written down holds nothing typed.
  The picture is under the same rules. The device says "here" every second; five seconds of silence, or
  Portal hanging up, ends the sitting and takes the sign off the PC's screen. Nobody sits down unless the
  PC could show its sign. A device taken off the list while it sits is sent away at once.
- **A fresh number before every handshake.** The service gives 32 random bytes; both ends mix them into the
  handshake; good once, ten seconds at most. The phone's first message brought again fits nothing and shows
  no sign.
- `noise`: the real sealed way, Noise KK through `snow` =0.10.3 (25519, AES-GCM, SHA-256), only its own
  handshake and transport calls. A wrong key on either side, something posing as the service, a press
  brought twice, out of order, with one left out, from an earlier sitting, or changed in any single byte:
  all fail and end the sitting. What a carrier holds shows nothing typed.
- `carry`: what Portal may say to the service, one message in and one out: what is showing, a number, a
  device's handshake, one sealed message, the next sealed piece of the picture, the service's public key,
  bringing a device and taking one away. Anything else is refused. A device is taken only while the screen
  is unlocked (not at the lock screen, not at a permission box, not when Windows does not say); taking away
  is always done and sends a sitting device away at once; a list that could not be kept changes nothing.
  No piece of a picture leaves once the lock screen is gone, also between two pieces of one picture.
- `store`: **the service's own key** is made by the service at its first start, readable by the system
  account only, never passed through the administrator window, no copy anywhere, never written over. Lost
  key = new key = no device's kept half fits; the switch off and on brings them anew. The list lies in the
  same place, written by the service alone. A list that is not exactly right means nobody may sit down.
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
- `probe`: whether a picture can be taken at the lock screen, as yes-or-no answers and never a picture:
  Portal's own way through `crates/screen` (chip, hardware encoder, duplication, one encoded picture) and a
  plain copy. Answered by the helper at the lock screen only; the watcher writes it as one line. Tried here
  on this desktop as an ordinary program; what it says at a lock screen is not known.
- `frame` and the helper's picture: the lock screen's picture is the live screen's own encoded frames
  (duplication, fitted to 1280 wide, the graphics chip's encoder, nothing encoded while nothing changes),
  packed one after the other; the service cuts them into sealed pieces without looking inside. A device
  that sits down gets a frame decoding can start at. The pointer is not sent yet. Tried here on this desktop
  as an ordinary program (a first frame of about 190 KB); never at a lock screen.
- `portal`: Portal's end on the computer. It sets the service's list right from its own (brings each device
  that is the person's own, takes off every other one at any time, names what it never knew) and carries a
  device's few steps: what shows, a number, the handshake, sealed messages, pieces of the picture. A device
  can reach nothing else through it (not the list, not a key, not a removal) and cannot sit down as another
  device: the handshake goes under the key Portal holds for the device on that connection. Only the device
  that sat is given the picture's pieces.
- `phone`: the device's end. Its own key for the lock screen (made by the same call as the service's, kept
  where the device key is), the service key of each computer held to after the first swap (another one is
  not taken; removing the computer lets it go), one sitting, the keys under the picture, the word for the
  page.
- In Portal's engine (`crates/engine/src/lockfar.rs`), contract 1.21 (`LockTalk` 0x0900, `LockPiece` 0x0901,
  own devices only): the swap of keys by itself when two own devices meet; the list set right at every
  start, at every change of "mine", at every removal, and again when the screen is unlocked if a device
  waited; what shows told to the devices that are here; on the device a sitting begins when that computer's
  screen is being watched and it locks, and ends with the watch; `lock_key {to, key}`; taps and text of the
  ordinary way go to the lock screen while it sits; the lock screen's picture goes to the watch's own
  decoder, said with its size, and the watch's own picture comes back after; events `lock {to, state}` and,
  for a stranger found on the list, `lockscreen {state, unknown: [names]}`; `lockscreen {}` answers
  off / on / none. Tried between two real engines with a made-up service and a made-up desktop.
- Where no service is, nothing can be done at the lock screen from afar, and no file is made. A computer that can
  say whether it is locked (Windows can) still tells its own devices, so the phone's page can say "locked, and this
  is not turned on there": event state "off"; unlocked again, "none". For that it looks a few times a second while
  an own device is connected. A device that cannot say hears "none" once, with no event and no thread. (Every device does make its own key for this at its first start and keeps it
  where its device key is; it leaves the device only as its public half, and only to an own computer.)
- NOT built: the slow plain picture as the way out (built only if a real PC's answer asks for it); the
  switch turning it on from Portal's settings (`lockscreen {on: true}` is refused: putting it in is done by
  hand on the first PC, by `LOCKSCREEN_FIRST_RUN.md`); Windows' "Sign-in options" from the keys under the
  picture (the key "other" is refused); the pointer's own picture.
- Two fences no test can reach from outside, because the door's own rule ("own device") stops the message
  first: Portal looking up a device's key only while that device is the person's own, and no worker thread
  being started on a device that has no service and cannot say whether it is locked. Both are in the code; breaking them on purpose changed no test.
- The probe tells duplication from the encoder (`joyportal_screen::win::can_duplicate`, through the one
  duplication all watchers of a screen share; it opens no second one).
- A device made his own while the computer was locked is not on the list yet: the phone hears "later"
  (unlock it there once, then it works from here), and "open" by itself the next time it locks. The live
  screen ends when "mine" is taken away, so "later" is heard when it is opened again. (The refusal comes at
  the second step of sitting down. The reason of a refusal at the first step is kept too, but no test
  reaches that line: taking it out on purpose changed none.)
- No press is logged or counted anywhere, on either end.
- A service that hangs cannot hang Portal: one ask waits two seconds at most, then lets the connection go
  and is not repeated; the first ask is made outside the lock that taps to any computer wait for.
- NOT tried anywhere: the phone's real decoder taking the lock screen's picture in the place of the watch's
  (another size in the same stream); Portal's Windows program reaching a real service through the pipe.

## For the phone side (names and fields, for the designer)
- **On the phone: nothing to set up.** No tick, no number, no question. A PC where the switch is on simply
  shows its lock screen when it is locked.
- **On the PC, in Portal's settings: one switch, "Works at the lock screen".** Off at first. Under it:
  "Windows asks for administrator rights once. Your own devices that may control this computer then work at
  its lock screen. Not before the first sign-in after a restart." States: off / Windows is asking / on / could
  not be put in.
- **The PIN field**: appears when the PC says it is locked. One line, dots, a key at a time straight to the
  PC (nothing waits in the field to be sent); never saved, suggested, filled in or copied; no "show" eye that
  keeps the text. Beside it: Enter, Backspace, and "Other sign-in" which is only a tap passed on.
- **States the phone must show**: locked (field shown) / someone else is at the lock screen / a permission
  box is showing ("answer it at the computer"; the picture stops too) / the switch is off on that computer / ended
  after two minutes without a press / ended because the connection dropped (within five seconds).
- **On the PC's lock screen** while a device is there: "Joy Portal: <device name> is using this screen".
