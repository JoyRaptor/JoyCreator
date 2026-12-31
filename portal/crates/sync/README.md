# joyportal-sync

Folders that stay the same on all of one person's devices. No server, no account. The devices talk to each other directly, over whatever connection the app gives them.

This crate is only the engine. It draws nothing, and it does not encrypt: **give it only lines that are already encrypted and only connect devices that the person trusts.**

## The rule above all

**Whenever the engine is unsure, both versions stay.** Every shortcut has to fail in that direction, never towards losing something. What is replaced or deleted goes to a history that every device keeps for itself (180 days, or a quarter of the free room; the last 24 hours always; notes for years).

## The parts

| File | What |
|---|---|
| `core.rs` | the records and all decisions; no disk, no network, no clock |
| `engine.rs` | look, plan, do, settle; putting things right after a crash |
| `disk.rs`, `sys.rs`, `watch.rs` | the real disk on Windows and Android/Linux, and watching folders |
| `zoom.rs` | sending only the parts of a large file that changed |
| `diary.rs` | who did what, and undoing it |
| `odd.rs` | whether a file still is what its name says |
| `hub.rs` | the living service: folders, devices, lines, history, questions to the person |

An app uses `hub::Hub`. `Hub::start` gives the service and a channel of events, `connect` hands it a line to another device, `add` and `accept` share a folder, and `state` says all that a screen needs.

## How it decides

1. **Every change is a small record, and records only ever merge.** Merging gives the same result in any order, twice, or late. Lost, doubled and swapped messages are harmless by nature.
2. **A file has two separate stories: what is in it, and where it is.** A rename here and an edit there combine.
3. **A file's number comes from the path it was born at.** Two devices that already hold the same notes agree without copying anything. A file that nobody else has heard of yet is born anew under the name it is given: so two notes that both began as "Untitled" on two devices, and were named differently there, stay two notes with their names.
4. **A change names exactly the version that was on this disk,** not the newest one the engine has heard of. If something newer was on its way, both stay.
5. **A deletion names the contents it deleted.** Anything else that turns up for that file brings it back.
6. **There is no counter that could be copied.** Each start counts under a new random name, so a cloned computer or a restored backup cannot repeat an old number.
7. **What the folder should look like is worked out from the records,** the same on every device: the names of second versions, two files that want one name, `Note.md` against `note.md`.
8. **Speed comes from hints, truth from comparing.** Devices send what is probably new, then compare one fingerprint of the whole folder. If it differs, they narrow down where.

## How it touches the disk

- The intention is written down and flushed. Then the file is swapped, the old one going to history. Then the folder is flushed, and only then is it "done". After a crash the intention is compared with what is really there.
- No rename can ever overwrite. Windows has a call that swaps two files in one step, but it destroys what somebody saves in that very moment.
- What was swapped out is looked at again. If somebody saved in that instant, it becomes a second version.
- What the disk reports after a step must be exactly what the engine left there. If not, somebody was faster, and the next look takes that in.
- The first look begins only when the watcher listens, and a second full look follows after a minute.
- File numbers are a hint and no proof: Android gives the number of a deleted file to the next new one.
- One program at a time per folder. A second one waits.

## What is never shared

