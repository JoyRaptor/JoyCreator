# Job 03: "Make editable lines" removes the paint in the same undo step

**Today** (877d998dd): JoyBrush, Select a paint area, More → Make editable lines. It adds traced lines but leaves the paint under them
(the agreed first landing).

**Goal:** the paint under the selection is erased and the lines are added as ONE undo step; one Undo brings the paint back and
removes the lines.

**Read first:** the design note at the end of `tasks/joybrush/reviews/CONCEPTS_LINE_PARITY_20261127.md` (876902b9e, "one-step
replace") for how erase slabs and line adds go into one `UndoLog.Step`, and the plane-crossing and base-tile rules
`replaceTiles` / `fillSlabs` carry.

**Do:**
1. Write a host test first: the replace must produce one step; undo restores the pixels exactly and removes the lines; redo
   repeats it. Show it fails.
2. Implement it per the design note, without weakening `UndoLog.Step`'s ownership checks.
3. Wire the More-menu action to it. Keep the current "lines on top" behaviour as a fallback the code can still call.
4. Run JoyBrush core and android suites, and compile the app.

**Phone check owed:** on the Note 9, lasso some paint → More → Make editable lines. The paint is gone and the lines are there.
One Undo brings the paint back exactly.
