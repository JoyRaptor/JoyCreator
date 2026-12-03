Picked: Avatar Studio character and scene files in the Library (Library, audit Table 1 row 36; gap noted in DOOR-4's 11-24 check)

Why this one: slot 8 (queue 58). Ranked items 1-12 and 15 are built or taken by other open branches, and several table rows
the audit lists as unbuilt are already built (Joybot trick action, "Show me around"). The DOOR-4 card names a real,
verified gap: `LibraryClassifier.kindOf` had no case for `.character.json` / `.scene.json`, so those files were filed under
"Other", not Avatars, and nothing opened a character from the Library.

## What was wrong
Characters and scenes saved by the new Avatar room into the Joy Creator folder landed in the Library's "Other" group.
Tapping one could not open the Avatar room on it.

## What changed
- `app/.../ui/library/LibraryClassifier.java`: `CHARACTER` and `SCENE` files are Avatars.
- `app/.../ui/library/LibraryOpener.java`: a character file opens in the Avatar room through `RoomDoor.EXTRA_CHARACTER_PATH`
  (the door that already existed). A scene has no room opener, so it falls back to "open with another app".
- New test `tools/jvm-harness/LibraryClassifierTest.java` and `run-libraryclassifier.sh`.
- `tasks/STATE.md` row added; audit row 36 marked "built by cloud job 47175324506, phone check owed".

## Tests
- Failing first (`20-libraryclassifier-fail-first.txt`): 3 of 7 checks failed (character, scene and capital-letter ending all
  came back OTHER).
- After the fix (`20-libraryclassifier-pass.txt`): ALL PASS (7/7).
- `tools/library-tests/run.sh`: 14 passed, 0 failed. `:app:compileDefaultDebugJavaWithJavac`: compiles.

## Needs the real phone (Note 9)
Save a character in the Avatar room into the Joy Creator folder, open Library, check it shows under Avatars, tap it and see
it open in the Avatar room. The opener line itself was not run on a device.

## Not done
- Scenes have no room opener (the room opens characters only); they open with another app.
- The rest of audit row 36 (voiceovers grouped with their project, a presets row) is unchanged. `ORIGIN_VOICEOVER` is
  still written by nobody.
- Help topic for this: pending.
