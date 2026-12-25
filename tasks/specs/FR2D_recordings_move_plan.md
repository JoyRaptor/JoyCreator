# FR2-d: moving the old recordings, a plan for review

2026-12-23, remote-freedom. **Reviewed the same day by the orchestrator: build it, and stop after proof step 3.** No real old
take moves on any phone until those results have been seen. What was decided is at the end.
It replaces the sketch in the FR2-d row of [POINTS](../POINTS.md) ("step 3: rename in place").

## The short version

- Old takes sit in `Android/data/<app>/files/FadCam/`. New ones, when no Joy Creator folder is chosen, go to
  `files/Joy Creator/` beside it. Since 12-11 the app reads both.
- The row planned to rename the first into the second. **I recommend not doing that.** It fixes a name few people
  can see, and leaves the takes where **uninstalling the app deletes them**.
- **Move them into the person's own Joy Creator folder instead**, where every other piece of work lives and an uninstall
  does not reach. The same move covers both inside folders, so it also rescues takes made before a folder was chosen.
- Every take is copied, checked byte for byte, and put to use before its original is touched. Originals wait for a
  later start, and then go to the app's Trash instead of being deleted.
- It never starts by itself. The person is shown how many takes and how much room, and says yes.

## Who this is for

A new install from Play never had a `FadCam` folder, so the old name matters only on phones that ran our earlier
builds: the owner's and the test phones. The second half is for everybody: anyone who recorded before choosing a folder.

A Play install is also a different app to Android and cannot read the test app's inside folders. If the owner changes
over before this move, the takes in the old app stay behind. **So the move has to come before that change-over**
(FREE-2 design, step 4).

## What moves

From both `files/FadCam/` and `files/Joy Creator/`, finished takes only:

| Inside the app | Goes to |
| --- | --- |
| `Camera/` (Back, Front, Dual), old `Dual/`, `Screen/`, `Stream/`, loose films at the top | where new recordings go: the folder's Recordings folder, or its top |
| `FadShot/` photos and screenshots, `MiniApps/` QR pictures | the same place, as new photos do |
| `Faditor/` (converted, merged, exports) | the folder's place for exports |

Names stay exactly as they are, `FadCam_2026…` included: the person may know them, and the app reads them. The film's
date is kept, or written in the log if Android refuses to set it, so the Library's order does not change.

## What never moves

- A take being recorded, any file that changed in the last ten minutes, and `temp_` or half-written files.
- Empty and unreadable files. They stay, and the log names them.
- Smart Detection's pictures (`FadCam/Forensics/Snapshots`). Their database holds full paths, and they are working
  files. They need their own small step; until then the old folder stays, holding only those.
- Projects, Joy Brush drawings, the Trash, TextLab's exports and everything else under `files/`.
- Anything in a folder the person picked themselves, and shared folders: `FadCamFolderMove` already covers those.
- Nothing at all while the Joy Creator folder is missing, unreachable or full.

## How one take moves

One at a time, on the folder's own thread, never while a recording or an export runs.

1. **Room.** The folder must have the take's size plus 500 MB free. If not, this batch ends here (see "Little room").
2. **Write the intention** in the log: from, to, size, SHA-256.
3. **Copy** under a temporary name, and flush it to storage.
4. **Check** by reading the copy back: same size, same SHA-256. If not, remove the copy; the original stays.
5. **Give it its name.** A clash gets " 2"; nothing is ever overwritten. A copy already there with the same bytes is used.
6. **Point everything at the copy** (next table), then log `copied`.
7. The original stays, hidden from the Library while its checked copy is there, so no take shows twice.
8. **On a later start, at least a day on:** check the copy again, check nothing still names the original, then move the
   original to the app's Trash and log `trashed`. From there the person's own Trash rule applies.

### Everything that remembers where a take is

This is the real risk. The film is easy to move; the links are easy to miss.

| What | Today | What the move must do |
| --- | --- | --- |
| Saved Studio projects | `StudioMirror.repointOthers` rewrites them | reuse, but have it **report failures**: it only logs them |
| Projects opened later, Undo history | `rememberMoved` + `healMovedOriginals` | reuse, but save with `commit()` and check it: `apply()` can be lost if the phone dies |
| A project's `.bak` and earlier versions | not seen to be healed | prove with a test that fails first; fix if it does |
| A project open in the editor | not covered | skip its takes until it is closed |
| Library list (lengths, thumbnails) | saved list, by address | swap the row's address, keep its length |
| Edits made in the player (`EditStackStore`) | follows a rename inside the folder only | extend to a take coming in; otherwise its edits vanish from view |
| "Made from" trail (`TrailStore`), "opened" marks | by address | swap the address |
| Items already in the Trash | remember their old place | leave; `whereItWas` makes the folder again if needed |
| Smart Detection's events (`current_uri`) | by address | swap the address |

