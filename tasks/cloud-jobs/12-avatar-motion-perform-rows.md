# Job 12: Avatar parity, motion, colour, shapes, perform and menu (PARITY rows 14, 16, 20, 35, 36, 39, 40)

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

Close these rows: 14 (colour sets: from a picture, add by hand, see it, pick on the picture, becomes/reaches/more colour/lighter, how
it arrives; the shader and Inputs already support them), 16 (named shapes, handles in Perform), 20 (loop speed; stream: how many,
each lasts, drifts, fades out, sways), 35 (show-off loop, voice meter), 36 (more pads to turn; turn right round), 39 (menu: create
new avatar card, open now/unsaved/built in), 40 (add pictures, one long card per part). Complete rows only, in that order.
