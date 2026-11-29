# Sprite effects, Note 9, 11-28: preview PASS, export PASS; the drawer's Effects tab not seen (touches were blocked)
A star sprite with an Invert effect (project "Sprite fx proof").
export_invert_0200.png (build 5378b6c7d, ExportDebugActivity 0-1.5 s): the star is inverted (blue, white eyes).
preview_before_route_fix.png (5378b6c7d): the editor showed it plain - the live preview never switched its GL chain on for a sprite's effects.
preview_invert_after_route_fix.png (fd96ab5a1): inverted in the editor too (pixel 0,55,215), matching the export.
Owed: the Effects tab in the sprite's drawer (hold the sprite, Effects). The phone's touch protection kept blocking touches (its top sensor was covered).