If any step in this table fails for a take, that take is `kept`: the original stays for good and its links are put back.

## If the phone dies halfway

The rule: **at every moment the original is whole, or the checked copy is, or both.** The log is saved whole after each
line, and read first on the next start.

| It dies… | What is on the phone | The next start |
| --- | --- | --- |
| before or during the copy | the original, perhaps half a copy | removes the half copy, starts that take again |
| after the check, before the name | the original, a whole unnamed copy | the same |
| after the name, before the links | both; projects use the original | sees the same bytes, does the links |
| part-way through the links | both; some projects use each. **All of them play** | does the rest; doing one twice changes nothing |
| after `copied` | both | waits its day |
| while the original goes to the Trash | the copy, and the original in one place or the other | finishes it, or leaves it |

Because originals outlive the link changes by at least a day, no order of failure can leave a project pointing at nothing.
A plain rename has no such cushion: the old address stops working before the last project has been told.

### Interrupted by us or by the folder itself

| It happens… | What the move does |
| --- | --- |
| An app update or a phone restart | The same as dying at that moment: the table above, read from the log |
| Cloud sync renames the copy, or takes it out of the folder | The copy is looked for by size and SHA-256. Found: the links and the log follow it. Not found: links go back to the original, which stays |
| Cloud sync keeps only a stand-in and downloads it again later | A copy counts as whole only when all its bytes are read back. If that fails, the original stays and it is tried again on a later start |
| The folder's app changes or replaces the copy | The SHA-256 differs: the original stays for good, and the log says why |
| **An older build is put back on top** | Before the originals go it finds both; afterwards the copies in the folder. The log and the marks are files of their own, so an older build never trips over them. When the newer build returns it reads the log and goes on |

## Little room

One take can be 2 GB and a phone may have 7 GB free, so originals and copies often cannot both fit.

- **Said before it starts:** how much all the takes need, how much is free, and in how many goes it can be done.
- **Batches.** As many takes as fit, oldest first, always leaving 500 MB. Then it waits: that batch's day passes, its originals leave,
  and the next start goes on. The day is never shortened by itself.
- **The Trash holds room too.** Originals go to the app's Trash, which empties itself after 30 days unless the person chose otherwise. So
  on a full phone the next batch can wait that long. The page says so, with how much is waiting there and a way to open the Trash.
  We never empty it for them.
- A take that is bigger than all the free room is named, and stays where it is.

## How it is undone

- **Any time before the originals go:** "Put them back" points everything at the originals and moves the copies to
  the Trash. If a copy has been changed since, it is kept and the log says so.
- **While they are in the Trash:** the same, after restoring them to where they were.
- **After the Trash is emptied:** the takes stay in the Joy Creator folder. Nothing is lost.
- **By hand:** `Moved recordings.txt` in the folder lists every take in plain lines: where it was, where it is, when.
- Going back to an older build is safe before the originals go. After that, the older build still lists the takes, because
  they are in the Joy Creator folder.

## What the person sees

One quiet offer from Joybot, and the same thing on the Space page: *"14 recordings (3.2 GB) are inside the app, where
uninstalling would delete them. Move them to your Joy Creator folder?"* **Move them** / **Not now**. A count while it runs,
and it can be stopped after any take. No for now means no; it stays on the Space page and is not asked again.

It needs room for the copies until the originals go. When there is not enough for all, it goes in batches ("Little room").

## What is reused

`LegacyFolderMove` has the right bones (dry run, log, two starts, checked copies) and its tests, but it works on plain
files, and the Joy Creator folder is reached through Android's picker. So: its rules and log, `StudioMirror.bringIn`'s
way of placing and checking a file, `RenameLinks` for the links. One new class for the rules (plain Java, tested on the
PC) and one for the phone. `LegacyFolderMove`'s own behaviour does not change.

"Bring in" alone is not enough: it only handles takes used in a project, one project at a time.

## Proof, in this order

1. **PC tests, failing first:** killed at every row of the tables above; batches on a full phone; a copy renamed, half there or changed by sync; a clash; a short copy; a full disk; a project
   that cannot be written; an open project; run twice; put back at each stage. After each one, count the takes and compare
   their SHA-256 with the start.
2. **Emulator:** made-up takes in both inside folders, a project and a player edit using them. Kill the app mid-copy and
   mid-links, install over it, reopen, check everything plays. Put an older build on top half-way: every take must be listed. Then put it all back.
3. **Note 9, TEST takes only,** with the real old takes untouched: the dry run lists them, and is compared by hand.
4. **Note 9, its real old takes.** It is the sandbox phone. Fingerprints of every take are written down first.
5. **The owner's Note 20, last, by the owner's own tap,** after the backup on the PC has been checked file by file against the
   dry-run list.

## Decided (orchestrator, 12-23)

