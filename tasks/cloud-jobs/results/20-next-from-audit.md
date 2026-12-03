Picked: Pack manager: list, remove, update (Library / Joy packs; audit Table 5 "Packs: pack screen/manager", PACK-1, TX-14), slot 7, run 47175061028

# Job 20 result (run 47175061028, queue position 77)

## Why this item
The ranked list's top items all have result notes or open branches, and the other open job-20 branches already name the Studio
scrubber, model routing, before/after, chapter regions, luma key, sprite-editor rows, About/FadCam cuts, Library trash undo and
Help rows. The pack manager (the audit's "After these: pack manager and signing") had no branch. Signing and the shop wait on
the owner, so I built the manager. Also found stale audit rows while looking: the Joybot trick action (`do_trick`,
`TrickWords`) and the hard-coded English lint (0 left) are already built.

## What was wrong
Joy packs could be installed but not seen or removed from the app, and installing a newer version of a pack looked exactly like
a first install (no "Update", no version).

## What changed
- `studiokit/.../joyfolder/PackManager.java` (new, pure Java): lists installed packs (author, version, usable and waiting items,
  size, "needs newer", unreadable ones too, so they can be removed); `remove` moves the pack folder to the usual Trash and
  `putBack` restores it; `change` / `compareVersions` say New, Update, Same or Older ("1.10" is after "1.2"). Only a pack
  folder directly inside `Supplies/Packs/` can be removed (not staging folders, loose files, `..` paths, other folders).
  Your own saved copies are never touched.
- `ui/library/PackManagerSheet.java` (new) in the house sheet look, with hover labels: Remove, and a "Put back" strip right after
  a removal (one undo step). After either, Studio's copies and VisLab's shelf are refreshed as an install does.
- `LibraryOptionsSheet` / `LibraryFragment`: new "Joy packs" row under More. Visible, no off switch.
- `PackOpenActivity`: the install dialog now says "Update <name>", "Replaces version A with B", "Install again" or "Install
  older". Strings in `strings_library.xml`.
- `tasks/STATE.md` new row; audit row marked "built by cloud job 20 run 47175061028, phone check owed".

## Tests
- Failing first: `tools/joyfolder-tests/run.sh` with the new "pack manager" test and no class: 25 compile errors
  (`results/20-pack-manager-fail-first.txt`).
- Then 1 test assertion of mine was wrong (folder sort order); fixed. After: 32 passed, 0 failed, plus LegacyFolderMove 35 passed
  (`results/20-pack-manager-pass.txt`).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passes. English-lint, hover-label, strings and plain-error checks pass.

## Needs the real phone (Note 9)
Open Library > options > Joy packs with an installed pack; Remove, then Put back; open a `.joypack` of an installed pack and read
the Update wording; confirm sheet look and that a removed pack's looks leave VisLab/TextLab shelves.

## Not done
Pack signing, the shop and paywall (owner decisions). No help topic yet (STATE says "Help link: pending"). The lobby "Packs"
door still opens the Library's Supplies chip; the manager is reached from the Library options.
