Picked: Keyboard shortcuts in the sprite editor (SpriteLab, audit table row 9, "small, phone: no") — queue position 18, slot 8. The ranked-list items for that slot were already built or taken by other open branches, so I took the next untaken phone-free small row.

# Job 20 result (run 47165900921)

## What was wrong
The sprite editor ignored a keyboard completely. On a tablet with a keyboard you could not nudge a frame, play, step, delete or undo from the keys.

## What changed
- `app/.../ui/faditor/sprite/SpriteKeys.java` (new): plain class that turns a key and its modifiers into one action. Arrows nudge the frame 1 px (Shift: 10), Space plays/stops, comma/period step the roll back/forward, Delete takes the current frame out of the roll, Ctrl+Z undo, Ctrl+Shift+Z or Ctrl+Y redo. Nothing fires while a text box has focus.
- `SpriteSheetEditorActivity.java`: `dispatchKeyEvent` uses it. Each arrow press is one undo step.
- `tools/jvm-harness/SpriteKeysTest.java` and `run-spritekeys.sh` (new).
- `tasks/STATE.md` row added; audit row 9 marked "built by cloud job 20 run 47165900921, phone check owed".

## Test
- Failed first: `results/20-fail-first-spritekeys.txt` (the key map did not exist).
- Then passed: `results/20-pass-spritekeys.txt` (`SpriteKeysTest: all pass`, plus a source check that the editor uses the map).
- App compile (`:app:compileDefaultDebugJavaWithJavac`): see the last line of this note.

## Still needs the real phone / a keyboard
Attach a keyboard to the Note 9 or tablet and try each key in the sprite editor, including that typing a cell name does not move anything.

## Not done
No on-screen hint listing the shortcuts (hover labels don't apply to keys); say if wanted. Preview zoom and the Sources rail (other SpriteLab rows) untouched.

App compile: `:app:compileDefaultDebugJavaWithJavac` finished with exit code 0 (warnings only).
