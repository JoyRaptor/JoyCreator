# Studio items on the unbuilt-asks list (12-04)

**What changed.** Bookmarks: marks name themselves under a pen or mouse, and the floating chip no longer covers the
timeline. Sprites: the live preview draws flipped, rotated and corner-pinned sprites correctly. Sliders: a fine-control
drag, the caption eye and sharing files in are one undo step each. Names: Rename from more drawers. Add image: one row
with Generate, Paste and Files. Sound drawer: clearing an envelope updates its count.

**Failing first, then passing.** Each fix has a host suite that failed before the change: run-marks (hover names, chip
place), run-spriteglpose, run-finegesture, run-captionhide, run-itemlabel, run-addimage, run-rowrefresh, run-drawerkit.
Cloud: Studio suites 124/124 (run 47336243273) and 131/131 and 134/134 after merging joy-creator (run 47344128762).

**Seen on the cloud emulator:** the region flow and the chip's new place (run 47342293276); the Add image sheet and the
sprite Lanes tab upright (run 47344070702).

**Not done.** Joybot's chat as a wide-screen panel (approved, handoff on TAB-1); the rest of the naming work (BOT-4);
"Start a project" from shared pictures or sound; drawer and picker looks that need the owner's pick (STU-4). Nothing was
tried on a real phone.