Its own things (`.joyportal`), those of other sync programs, half-written files of other programs, the lists that every device makes for itself (Obsidian's open notes, thumbnails), and everything in a `.joycreator` folder at any depth: Joy Creator's index and Trash. `whose` in `disk.rs` is the whole list. It is not counted, not asked about, and stays where it lies. If an earlier version kept something that is on the list today, it is forgotten on every device, and nobody takes that for a deletion.

## The question after many deletions

If many files vanish within ten minutes (more than 20 and more than a quarter), or all of them, nobody deletes anything elsewhere until a person has answered: all, none, or only some of them. There is no hurry; the question can stay open for days, also over restarts.

- Until then those files are set aside, and everything else goes on in both directions.
- The answer is one step, wholly or not at all.
- A yes deletes exactly the files that were shown. If the list has changed since, it is asked again.
- A file leaves the question by itself when it lies there again, was moved, or was changed or deleted elsewhere. A changed file always wins over an old yes.
- If a new file gets the name of one that is asked about, the old one steps aside as "name (2)" and waits on. Only within two minutes is it taken for a new version of the same file, because some programs delete a file and write it anew when they save.
- If two people answer at the same time, whatever one of them wants to keep stays.

## The question after much damage

A program that destroys or locks files does not delete them, it writes something else into them. So a changed file is looked at: does it still begin like a picture, a PDF, a Photoshop file, is a text still text? If fifty files within ten minutes stop being what their names say, the same question is asked, and nothing of it goes anywhere before a person has answered.

- One damaged file, or a few, are changes like any other: they travel, and the good version is in history.
- A file whose kind is not known is never called damaged, and one that was already odd before is not either: some notes are always locked.
- Files that were locked and got another ending ("sea.jpg" is gone, "sea.jpg.locked" is there and is no picture) are damaged too, and so is one known file that was written over many others.
- The same file again and again counts once.
- "Put them back" brings the good versions back from history or from another device. The damaged ones go to history.
- Until the answer everything else goes on. An unanswered question keeps waiting and decides nothing by itself. If somebody changes such a file on another device meanwhile, the damaged one still waits here.
- What a person has called right is not asked about again, also after a restart, unless the good one lay there in between.
- While the damage is still growing, deletions wait too.
- Where a damaged file lies in the way of something new, that waits for the answer as well.
- A known file that was moved or renamed is never called damaged, whatever its new name promises.

## What happened, and undoing it

Every device keeps a list for itself: who did what, in sittings. A sitting ends after two quiet minutes, or after an hour.

- The list is worked out from what really lay in the folder before and after each step, not from messages. So its steps, one after the other, always lead to what lies there now.
- If it is not known who did something, or nobody did it (a file only made room for another), it says so and names nobody.
- If several devices deleted the same file, while apart or one after the other, the list can name any one of them.
- `put_back` undoes a whole entry, or only the files named, on all devices. A changed file becomes the old one, a deleted one comes back, a renamed one gets its old name, a new one goes to history.
- **Nothing newer is ever written over.** Each file is judged alone. What somebody has changed since stays as it is, and is counted.
- Undoing is an entry of its own, so it can be undone as well, as often as one likes.
- What counts is what a person sees in the list, also if the contents are still on their way here.
- It is written down in one piece. What only another device still has comes when that device is here again. If nobody has it any more, `State::lost` names the file.
- A folder that got its new name only with its files goes when these get their old names back.

`Hub::traces` is for other programs on this device that keep copies of the files, like Joy Creator on the phone: what this program itself took away or renamed here, step by step and as it lay, and until when that is all. What was done here by a person or another program is not in it.

## A longer memory for notes

For text files of up to 1 MB (Markdown, plain text, canvas and a few more) history keeps one version a week for years. A tenth of its room is reserved for them, so that large pictures do not push them out.

## Safe copies

With `Mode::Give` a folder is copied to another device that keeps it safe. What is deleted here stays there. What somebody deletes in the copy is fetched again, and what is changed there becomes a second version. If the first device deletes a photo and uses its name again, the old photo stays in the copy under another name.

In a folder that several devices share among themselves (`Mode::Same`), each device can also be one that only receives: `accept_as` with `Mode::Keep`, or `set_mode` later. It is a safe copy with several givers. What the others delete stays there, what they change comes, and nothing that is done there goes to anybody. If it takes part like the others again, nothing is deleted: whatever is only there goes to all of them. `State::extra` says beforehand how many files that is.

If somebody renames a file on one device while the same file is changed and then deleted on another one, the renamed one stays, as it was there.

## Known limits

- On a Mac the engine cannot listen to a folder yet: a change there is noticed by the look through all of it, every 30 seconds. Nothing gets lost by that, it only takes longer. The same on network drives and sticks.
- Text inside a file is never merged. Links and file permissions do not travel.
- If the notebook of a folder is lost, and at that very time a file that was called replaced or deleted lies there again, and nobody was told of it yet, then that file is brought up to date like any old copy. What lay there goes to history.
- Now and then there is one second version too many: a few in a million simulated runs. That is the safe direction.
- A broken or hostile device of one's own can delete much elsewhere, because the question is asked only where files vanish. The history of the others holds it all.
- On the device where files vanished they are not in history: they were gone when the engine looked. The others have them.
- A safe copy remembers the newest 8 deleted versions for each name.
- While a question about a vanished folder is open, a new *file* with the very name of that folder gets another name.
- On drives that cannot be watched, news can take up to 30 seconds.
- While very many new files keep pouring in, renames and deletions of others can wait until that pauses.
- While thousands of small files are put safely on the drive of a phone, the numbers in the state stand still for some seconds.
- In the shared storage of phones no file has a number that lasts. What gets a new name there while a program has been writing to something else in the folder for more than eight seconds counts as a new file, and as a deleted one once that program is done.
- On Android 11 and later, a file whose name has a letter like Ä keeps telling its old date and length if a program writes to it under other capitals. Such files are therefore read instead of asked, up to 1 MB also at each start. Up to Android 10 two names that differ only in the capitals of such a letter are two files; the second one is not shared, and `stuck` says so.
- If two devices each made a file of the same name while apart, and one of them renamed it after a third device had it, the other one's file goes along with that name, as a second version. Both contents stay.

About damage:

- The first 49 damaged files travel before anybody is asked, and "put them back" does not mean those. The question says how many there were (`Vanished::earlier`), and undoing the entry in the list brings them back.
- Each device counts what is damaged on it, and only that.
- Only the first 4096 bytes of a file are looked at, and only for kinds that are known.
- When a device joins a folder, what lies there is taken as it is.

About the list:

- What comes and goes within two minutes is one sitting, and nothing in the end. So an undoing within two minutes of the change shows on the device that did it, and not on the others.
- Folders with nothing in them are not in the list. They do not come back with an undoing.
- If one of two versions of a file is deleted or replaced elsewhere, or two files wanted one name, the list may name nobody.
- After a power cut the list may have a gap. The files never do.
- `put_back` waits up to a minute for the folder to be free. If it gives nothing back after that, it may still be done later.

A paused folder is let go of entirely: no file in it is held open and nothing listens to it, so that it can be moved or renamed, on Windows too. Then the state says `NotFound`, and `moved` tells where it is.

**Not tested:** a sleeping or closed app on Android 11 and later, SD cards and USB sticks, files over 4 GB on drives that cannot hold them, weeks of use.

## How it is tested

- `core.rs` and `engine.rs` run in a pretend world: several devices, crashes at every step, power cuts that undo the last file moves, old backups, clones, wrong clocks, somebody saving in the worst instant. A separate, simpler book-keeper judges: nothing that a person wrote and never replaced may be missing, all devices are equal in the end, and everything replaced is in history.
- In the *exact worlds* people act one after the other, so it is known which files must lie where, which must be gone, and what must be asked. There, one file too many is a fault as well.
- 99 mistakes can be put in on purpose (`FLAW=n`), each taking one rule out. A test that does not notice them proves nothing. For most of them a world is kept that goes wrong only without that rule, and these run in every test (`every_rule_is_needed`; `find_worlds` finds new ones). Five (9 and 21 to 24) are second nets below other rules.
- The service runs on real folders, with lines that break, damage and delay, with programs that save while the engine works, and with forced kills.
- Five independent reviews. All that they found is repaired, and their tests are part of these.

```
cargo test --offline --lib
cargo test --offline --test pretend                                                3,000 worlds, plus those that once failed
CASES=1000000 SEED=1 cargo test --offline --test pretend pretend_world             many; TIGHT=1 dense, WILD=1 wild, ONLY=seed one world, FLAW=n with a mistake
CASES=1000000 SEED=1 cargo test --offline --test pretend safe_copies               with safe copies
CASES=1000000 SEED=1 cargo test --offline --test pretend questions                 with questions and answers
CASES=1000000 SEED=1 cargo test --offline --test pretend questions_and_copies      both
CASES=100000 SEED=1 cargo test --offline --test pretend calm_same                  exact worlds
CASES=100000 SEED=1 cargo test --offline --test pretend calm_copies                exact worlds with safe copies
CASES=100000 SEED=1 cargo test --offline --test pretend calm_undo                  exact worlds with undoing (calm_undo_copies: and safe copies)
CASES=100000 SEED=1 cargo test --offline --test pretend calm_damage                exact worlds with damage (calm_damage_copies: and safe copies)
cargo test --offline --release --test live -- --test-threads=3                     the service on real folders, about 5 minutes
CASES=30 SEED=71 cargo test --offline --release --test live bad_lines              lines that break and damage
CASES=60 SEED=41 cargo test --offline --release --test real                        the real disk, with forced kills
cargo test --offline --release --test zoom
SEED=1 CASES=160 AT_ONCE=5 cargo test --offline --release --test live t30_wild -- --ignored      random runs of the whole service
cargo test --offline --release --test live many_files -- --ignored                 50,000 files, about 9 minutes
cargo test --offline --release --test live many_gone -- --ignored                  20,000 of 25,000 files vanish, about 5 minutes
```

The pretend worlds are slow without optimization. In a workspace, set `opt-level = 3` for the test profile in the root `Cargo.toml`; Cargo ignores profiles in member crates.
