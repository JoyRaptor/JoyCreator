# Part 1, `trust`: the device's key and the list of paired devices

25 December 2026. Branch `trust`, from `310415c`. No network, no window, no administrator rights, nothing at startup.

## What it does

- **The key.** On the first start Portal makes a key. That key *is* this device. It lies in Windows' Credential Manager,
  never in a file.
- **The list.** Who is paired, what each may do, who was removed, and the setting "tell unknown callers that they are not
  paired". It is a file in `%LOCALAPPDATA%\Joy Portal`.
- **Pairing.** Opening, asking and answering, each time with fresh random bytes from the system.

## What protects the key, and what doesn't

**Protected against:** another person with their own account on this computer; somebody who takes the disk out or copies the
files and doesn't have your Windows password.

**Not protected against:** a program that runs as you. It can ask Windows for the key just as Portal does. Nor against
somebody at your unlocked computer, or an administrator who means harm.

**One small thing to know:** the library marks its entries so that, in company networks with "roaming profiles", Windows
may carry them to your other computers. At home that doesn't happen. The library's newer version can switch it off, but
can't be built here yet (see below).

## What happens when something goes wrong

| What | Portal then |
|---|---|
| Power cut while saving | The old or the new list, never half of one |
| List damaged, cut, changed or from another computer | Nobody is let in. The file is kept under another name. The key stays |
| An older list is put back | Refused in the same way, so a removed device doesn't come back |
| List gone, or its number gone | Nobody is let in, and it says so |
| Key gone or damaged | It says so and stops. It makes a new key only when told to, and keeps the old list aside |
| Windows' store or the disk doesn't answer | It stops, changes nothing; try again later |
| The list is from a newer Portal | It stops and leaves the file alone |
| A second copy of the program | Refused until the first one ends, also after a crash |
| Disk full just when you remove a device | The device is out at once. The old list is made worthless, so after a restart it can't return. If even that fails, Portal says that it could come back |

## What remains of "going back to an older list"

Windows' store holds the number of the last list. **Whoever puts back the file and Windows' store together brings back that
whole day, and Portal can't see it.** Restoring an image of the whole disk does exactly that. After such a restore, look
through the list of devices. A program running as you could do it on purpose too. Only a second place outside this computer
could prevent it.

## Decisions others have to live with

1. The program calls `Trust::save` after every round of listening. It writes only when something changed. On this busy
   computer one save took a second or more, so it **must not run on the thread that moves the pen**. It doesn't hold the
   door while it waits.
2. Removing counts at once, before saving. `NotSaved` must be shown, and `save` called again.
3. What was wrong with the list stays readable (`trouble`) until the program ends, so that the owner surely sees it.
4. `Ended(Broken)` is told as "it didn't work, begin again". No ending blames the other device.
5. When the number is missing the list is refused, though it may be fine. Careful, at the price of pairing again.
6. A new device may only send files: one line, `NEW_DEVICE_MAY` in `trust.rs`. "Yes on both devices" is a rule of the
   contract; next to that line it says how it could be changed. Nothing saved would change with either.
7. `net` gets the key as 32 bytes from `DeviceKey::secret`. It must not write or log them.

## Libraries

Five new ones, all with fitting licences, listed in `LICENCES.md`. **None needs a C compiler.** But the newest `keyring` and
`getrandom` don't build with the present tools: a helper program that comes with Rust fails for want of an assembler. I
didn't work around that but took the line before of each, which brings Microsoft's ready-made files. That `keyring` is 17
months old. **When Microsoft's build tools are here, move to the newest.** What is stored stays readable, as far as their
code shows; that was not tried.

## Tests

**Unfinished: work was paused here on 25 December 2026.** Up to commit dd3a9dd, 24 tests with a pretend disk and store and 6 with
the real Windows store passed. Two tests were added after that and have NOT been run or built:
`a_first_start_cut_short_and_a_first_save_cut_short_lose_nothing` and
`the_list_is_never_missing_or_half_while_it_is_being_saved`. They are for the two planted breaks nobody noticed
(`cut-first-start`, `real-swap-not-one-step`). Of 49 planted breaks 48 were run: 46 noticed, 2 not. The last,
`delete-does-nothing`, was not finished.

**A fault still open: the tests' own cleaning up isn't reliable.** Afterwards 22 test entries were still in Windows' store, 5 of
them from ordinary runs, the others from planted breaks and stopped runs. `Trial::drop` throws the error of `delete` away, so
the cause is unknown. All 90 names ever used were then looked up one by one: none is left. Find the cause before running
`tests\windows.rs` again, and run `nothing_is_left` after every run.

**Next step:** first the mends A to D on `part-0` (see its last commit), then bring `trust` onto it, find this fault, and run
the two new tests and the last three planted breaks.

## Not checked

- A real power cut. The tests end the program at any moment and imitate a power cut in memory; the disk itself was not
  tested. A drive that says "written" too early can still lose the newest list.
- Another Windows account, a changed or reset Windows password, a computer in a company network, a restored disk image.
  After a password *reset* by an administrator, Windows may lose the key; Portal would then say so.
- Windows 11, Android, and a build with Microsoft's tools.
- Whether pieces of the key stay in memory after use. Our own copies are wiped; the library's and Windows' are not ours.
- Virus scanners or backup programs that hold the file open. Saving then fails, is told, and is tried again.
- Several hundred devices or more for speed. More than fit into 1 MB are refused when saving.

## For the owner

- May a new device only send files, until you allow more?
- Must you say yes on both devices? It costs one more tap and is what keeps out somebody in between.
