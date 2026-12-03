# Job 23 (urgent): every door opens the new Avatar Studio; reachability sweep (result)

**Status: done and host-tested. The phone check is still owed.**

## What was wrong
There were two Avatar Studios. All the new work (AVA-1 and the parity rows) went into the new room, `AvatarRoomActivity`.
Only the Lobby's Avatar tile opened it. Five other doors still opened the room from months ago:
- the lobby's "avatar" route (floor word and deep link), in `MainActivity`;
- the Library (a saved character);
- Joybot's "open Avatar Studio";
- the Studio home's Avatar Studio button;
- a Studio project's "insert a character" list.

So most ways in showed JoyRaptor the old screen. The sweep found three more things with no door:
- the Face test bench (FACE-1) could only be reached through the old room;
- the animated GIF engines from jobs 15 and 16 had no door at all;
- the VisLab sprite-particle engine from job 17 had no door either.

## What changed
- **Every door opens the new room:**
  - `MainActivity.java`, `LibraryOpener.java`, `ChatAssistantActivity.java`, `FaditorMiniFragment.java` and
    `FaditorEditorActivity.java` (the old rig dialog) now open the new room.
  - The lobby's tile already did.
- **The character a door asks for opens in the new room:**
  - `cc/joycreator/avatar/RoomDoor.java` (new, pure Java) turns the door's request into the character to open: a folder
    file, a classic library character, a classic character in a project, or Topps.
  - It reads the classic room's own request names, so old links still work.
  - `AvatarRoomActivity.openDoor` opens that character, and also handles a door used while the room is already open.
- **Your existing characters are never lost:**
  - `file/ClassicCharacter.java` (new, pure) turns a classic character into a new-room character file. Each part's resting
    picture becomes a layer, back parts first, with readable names ("armL" becomes "Arm L").
  - `file/ClassicImport.java` (new) copies a classic character into the Joy Creator folder the first time it is opened and
    remembers the copy. Opening it again opens the copy, with your edits.
  - The classic files and projects are only read, never changed or deleted.
  - Classic characters that haven't been copied yet show as cards marked "classic" in the room's Menu.
- **The room's Menu** (`ui/RoomMenu.java`) has two new rows:
  - **Classic Avatar Studio**: the only way left into the old room, following your rule to keep the old behaviour selectable.
  - **Face test**: the FACE-1 bench, which used to be reachable only from the old room.
- **The GIF door:**
  - `faditor/gif/GifSheet.java` (new, pure) lays a GIF's frames out on a sprite-sheet grid.
  - `SpriteSheetEditorActivity.importSheetImage` uses it when you pick an animated GIF in Studio, Add, Sprite. The GIF's
    timing is kept as a "GIF" clip: each frame keeps its own hold time, and the clip loops or plays once, as the GIF did.
  - A still GIF stays an ordinary picture. A GIF too big for one sheet gives a plain message and uses its first frame.
- **Words:** `strings_avatar_room.xml` (four new strings) and `strings.xml` (one new string).
- **Records:**
  - `tasks/audits/REACHABILITY_20261203.md` lists each feature with the exact taps to reach it. It doubles as your test map.
  - `tasks/STATE.md`: a new row for the doors, and the GIF engine row updated.

## Tests: failed first, then passed
- **New test:** `tools/jvm-harness/RoomDoorTest.java`, run with `run-avatar-doors.sh`. It checks:
  - how each door's request maps to a character;
  - that a library name trying to reach outside the library is refused;
  - that the classic copy passes the character-format check, with its layers in order and its name kept;
  - that every door's source opens the new room;
  - that only the new room's Menu opens the classic room.
- **On the old code:** 9 failures, one for each of the five old doors plus the missing room and Menu pieces. The output is
  in `tasks/cloud-jobs/results/23-fail-first.txt`. After the fix, everything passes.
- **`GifTest` got 9 new `GifSheet` checks:** frames placed on the grid, hold times and frame rate taken from the delays,
  loop or once, a still GIF left alone, a GIF that's too big refused, and the GIF file signature recognised. Result: 47
  passed, 0 failed. Unlike the door test, these did not fail first: `GifSheet` is a new file and the checks went in with it.
- **Neighbouring suites, all green:**
  - every `run-avatar-*.sh` (29 suites, including face, format, studio and scene);
  - `run-sprite`, `run-sequence` and the copy, orphan, stub, dead-state, persist, undo and plain-error checks;
  - `run-studio-all.sh`: 118 suites. `frame-parity` failed only because this runner has no numpy; with numpy installed it
    passes.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.
- The docs link check `tools/check_joybrush_docs.py` passes.

## Still needs the real phone (Note 9)
- Each door opens the new room:
  - Lobby, Avatar tile;
  - asking Joybot to "open avatar studio";
  - Studio home, Avatar Studio button;
  - Library, tap a character;
  - a Studio project, insert a character, then pick one of its classic characters.
- A classic character arrives as layers, and opening it a second time doesn't make a second copy.
- Menu, Classic Avatar Studio opens the old room.
- Menu, Face test opens the bench.
- A looping GIF picked in Studio, Add, Sprite plays at its own speed.

## Not done
- **A classic character arrives as its resting pictures on a grid.** Its pose grid, pins and positions don't carry over,
  because the new room's model is different; you set it up in the new room.
- **Classic characters stored inside a project aren't listed in the room's Menu.** They open from the Studio's list or the
  Library.
- **Still without a door, because they need building rather than just a door** (details in the audit):
  - JoyBrush's own Open, for a GIF;
  - the GIF clip's drawer controls and Export as GIF;
  - VisLab sprite frames on particles.
- **Joybot's help topic "avatar" still describes the old room.** Its help text wasn't touched.
- **Some taps in the audit come from STATE's descriptions and weren't traced button by button.** The audit's notes say
  which, and your phone pass settles them.
