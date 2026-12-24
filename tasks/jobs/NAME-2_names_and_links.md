# NAME-2: names on everything you can wire

**Milestone:** Studio and Avatar  ·  **State:** ✅  ·  **Owner:** ux-grp-build  ·  **Checked:** 2026-12-23 against `b68ecd0238`

## Why it matters (for the user)
The owner, 12-23: "being able to give objects names so the names show up in the timeline and also in the top of their drawers, and
they can be renamed and Joybot can see them and I can wire things".

## Done when
- [x] Studio: puppet pins and the points of a bend take a name; it is saved, copied and undone with its picture.
- [x] Link offers a list of names beside tapping the picture; pins stand under their object, each with a small picture and a dot.
- [x] Two things of one name are told apart: Hat (1), Hat (2).
- [x] One call for Joybot: `links/StudioLinks` list, find, link, unlink, namePin; each says in words what Undo takes back.
- [x] Titles: they already took a name of their own in the drawer; it now shows in Link too, and a title is found by its words as well.
- [x] Avatar: name the picked pin, one Undo, shown wherever the pin is offered (NAME-2b, 12-24: landed 0f51cdfaef, `AvatarPinNamesTest` 10 of 10 on the emulator, [pictures](../screens/avatar-pin-names-20261224/pins.png)).
- [x] Joybot wires by voice or words (12-24): "make the hat follow Bob", "unlink the hat", "what is linked", with or without an AI (`LinkActions`, `LinkTalk`); two hats: he asks which; Undo reads "Undo Joybot's link “Hat follows Bob”".
- [x] The walk on the Note 9: 18 of 18, pictures looked at (queue 1444, build dfef5d093, the same link code before it was joined with main).

## Where it stands
Studio landed b68ecd0238. `StudioNamesTest` (motion-emu `names`) 18 of 18 with pictures looked at, upright and on its side:
[the question, the list, what it copies, a loop](../screens/studio-names-20261223/link_by_name.png),
[on its side](../screens/studio-names-20261223/sideways.png). Rules: `run-linknames.sh` 51 of 51.

Found on the way and fixed:
- A pin taken off a puppet handed its followers to the pin beside it. Now they are let go where they stand, in the same Undo step,
  and followers of later pins keep their own pin. The same for starting a puppet over.
- A puppet nobody had bent yet offered no pins to follow.
- Timing did nothing when the thing followed was a pin.
- Deleting a picture did not ask about things that followed one of its pins.
- Naming a pin in the Puppet drawer left no Undo step; now one rename is one Undo.
- A proxy's own name did not show on its bar.

## Files and traps
- `links/PinNames` knows whether a picture's pins are its puppet's or its bend's; ask it, never the mesh.
- A link stores a pin by number (`id#pin2`). Whoever takes a pin away must call `ObjectLinks.pinGoes` while it is still there.
- "Reset" on a bent picture or sprite lets its followers go where they stand, in the same Undo step (07f648f024), as a deleted pin does.
- `StudioLinks` saves nothing itself.
