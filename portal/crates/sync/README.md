# joyportal-sync

Folders that stay the same on all of one person's devices. No server, no account. The devices talk to each other directly, over whatever connection the app gives them.

This crate is only the engine. It draws nothing, and it does not encrypt: **give it only lines that are already encrypted and only connect devices that the person trusts.**

## The rule above all

**Whenever the engine is unsure, both versions stay.** Every shortcut has to fail in that direction, never towards losing something. What is replaced or deleted goes to a history that every device keeps for itself (180 days, or a quarter of the free room; the last 24 hours always).

## The parts

| File | What |
|---|---|
| `core.rs` | the records and all decisions; no disk, no network, no clock |
| `engine.rs` | look, plan, do, settle; putting things right after a crash |
| `disk.rs`, `sys.rs`, `watch.rs` | the real disk on Windows and Android/Linux, and watching folders |
| `zoom.rs` | sending only the parts of a large file that changed |
| `hub.rs` | the living service: folders, devices, lines, history, questions to the person |

An app uses `hub::Hub`. `Hub::start` gives the service and a channel of events, `connect` hands it a line to another device, `add` and `accept` share a folder, and `state` says all that a screen needs.

## How it decides

1. **Every change is a small record, and records only ever merge.** Merging gives the same result in any order, twice, or late. Lost, doubled and swapped messages are harmless by nature.
2. **A file has two separate stories: what is in it, and where it is.** A rename here and an edit there combine.
3. **A file's number comes from the path it was born at.** Two devices that already hold the same notes agree without copying anything.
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

## The question after many deletions

If many files vanish within ten minutes (more than 20 and more than a quarter), or all of them, nobody deletes anything elsewhere until a person has answered: all, none, or only some of them. There is no hurry; the question can stay open for days, also over restarts.

- Until then those files are set aside, and everything else goes on in both directions.
- The answer is one step, wholly or not at all.
- A yes deletes exactly the files that were shown. If the list has changed since, it is asked again.
- A file leaves the question by itself when it lies there again, was moved, or was changed or deleted elsewhere. A changed file always wins over an old yes.
- If a new file gets the name of one that is asked about, the old one steps aside as "name (2)" and waits on. Only within two minutes is it taken for a new version of the same file, because some programs delete a file and write it anew when they save.
- If two people answer at the same time, whatever one of them wants to keep stays.

## Safe copies

With `Mode::Give` a folder is copied to another device that keeps it safe. What is deleted here stays there. What somebody deletes in the copy is fetched again, and what is changed there becomes a second version. If the first device deletes a photo and uses its name again, the old photo stays in the copy under another name.

## Known limits

- Text inside a file is never merged. Links and file permissions do not travel.
- If the notebook of a folder is lost, and at that very time a file that was called replaced or deleted lies there again, and nobody was told of it yet, then that file is brought up to date like any old copy. What lay there goes to history.
- Now and then there is one second version too many: a few in a million simulated runs. That is the safe direction.
- A broken or hostile device of one's own can delete much elsewhere, because the question is asked only where files vanish. The history of the others holds it all.
- On the device where files vanished they are not in history: they were gone when the engine looked. The others have them.
- A safe copy remembers the newest 8 deleted versions for each name.
- While a question about a vanished folder is open, a new *file* with the very name of that folder gets another name.
- On drives that cannot be watched, news can take up to 30 seconds.
- While very many new files keep pouring in, renames and deletions of others can wait until that pauses.
- If two devices each made a file of the same name while apart, and one of them renamed it before they met, it may get its first name back. Both contents stay.
- If a file has two versions side by side, bringing back an older state always replaces the main one, also when it was asked for the other. What it replaces goes to history.

**Not tested:** Android newer than 10, a sleeping or closed Android app, SD cards and USB sticks, files over 4 GB on drives that cannot hold them, more than two real devices at once, weeks of use.

## How it is tested

- `core.rs` and `engine.rs` run in a pretend world: several devices, crashes at every step, power cuts that undo the last file moves, old backups, clones, wrong clocks, somebody saving in the worst instant. A separate, simpler book-keeper judges: nothing that a person wrote and never replaced may be missing, all devices are equal in the end, and everything replaced is in history.
- In the *exact worlds* people act one after the other, so it is known which files must lie where, which must be gone, and what must be asked. There, one file too many is a fault as well.
- Every world that once failed is kept and runs in every test.
- 61 mistakes can be put in on purpose (`FLAW=n`), each taking one rule out. A test that does not notice them proves nothing. 56 of them are noticed; the other five (9 and 21 to 24) are second nets below other rules.
- The service runs on real folders, with lines that break, damage and delay, with programs that save while the engine works, and with forced kills.
- Four independent reviews. All that they found is repaired, and their tests are part of these.

```
cargo test --offline --lib
cargo test --offline --test pretend                                                3,000 worlds, plus those that once failed
CASES=1000000 SEED=1 cargo test --offline --test pretend pretend_world             many; TIGHT=1 dense, WILD=1 wild, ONLY=seed one world, FLAW=n with a mistake
CASES=1000000 SEED=1 cargo test --offline --test pretend safe_copies               with safe copies
CASES=1000000 SEED=1 cargo test --offline --test pretend questions                 with questions and answers
CASES=1000000 SEED=1 cargo test --offline --test pretend questions_and_copies      both
CASES=100000 SEED=1 cargo test --offline --test pretend calm_same                  exact worlds
CASES=100000 SEED=1 cargo test --offline --test pretend calm_copies                exact worlds with safe copies
cargo test --offline --release --test live -- --test-threads=3                     the service on real folders, about 5 minutes
CASES=30 SEED=71 cargo test --offline --release --test live bad_lines              lines that break and damage
CASES=60 SEED=41 cargo test --offline --release --test real                        the real disk, with forced kills
cargo test --offline --release --test zoom
SEED=1 CASES=160 AT_ONCE=5 cargo test --offline --release --test live t30_wild -- --ignored      random runs of the whole service
cargo test --offline --release --test live many_files -- --ignored                 50,000 files, about 9 minutes
cargo test --offline --release --test live many_gone -- --ignored                  20,000 of 25,000 files vanish, about 5 minutes
```

The pretend worlds are slow without optimization. In a workspace, set `opt-level = 3` for the test profile in the root `Cargo.toml`; Cargo ignores profiles in member crates.
