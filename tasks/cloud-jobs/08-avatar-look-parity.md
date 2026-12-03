# Job 08: Avatar Studio on the phone looks like the web pilot (look and feel pass)

**Read first:** `tasks/avatar/HANDOFF_ROOM_20261128.md`, `tasks/avatar/PARITY.md` (the pilot vs phone list, row numbers below),
`tasks/avatar/AVA_PORT_MAP.md` and `tasks/avatar/AVA_PHONE_SPEC.md`. The web pilot is `tools/avatarlab/` (open `index.html` and its
`al-*.js` / css). The phone room is `app/src/main/java/cc/joycreator/avatar/` with `strings_avatar_room.xml`.

**The owner (12-02):** "complete one-to-one parity of the look and feel of the on-device Avatar Studio with the web app ... it should
look as good as the web app or better, and it should have all the features and all the feel."

**Rules:** port the pilot behaviour faithfully (same labels, same defaults, same order), in the Studio house look on the phone (old
black, zinc greys, flat pills, solid cyan chosen state with the icon cut out, palette colours, no emoji). Every control gets a hover
label (`tasks/avatar/AVA_HOVER_LABELS.md`), and one action is one undo step. Pure logic gets host tests
(`tools/jvm-harness/run-avatar-*.sh`), with failing-first where a behaviour is fixed. Land nothing half-built. Compile the app, run
the avatar suites, and update the PARITY.md rows you finish (status + the commit). Check `git log origin/joy-creator` for recent
Avatar commits first, so you do not redo landed work.

**This job is the LOOK, not new features.** Compare the pilot's styling (spacing, card radii, chip sizes, type sizes and weights,
colours, the stage and pad layout, the take strip, the hint line, motion and transitions) with the phone room's layouts and drawables.
Write `tasks/avatar/LOOK_PARITY.md`: every difference, with pilot value → phone value → the fix. Then apply the fixes that are
clearly right (dp as drawn, never inflated for wide screens), screen by screen: menu, Set up, Arrange, Motion, Perform.
List anything that needs the owner's eye as a question at the end. Before/after screenshots are owed from `avatar-emu`.
