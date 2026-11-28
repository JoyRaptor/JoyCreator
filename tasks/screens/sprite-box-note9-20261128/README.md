# Sprite transform box, Note 9, 11-28 (build fc831ec9f): PASS
Owner's report (11-28, Note 20): a keyed sprite moved or rotated with the box, "the rotation box rotates out of the sprite".
Set-up: a star sprite keyed X 30%->70% and 0->135 degrees over 5 s, playhead at 2.688 s, box selected.
1 selected: box and star agree. 2 mid-drag (+120,+176): the star moves with the box, inside it. 3 mid-rotate (146 degrees, +73): the star turns inside the box. 4 after release: still inside.
Before the fix (tablet, same steps): mid-drag the star stayed at its static pose; after a rotate it sat at its static -15 degrees while the box showed 55.
