Picked: Bulk Name "from clips" and "copy to other sheets" (SpriteLab, audit table row 12)

Run 47169355981, queue position 37, slot 7. The ranked items above it were landed or taken by other open branches
(capture, export range, bookmarks, Library, pencil, trace, dangle, avatar rows, scrubber, FadCam slices, auto-markers),
and the first-run/lobby item waits on the owner. Row 9 (keyboard shortcuts) was taken by another job. Row 12 was untouched.

## What was wrong
In the sprite sheet editor the only bulk way to name frames was "Name many", which walks the sheet one frame at a time.
Nothing could name frames after the saved animations (clips) that use them, and nothing could carry a sheet's names to
the project's other sheets, so every sheet's frames stayed unnamed.

## What changed
- `app/.../ui/faditor/sprite/CellNaming.java` (new, pure logic): `planFromClips`, `apply`, `copyNames`.
  Clip frames become "Walk 1", "Walk 2"; a one-frame clip is just its name; a frame in several clips keeps the first
  clip's name; frames off the grid are ignored. Typed names are never overwritten.
- `SpriteSheetEditorActivity.java`: two new chips beside "Name many...": **Name from clips** (one press = one undo step)
  and **Copy names to...** (tick which other sheets, then Copy; fills blank names only; the message has an Undo that
  restores every touched sheet). Both have hover labels (`strings_hover_puppet.xml`). Both show a plain message when
  there is nothing to do. No off switches.
- `tools/jvm-harness/CellNamingTest.java`, `run-cellnaming.sh` (works on Linux and Windows).
- `tasks/STATE.md` row added; audit row 12 marked "built by cloud job 47169355981, phone check owed".

## Test: failed first, then passed
- Before the code: `results/20-cellnaming-fail-first.txt` (compile fails, `CellNaming` does not exist, 14 errors).
- After: `results/20-cellnaming-pass.txt`, "CellNamingTest: all passed" (naming, first-clip-wins, keeps typed names,
  overwrite, off-grid, apply count, idempotence, copy fills blanks, skips cells the target lacks, never into itself).
- Neighbours: `run-sprite-keys.sh` passes, `run-spritesplit.sh` 46 passed 0 failed.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds (after fixing an unescaped apostrophe in my first string).

## Needs the real phone (Note 9)
Look and fit of the two new chips in the Slice tab's row (it may wrap); the multi-select dialog; the Undo message over the
bench; that names show under the chips on both sheets after copy and survive reopening.

## Not done / limits
- "Copy to other sheets" is not part of the editor's own Undo button (that button only snapshots the open sheet); its
  own Undo lives on the confirmation message and is gone once that message closes.
- Matching is by cell number, so it suits sheets with the same layout. A sheet with legacy cell-record names that
  were not in the name map loses those on that message's Undo (rare).
- No help-topic link yet (STATE says pending).
Picked: "What is this?" and "Pin it again" in the Avatar room's Set up card (Avatar, PARITY row 22; audit Avatar table; queue position 88, slot 8). Ranked items 1-15 were built, landed or taken by other open branches, so I took the first untaken small Avatar row.

## What was wrong
In the Avatar room, a layer with no known role (a loose picture, or one a person wants to call something else) could be renamed or removed but never told "this is the left arm". The web pilot has a **What is this?** list that gives the layer that part's rig. The room had no such list, and no **Pin it again** for a tail.

## What changed
- `app/src/main/java/cc/joycreator/avatar/file/PartOps.java`: `setRole` (plain data, a port of the pilot's `applyRole`) and `ROLE_CHOICES`, `parentOf`. Arms and legs are wrapped in a "reach" set and attached to the torso; head gets its sway links; tail and torso attach; mouth, nose, jaw, brow and hair get their depth; "Something else" clears the role. It returns which pin guess to run next (fan, swing, mouth).
- `app/.../ui/PartsView.java`: **What is this?** chip (list of parts, hover label) in Set up; **Pin it again** chip on a tail that has no pins yet; new `Host.setRole`.
- `app/.../AvatarRoomActivity.java`: `setRole` does the role edit and the pin guess as ONE named undo step. The guess body of `guessPins` moved into `guessInto` and now works on the file's JSON so a freshly wrapped layer is found.
- `app/src/main/res/values/strings_avatar_room.xml`: the new words.
- Docs: `tasks/avatar/PARITY.md` row 22, `tasks/STATE.md` (`avatar.what-is-this`), audit row marked "built by cloud job 20 run 47179034406, phone check owed".

## Tests
- Failing first: with the new checks added to `tools/jvm-harness/PartOpsTest.java` and no `setRole`, `bash tools/jvm-harness/run-avatar-partops.sh` failed to build: `symbol: method setRole(JSONObject,String,String) ... 7 errors`.
- After the change: `PartOpsTest: 58 passed, 0 failed`.
- All 29 other `run-avatar-*.sh` suites pass; `:app:compileDefaultDebugJavaWithJavac` compiles; `tools/check_joybrush_docs.py` OK.

## Still needs the real phone (Note 9)
Open the Avatar room, pick a part in Set up, tap **What is this?**, choose "Left arm": check the arm now bends/reaches and Undo reverts it in one step. Check the dialog and hover labels look right, and **Pin it again** on a tail.

## Not done
- Pupil and torso get their role but not the picture-based extras the pilot adds (pupil look range, torso breathing and pivot) because they need image bounds; the room's existing sections cover them.
- Brow strength uses a fixed value, not the layer's height.
- Other-language string files not translated (English only, like the neighbouring avatar strings).
