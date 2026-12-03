# Job 10: Avatar parity, arms and legs (PARITY rows 7, 8, 10, 11, 12, 26)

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

Close these rows: 7 (numbered drawings, arrows, resting pose, flip elbow/knee), 8 (copy this arm, move the whole arm, remove, in its
hand / on its foot), 10 (limb bending: at the elbow / like a hose, stretch, wobble, thickness, bend to reach, cross-fade, hand rests),
11 (arms can become feet, this leg walks, step timing; the Walker already supports it), 12 (Showing now strip, flip elbow, mend its
pins), 26 (named pins). Complete rows only, in that order.
