# Job 09: Avatar parity, the face (PARITY rows 1, 2, 3, 6, 21, 33)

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

Close these rows: 1 (the eyes card, the rest of it), 2 (eyelids: add, invisible/drawn, tilt/cheek reach, blink by closing the lids,
remove), 3 (how it talks: the rest of it), 6 (head angles pad: move the dots, mirror, copy/rename/remove angle, tip, size), 21 (round
shape per layer: turns, nods, lies flat, stands off, on the back), 33 (body angles: give the body its own angles, follows the head).
If the whole set is too big for one run, finish complete rows in that order and list the rest in the result note.
