# FOLDER-delete: what is deleted from the folder goes to the Trash

The rule: what is deleted from the synced Joy Creator folder goes to Joy Creator's Trash on the other devices, never comes back by
itself, and can be taken back from the Trash. Today a drawing deleted from outside is written into the folder again at the next look.

One rule for drawings, projects and presets: **an item that was mirrored into this folder, and whose copy is gone from it while the
folder is there and readable, goes to the Trash.** In any doubt the item is kept. Nothing is deleted for good by this.

## Where "it was mirrored here" is kept

On the device, never in the folder (`no_backup/folder_gone.json`, class `Mirrored`): Android neither backs it up nor carries it to a new
phone. It holds the folder's name on this device (`JoyFs.place()`), the folder's mark, and per item where its copy was, what the item
said then (a hash), the copy's size, and for a project the other folder files it used.

The mark is a random word in `.joycreator/folder-mark.json`, made when missing. Another place or another mark: every note is dropped.
A note is made only by a look that found the copy in its place and in step with the app's own, or by the first start (below). Without a
note nothing is ever trashed.

## The first start after the update

An app from before the notes may find work whose copy was deleted while it was closed. There is no note of it. `Mirrored.first` runs once
for each kind, before anything is written into the folder, and gives a note only where all of this is so:

1. the app's own record of its last copy (`folderSaw` of a drawing, `Seen` of a project, the old name list of presets) names the place,
   and the item has not changed since;
