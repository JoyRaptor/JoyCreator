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
