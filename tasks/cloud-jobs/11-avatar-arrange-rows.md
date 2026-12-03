# Job 11: Avatar parity, arrange, looks and stage (PARITY rows 9, 18, 19, 22, 23, 24, 25, 28, 29)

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

Close these rows: 9 (in front / behind / half and half, comes in front from), 18 (masks: show only inside, hide where), 19 (carried
by, its looks, make this its usual look, change its picture), 22 (What is this?, pin it again), 23 (Size/Turn/Mirror sliders), 24
(labelled body map, path tabs), 25 (a picture per stance, A new stance sheet), 28 (hold this pose / held pose / back to Set up),
29 (onion skin). Complete rows only, in that order.
