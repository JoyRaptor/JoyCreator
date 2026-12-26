# Who builds what in Part 1

Each piece is its own crate in `crates/`. A helper edits only its own crate, plus one line each in the root
`Cargo.toml` and `LICENCES.md` for a new library. Nobody edits `contract`, `link` or `pretend` without asking: those
three have one keeper. Missing something in them? Write down what and why, and use a stand-in in your own tests
meanwhile.

## How to work

```powershell
$env:RUSTUP_HOME='C:\DevTools\rustup'; $env:CARGO_HOME='C:\DevTools\cargo'; $env:CARGO_BUILD_JOBS='4'
$env:Path="C:\DevTools\cargo\bin;C:\DevTools\Git\cmd;$env:Path"
cargo +stable-x86_64-pc-windows-gnu test
cargo +stable-x86_64-pc-windows-gnu clippy --all-targets -- -D warnings
cargo +stable-x86_64-pc-windows-gnu fmt --check
```

When Microsoft's build tools are here, leave out `+stable-x86_64-pc-windows-gnu`. Nothing in the project names a
toolchain, so no file changes.

Rules for every piece:

- Take `Allowed`, never a bare `Message`, wherever something is *done*.
- Test against `joyportal-pretend`, as a **dev-dependency** only. `crates/pretend/tests/behaviour.rs` and
  `letting_go.rs` show how.
- Call `Conn::next` (or `Talk::listen`) one event at a time and act before the next.
- Logic apart from Windows: everything that decides sits behind a small trait and is tested without the real pointer,
  keys or clipboard. The part that touches Windows is thin.
- Copy the misbehaviour tests that concern your piece and add your own.

## The pieces

| Crate | Piece | Needs | Done when (tested with pretend devices) |
|---|---|---|---|
| `net` | The real connection: implements `Link` and `Network` with iroh | Microsoft's build tools | All 9 points of CONTRACT chapter 3 and the list below, each with a test on 127.0.0.1: wrong key fails, early data is off, port mapper is off, a full files lane does not delay input, 9th stranger waits. The `pretend` device passes its tests over it |
| `finder` | Finding and staying connected | `net` | Finds at home, reconnects by itself after sleep, says direct or relayed, asleep after 15 s, "pair again" when the other side answers `NotPaired` (or, where that is switched off, after three calls that ended at once), and then no more dialling; no name ever goes out unencrypted |
| `trust` | Saving pairings; the device's own key; opening pairing | – | Keys lie in Windows' key store, not in a readable file; a damaged file lets nobody in; removal holds after a restart; words come from `getrandom` |
| `files` | Sending and receiving | – | 1,000 small files, one of 10 GB (made up, not on disk), empty folders, names in all scripts; cut 50 times at random places and the fingerprint is right; survives a restart of either side; full disk; never overwrites; a link inside the receive folder does not lead out |
| `clips` | Omniclip list, no Windows in it | – | Newest pastes; same content once; marked items never leave (a test that reads the bytes sent); list is limited in size; forgets when asked |
| `clips-windows` | Reading and setting the real clipboard | `clips` | Notices the marks for passwords. Tested by hand only, with the owner's agreement |
| `control` | What is held, moving, scrolling: no Windows in it | – | Everything is let go after a cut, after removal and when the right goes; no key is ever stuck, tried with random cuts |
| `control-windows` | The real pointer, keys, volume, playing | `control` | A window of our own receives what was sent. By hand, with the owner's agreement |
| `browse` | Allowed folders, lists, small pictures, newest things | – | Nothing outside the allowed folders through `..`, links, junctions, short names (`PROGRA~1`) or folders swapped while reading; read only; 10,000 files in a folder; a broken picture does no harm |
| `focus` | Which program is in front | – | Pop-ups and save boxes are ignored; titles never reach the log |
| `layouts` | The layout file and what runs it, no Windows in it | – | Every step kind (tap, hold, let go, turbo, stay held, sets), sticks and pads by simulated finger; never changes under a finger; outputs only contract messages; a broken file is refused with a reason |
| `hop` | Edge hopping | `control` | Two pretend computers with different screens; the pointer comes home after a cut; never with a button down; on/off switch |
| `engine` | Puts the pieces together, `Ask` and `News` | all | Runs all of the above between two engines in one program |
| `cli` | A command line to try it | `engine` | The owner's test sheet can be followed |

**First, side by side:** `trust`, `files`, and, once the build tools are here, `net`. Beside them the pen test of
Part 2. **Then** `finder`, `clips`, `control`, `browse`, `focus`, `layouts`. **Then** `hop`, `engine`, `cli` and the two
Windows crates.

Only `net` needs the build tools for certain. Until it exists everything else runs over the pretend network.

## What the check added: each of these MUST have a test

**`net`**

1. **Nothing reaches the iroh project's servers (n0) when relay and look-up are off, or our own.** Run it with both off,
   with both our own, and with one of each, and look at every address and name it tries to reach. The settings are
   `Ask::Far` (CONTRACT chapter 9). An access key never reaches the log. Until the owner has chosen, both are off.
