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
A note is made only by a look that found the copy in its place and in step with the app's own. Without a note nothing is ever trashed.
So for an installation from before this, an item whose copy is already gone at the first look is written again, as today.

## One look (`GonePass`)

On the folder's thread, after the look for news, at a lobby visit (every 2 minutes at most):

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
  `files/faditor/put_away/<id>` with everything in it, and comes back when the project does. It is never deleted by this, also not
  when the Trash is emptied: its room is not given back yet.
- **Presets:** the Trash takes them too (a preset deleted in the app goes there already): the preset's file is written there and the
  preset leaves its list. Until now a preset deleted in the folder vanished from the app with no copy.

Put back from the Trash, the file is in the folder again and comes in at the next look.

## The sync tool's own folder

`.joy-portal` is never listed, counted, brought in or cleaned: the index skips every name that begins with a dot, and the repair of
interrupted writes touches only its own endings in folders it knows. One place did read it: the backup (`FolderBackup`) walked into it
and packed its half files. That is mended here.
