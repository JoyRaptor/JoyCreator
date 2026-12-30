# After a move to a new phone

A short design note, no code. It follows `tools/backup_inventory.txt` and the two rules files as they stand at
joy-creator 5f902e0660: what a person meets on the new phone, and one message that says so once.

Each item says **read** (the code or the list was read) or **not checked**. Nothing here was seen on a phone;
the emulator walk `tools/cloud/emulator/scripts/backup_move.sh` is the proof of what is present and absent.

## What greets a person, most troubling first

1. **The app lock is not set.** Its switch and its PIN stay on the old phone, while films and projects come
   along. *Read:* `pin__preferences` and `app_prefs` are `never` on the list; the Library and the Trash ask
   for the lock only when it is on and set (`com/fadcam/ui/library/LibraryLock.java` 27,
   `com/fadcam/ui/trash/TrashLock.java` 23).
2. **The joined phones are gone.** The new phone knows none of them. *Read:* `joy_fleet` is `never`.
   *Not checked:* what the other phones show for the old one, and whether joining again leaves a double.
3. **The folder for films is the app's own again.** A folder chosen on the old phone is not chosen here, and
   films kept in such a folder are not part of the app's move. *Read:* `storage_mode` and `custom_storage_uri`
   are in `app_prefs`. *Not checked:* how the Library shows a film whose file did not come.
4. **Every main setting is as on a fresh phone, and the welcome comes again**: language, looks, the camera's
   choices. *Read:* they are in `app_prefs`; the welcome's key is there too (`Constants.java` 12,
   `MainActivity.java` 450-458). `tasks/specs/APP_PREFS_SECRETS_PLAN.md` is the way out of this one.
5. **Joybot asks for the key again**, but remembers the talks. *Read:* `JoyAiSecrets` is `never`, Joybot's
   history travels.
6. **The remote has a new code**, browsers sign in again, the trusted network is forgotten. *Read:*
   `com/fadcam/streaming/RemoteAuthManager.java` 49-58 makes a code when none is kept.
7. **The Trash is empty and the app's indexes start anew.** *Read:* the Trash and every database stay.
   *Not checked:* which pages look empty until an index is built again, and for how long.
8. **A project may point at a film that did not come** (one picked from another app's folder). *Read:* only
   the demo project checks that its film exists (`DemoProject`). *Not checked:* every other project.
9. **A very large library may not come whole.** Android's page on testing a move gives 2 GB as the limit for
   one app. *Not checked:* what Android does with the app above it.
10. **Widgets and home-screen shortcuts.** *Not checked.*

## How the app can know it has just arrived

The surest sign is a pair written together, one that never travels and one that always does:

- a marker file in `no_backup/` (Android never carries that folder), say `no_backup/here`;
- a small store of its own that travels, say `joy_travelled`, holding nothing but the day it was first written
  (list line: `prefs | joy_travelled | transfer | says only that the app has been used; lets a new phone know it arrived`).

When the app starts:

| marker | `joy_travelled` | meaning | what happens |
| --- | --- | --- | --- |
| there | there | this phone, as always | nothing |
| absent | absent | a fresh install, or the first start of the build that brings this | both are written, no message |
| absent | **there** | **the app has just arrived** | the message below; the marker is written when the person has seen it |
| there | absent | the travelling store was lost | it is written again, no message |

Why a store of its own and not "a project is present": it does not depend on what the person made, and a
phone updated from an older build (no marker yet, but projects) is not taken for a new one.

If the app is closed before the message was seen, the marker is still absent and the message comes at the
next start. Clearing the app's data removes both: a fresh install. A phone set up again from its own move
counts as arrived, which is right: the same things are missing.

*Not checked:* that Android starts none of the app's own code while it puts the stores back (so the pair
cannot be written in the middle of a move). The emulator walk can show it: after the restore and before the
first opening, `no_backup/here` must be absent.

## The message, shown once

On the first opening, after the welcome if the welcome comes, as one sheet:

> **Your films came with you**
>
> A few things stay on the old phone to keep them safe. Set them here when you like:
>
> **Set the app lock** · **Choose the film folder** · **Join your phones**
>
> **Later**

What each offers:

- **Set the app lock** opens the lock's page (`LockPageFragment`). Shown first, and always.
- **Choose the film folder** opens the storage choice. Left out when the old phone used the app's own folder;
  until `app_prefs` travels the new phone cannot know, so it is shown always.
- **Join your phones** opens the page where phones are joined. Left out when there is no way to know that
  phones were joined; until then shown always.
- **Later** closes it. It does not come again; each of the three stays reachable in Settings as today.

The words go through the project's word rules and the translation practice before they are built; the key
for Joybot is not named here because Joybot asks for it by itself when it is opened.

*Not checked:* whether the sheet should wait while a take is running or the app was opened by a widget.