2. The wire details of CONTRACT chapter 3: the protocol name, who opens which stream, and the byte that names the lane.
3. A disk that is made slow on purpose while a big file comes in: keys and pen still arrive in time. One loop reads all
   lanes today, and a `Link` cannot be told to hold back files. If keys are late, say so; `link` then needs a change.
4. The rule for two connections with one device (the smaller key decides), when both dial at the same moment. `finder`
   tests it too.

**`trust`**

- The setting "tell unknown callers that they are not paired" (`Ask::AnswerUnknown`) is saved; on at first.
- The devices that were removed (`Door::removed`, at most 64) are saved, and given back with `Door::remember_removed`.
- `Desk::open`, `ask`, `shut` and `tick` give back steps, and a `Step::Send` names its device. Carry out all of them,
  also the ones that end an earlier pairing. When nobody is connected, call `Desk::tick` every second.
- `Step::TakenBack` is shown with an offer to remove the device. It never removes it by itself (CONTRACT chapter 10).
- `NotPaired` from a device never removes or changes a saved pairing. The owner sees it, with an offer to pair again.

**`files`**

1. **`desktop.ini`, shortcuts (`.lnk`, `.url`, `.scf`) and `autorun.inf`:** they can make Windows Explorer contact
   another computer as soon as a folder is opened, and the name rules let them through. Show with a test that opening
   the receive folder contacts nobody. How (another name, the mark "came from another computer", no hidden or system
   attribute) is for this piece to work out.
2. **Unfinished transfers pile up:** the limit of 256 is per connection. A device that connects again and again must also
   meet a limit per device, in number and in bytes on the disk.
3. A slow disk holds up neither keys nor pen (with `net`, above).
4. An existing file is never overwritten, not even when two devices send the same name at once.
5. A transfer belongs to one connection. It is offered again only when that one has ended, on the newest that is greeted;
   the receiver then no longer counts what comes over the old one. Two connections at once, and one closing, lose
   nothing.
6. A name changed by `Name::tidy` is shown to the owner. Two names that become the same both arrive.

**`clips`**

1. A device offers only what was copied on itself; the door refuses other offers. An id that belongs to another origin's
   clip is ignored.
2. The fingerprint of fetched text or a picture is checked before it is pasted.
3. **Copied files and folders** (`ClipFolder`, `ClipWant`): the path rules of files; nothing outside what was copied,
   also not through a shortcut, link, junction, short name, or a folder swapped while reading; nothing once another
   thing is on offer or the clip was forgotten; only with the ClipTake right; at most 128 entries in one answer. The
   pretend device shows all of this except links, because its disk has none. `browse` has the same work to do: share the
   code.
4. **Forgetting is said again** at each meeting, for the last 128 clips forgotten here, and a late offer does not bring
   one back. Both lists are saved.

**Every piece that acts**

- Call `Talk::listen` at least once a second, and `Talk::tick` right after changing rights or removing a device.
- Obey `Heard::LetGo`, `Heard::Lost` and `Heard::Closed` at once. `Allowed::about` says which question was refused.

- Keep what is held, visits and waiting answers per *connection*, not per device. `link::pick` says which connection a
  message takes, `link::spares` which one to close; ask it after each round. `Heard::LetGoThere`: press again and begin a
  new stream. A `Heard::Pairing(Step::Send(..))` is for another device, or for another connection with this one: pass it
  on over the one that `link::pick` gives.
- Offer the clips of this device again at every `Heard::Ready`, with the present `held_by` (CONTRACT chapter 8).

**For later: breaks nobody noticed, and one small way in** (third look, `reports/part-0-check-3.md` on its branch). None is
a fault in the code today; each needs a test, or a thought, before the piece that relies on it is finished.

1. A late No is shown even after the two minutes.
2. Only 1 offered clip is remembered for `ClipHeld`, not 256.
3. Only 1 forgotten clip is remembered, not 128.
4. Devices we know from before use up the ten answers for unknown ones.
5. A late No is shown although the owner has removed the device meanwhile.
6. A *paired* device with ClipGive can push out, with 128 others, what a device was told to forget; a late offer can then
   bring that clip back.

## What only the owner's real devices can show

1. Whether two devices find each other on the home Wi-Fi, and whether Windows' firewall asks something.
2. Delay from finger to screen, and whether a big file makes the pointer stutter. Our promise ends where the network's
   own queues begin.
3. Whether it goes direct from mobile data, or over a relay, and how that feels.
4. A phone falling asleep in the middle; battery; Samsung stopping background apps.
5. Which password programs really mark what they copy.
6. The pen: pressure, lean and feel in Krita and ZBrush.
7. The other hand on a layout: whether vibration and size are right.
8. Different keyboard layouts, and programs that run as administrator, which refuse input from ordinary programs.
