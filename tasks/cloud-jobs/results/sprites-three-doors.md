# Sprite "three missing doors" (ANI-1; SPEC_SEMANTIC_CELLS 5)

**Already built before today:** saved animations as chips; cell names on the chips.

**Missing and now built**
- **A sheet from another project:** Studio, Sprites, the sheet list, "From another project…". Each sheet shows its
  picture. Picking one copies its pictures into this project, adds it and places it: one Undo.
- **Names on the timeline tape:** a sprite's keys show the cell's or animation's name.

**Test:** `bash tools/jvm-harness/run-sheet-library.sh` (11 checks: the old project is deleted and the picture is still
there; a sheet with a missing picture is refused). New feature, so there was nothing to fail on old code.

**Phone check owed:** the picker, the tape names on an expanded sprite row.
**Not done:** a shelf of saved sheets that outlives every project; avatar rigs are not brought with a sheet.