2. the folder was picked before that. Android keeps the time of the lasting permission; without it nothing is proved;
3. the folder itself says that this copy was in it, in one of two ways:
   - its own list (`.joycreator/index.json`, read as the folder is opened, before the app looks at anything) still names the file with
     the same size and date, and that date is later than the picking;
   - or its Trash holds the very same contents, deleted from that place, an hour or more after the picking (two devices' clocks differ).

A noted one is then a missing item like any other: the 10 minutes, the question above ten files, the Trash. Nothing is trashed at once.

**What can't be known stays as it was: it is written again.** That is work whose file date is older than the picking of the folder; work
that another device's app has already taken off the list and that is not in the Trash (deleted there with a file manager); a project whose
folder form has changed with the version; presets whose file was written by hand or under another name. For these the app has no record
that tells "deleted" from "not here yet" (a folder picked again while the sync is still filling it looks just the same). The sync tool's
record (next) settles these, where there is one. Nothing of `.joy-portal` is read for it.

A device that already ran the version with notes but without this first look is not looked behind: it has written those back by now.

## The sync tool's record (`SyncRecord`)

The sync tool may write down what it did in the folder. Joy Creator only reads it. **Without the file everything above and below is as it
is; so it is with one that can't be read, has another `v`, lacks a field, or is about another folder.**

Where: `files/joyportal/synced-<folder id>.json`, written whole and put in place by a rename. It stays on this phone
(`tools/backup_inventory.txt`).

```
{ "v": 1, "root": "/sdcard/Joy Creator", "complete_to": <ms>,
  "removed": [ { "path": "Projects/a.json", "at": <ms>, "size": n, "mtime": <ms> } ],
  "renamed": [ { "was": "...", "path": "...", "at": <ms> } ] }
```

Paths are relative to `root`, with `/`, spelled as they lay. Lines are kept for 180 days at most. `complete_to`: all the sync did until
then is in it. `root` is compared with the folder the person picked, by its path (`StorageIds.sameFolder`; `/sdcard` and
`/storage/emulated/0` are one). Of two records of one folder, the one that reaches further counts.

Names are compared without regard to capitals. For an item whose copy is not in its place:

| the record | what happens |
| --- | --- |
| does not reach **past** the moment the item was first noticed missing (kept in `folder_gone.json`, over restarts) | it waits: no Trash, no writing back, no question |
| `removed` | the Trash, never written back, also where today's own proof is lacking. The 10 minutes and the question above ten files stay |
| `renamed`, and the file lies under its new name | it lives there now; also after several renames |
| `renamed`, and its own file is not to be found there | kept: no Trash, no writing back |
| `renamed` to the very name it had | kept: the sync has it on its way back to that place, and the line goes when it is there |
| `renamed`, then `removed` under the new name | the Trash |
| `removed`, and a new file of the same size and date (to 2 s) lies in the folder, which nobody has | a rename that came as made and deleted: it is that one. A file with another item's id is not |
| in neither list | the sync did not do it: today's own proof decides |

A line is old, and is passed over, when a file lies under its name again. That is remembered, so the line says nothing of a later loss
either. It is old too when the app's copy was made after it. A line younger than 10 minutes is not called old by a file seen there: the
listing may have seen the file it is about.

Work changed here since its copy was removed is written again, as ever: newer work wins over a deletion of what it was.

The price: while the sync is switched off for good and its last record stays, `complete_to` stands still, and what goes missing after that
waits: it stays in the app, and the folder has no copy of it until it is next saved or the record moves on.

Who writes it: `portal/crates/engine/src/folder_record.rs`, only on the phone. Soon after the sync did something in the folder, else once a
minute (a long list more seldom, at most every 15 minutes). What a person or another program removed on this phone itself is not in it.
Nor is a file that only made room for another one under its name. While the folder is paused, or its card is away, or the app was cut off
in the middle of something that was not looked at since, nothing is written and `complete_to` stands still. When the folder is given up
in Portal, the file goes.

## One look (`GonePass`)

On the folder's thread: 5 seconds after the app comes to the front, whatever screen that is (not within a minute of the last look), at a
lobby visit after the look for news (every 2 minutes at most), and again when the wait is over, as long as the app stays in front (`Looks`).
What it did is told in the lobby only, also what it did before the lobby was opened; the question comes there only. One look:

1. the mark is read, the folder is listed; either fails: nothing happens;
2. items whose copy is there are noted;
3. items that have a note and no copy are **missing**; each is looked for elsewhere in the folder by its own id;
4. missing items are left alone (not written again, not trashed) until the folder has been **still for 10 minutes**;
5. then the ones left go to the Trash, or the person is asked when there are more than a handful.

The wait is measured inside one run of the app, by a clock nobody can set. Any file that comes, goes or changes starts it again, except
the ones this app writes itself. So a start of the app always waits the full 10 minutes. A late Trash costs nothing.

## Must not be read as a deletion

| case | told apart by | what happens |
| --- | --- | --- |
| folder missing, unplugged, permission gone | the folder does not open, or the listing fails | nothing |
| another folder chosen, the folder made anew | place or mark differs: the notes are dropped | written again, as today |
| first run in a folder | no notes | as today |
| a listing that fails | it throws; no part of it is used | nothing |
| a listing that is wholly empty | no visible file at all while the app holds noted items | nothing: not trashed, not asked, not written again |
| a copy half written, a sync tool's partial names | a name beside it that holds the file's whole name (`.joytmp`, `.joyold`, `.part`, `~`...), or a file by its name that cannot be read | kept, looked at again |
| an update by the sync tool (old out, new in) | the wait: the new one's arrival also starts it again | nothing |
| a rename or a move, in one step or two, capitals only | the id inside the file; the once-shared drawing id and presets by contents | the new place is noted |
| the app's own move to Trash | the item is no longer in the app; its note goes | nothing |
| never mirrored | no note | written, as today |
| changed here since it was mirrored | what the item says now is not what the note says | written again: newer work wins over a deletion |
| a drawing open on its screen, a project opened in this run, an export running | asked of the item's shelf | kept, looked at again |
| a project with files missing but its own file there | only the project's own file counts | nothing; the missing files show as they do today |

The price of the wholly empty folder: when the very last file of the folder is deleted elsewhere, its work stays in the app.

A sync cut off between the two halves of an update for longer than the wait looks exactly like a deletion. Then the older version is
in the Trash, and the new one comes in as usual when the sync goes on. Nothing is lost, one Trash entry is left over.

## More than a handful

A handful is **10 files**: the items' own files, and the other folder files of a project that went with it. More than 10: all are kept,
and the person is asked once, with "Move them to Trash" and "Put them back in the folder". The question is remembered until it is
answered; while it is on the screen no look runs, so its answer counts only for what it showed. Work that is open or in doubt counts
toward the ten, but is not asked about until it is neither. Each item is checked again first.
A deletion that comes in portions keeps starting the wait again, so it meets this question once, whole.

An item whose very contents already lie in the Trash (another device's app put it there, and `.joycreator` travels) is not counted and
gets no second entry.

## Into the Trash and back

The Trash gets a copy first; it is read back and compared; only then does the item leave the app.

- **Drawings:** the app's file is copied with its earlier versions; then the same steps as a delete in the app.
- **Projects:** the folder form of the project is written into the Trash. The app's own project folder is moved whole to
  `files/faditor/put_away/<id>` with everything in it, and comes back when the project does. Beside it, `<id>.trash`
  names its entry in the Trash.
- **Presets:** the Trash takes them too (a preset deleted in the app goes there already): the preset's file is written there and the
  preset leaves its list. Until now a preset deleted in the folder vanished from the app with no copy.

**When the person empties the Trash** on this device, or deletes items in it for good, what was put away with those very entries (name and
time) goes too. Nothing else does: not another project's, not one whose entry is not known (put away by the first version of this), not
one that a project which stays has a file in. It is never cleaned by itself: not when the Trash rule lets an old entry expire, and not
when the Trash was emptied on another device. In those two cases its room is not given back.

Put back from the Trash, the file is in the folder again and comes in at the next look.

## The sync tool's own folder

`.joy-portal` is never listed, counted, brought in or cleaned: the index skips every name that begins with a dot, and the repair of
interrupted writes touches only its own endings in folders it knows. One place did read it: the backup (`FolderBackup`) walked into it
and packed its half files. That is mended here.