1. Into the Joy Creator folder, not the rename.
2. Build now, stop after proof step 3. The owner's Note 20 is last, by the owner's own tap.
3. The line on the Space page: yes, now, before the rest.
4. Added: little room, interruptions by us or the folder, and an older build put back.

## What the review was asked

1. **Where they go:** the Joy Creator folder (recommended), or the row's rename in place.
2. **When:** nobody loses anything by waiting, as long as nobody uninstalls. I suggest after launch for everyone, and
   before the owner changes to the Play app for the owner's phone.
3. **Meanwhile:** is a line on the Space page saying these takes would go with an uninstall worth having now? It is small, moves nothing,
   and covers the only real danger there is today.

## Checked and not checked

Read in the code: both folders are read; what `repointOthers`, `rememberMoved`, `bringIn`, `LegacyFolderMove` and
the Trash do; where the links in the table are kept. Not run: any of the move. The Note 9 check that old takes are listed
failed on 12-11, most likely because the check pushed in a file the Library's saved list could not know about; a better
one is queued today. Android deleting `Android/data/<app>` on uninstall is Android's rule; the app also asks Android to
offer keeping it (`hasFragileUserData`), a box that is easy to miss.

## Built and proven so far (12-23, branch `claude/recordings-move`, not on joy-creator)

**Held:** `RecordingsMoveRun.REAL_TAKES = false`. On any phone only films named "TEST fr2d…" can move ("TEST…" alone was too wide: the Note 9 holds 23 TEST films of other sessions; the check stopped before moving any). It is turned on only after the lead has seen these results.

| Proof step | Result |
|---|---|
| 1. PC tests | 6134 checks pass (`tools/joyfolder-tests`, RecordingsMoveTests). The move is killed in 72 places, putting back early in 50, putting back late in 56; every film and project is whole each time. Nine safeguards were taken out one by one and the tests failed each time. One was missed at first (putting back that stays half done); the test was tightened |
| 2. Emulator | `takes_move`, 14 of 14 on 74e70fcf2b (run 51464982372): killed with 4 of 40 projects told; killed 17 MB into a 600 MB film, after the app was installed over itself; then finished. Projects and their .bak follow, Android opens the new link and gives the right bytes, player edit and file dates kept, the Library shows each film once, Trash only after the day, put back whole, little room respected, films that are not ours stay. `capture_takes_move_recording`, 4 of 4 (run 51469093649): nothing moves during a real recording and Joybot says why; it moves once the recording stops |
| 3. Note 9, TEST films | 10 of 10 on 74e70fcf2b (`1433-fr2d-move3-note9`): killed 25 MB into a 315 MB film; this afternoon's build without the move (42b2d2743) put on top found all three films and the project; the new build finished; Trash after the (pretended) day; all put back. The 27 real films inside the app: the dry run held and listed every one, and names, sizes and dates were the same afterwards |
| 2b. Emulator, a folder that meddles | sync walk, 10 of 10 (run 51487355399): the copy renamed by another app, and half fetched, during its day. Found and mended there: a renamed copy was looked for by a link that no longer existed |
| 4. Note 9, its real old films (12-24) | **Moved, the day still running** (`1459-fr2d4-move-note9`). All 32 films (76.9 MB) were first copied to the PC, fingerprints equal. Then five batches: 32 of 32 whole in the folder, 32 of 32 originals still whole, none let go before its day. 1361 project files compared before and after: 3 use the films, all 3 right, no other link changed. **One fault found:** the folder already held 6 of the films under a later date (two by weeks, four by a second), and the move left that date. Mended, tests failing first; films already moved get their date back just before the original goes |
| 4c. The day after | waits for a real 24 hours (`fr2d4-dayafter-note9.ps1`) |
| 5. The owner's Note 20 | not started; the owner's own tap |

**Different from the plan above:**
- The log is inside the app (`files/recordings_move/log.txt`), not in the folder: two phones that share a synced folder must not mix theirs. The folder gets the same in plain words (`.joycreator/Moved recordings.txt`).
- It starts from `FadCamFolderMove.runOnce`, so MainActivity is untouched.
- Nothing moves while a project is open, a film is exported or a recording runs.

**Found by the Note 9 and mended:** a recorder that dies leaves "recording in progress" on for good (15 hours old there), and the camera's service lives while nothing is recorded; together they stopped the move without a word. Only a recorder in the foreground counts now, and the Space page says what is in the way.

**Not proven on a phone:** a real cloud service renaming or half-fetching a file (an emulator folder that does it was used); a real day passing (runs now); a full phone (pretended on the emulator).

**Good to know:**
- Deleting the copy in the folder during its day brings the original inside the app back into view at a later start.
- With Trash set to delete at once, the original is gone for good when its day has passed.
- On a full phone the originals sit in Trash for up to 30 days, so the next go waits unless Trash is emptied. The Space page says so.
- Joybot does not offer the move yet.
