Picked: Keyboard shortcuts in the sprite editor (SpriteLab), audit table row 9 (SPRITELAB_PARITY)

Slot 4 (queue 24). The items above it (capture, export range, bookmarks, Library, scrubber, routing, before/after, loud moments,
AI launchers, "done" per item, zoom readout) were landed or taken by other branches, so this one was untouched. The audit's
"Show me around" and trick rows are stale: both already exist.

**What was wrong:** the sprite editor could only be nudged by touch. A plugged-in keyboard did nothing.

**What changed**
- `app/.../sprite/SpriteKeys.java`: a small pure key map. Arrows nudge 1 pixel, Shift makes it 10; Space plays; Delete or Backspace
  takes the current frame out of the roll; Ctrl+Z undoes, Ctrl+Shift+Z or Ctrl+Y redoes.
- `SpriteSheetEditorActivity.dispatchKeyEvent`: uses the map. Typing in a text field is left alone. A held arrow is one undo
  step (it reuses the drag's step); Space and Delete ignore key-repeat.
- `tools/jvm-harness/SpriteKeysTest.java`, `run-sprite-keys.sh`; STATE row; audit row marked built.

**Test:** failing first: the test did not compile on old code (`results/20-sprite-keys-fail-first.txt`: "package ... sprite does
not exist"). After: `SpriteKeysTest: all passed`.

**Needs the real phone:** a keyboard on the Note 9 or tablet: arrows, Shift, Space, Delete, Ctrl+Z. The keys' effect on the
activity itself (not the map) is only compile-checked here. No hover label or help topic yet (help pending).

**Not done:** other sprite-editor keys (frame step, zoom). App compile: see the final line below.

**App compile:** `:app:compileDefaultDebugJavaWithJavac` passed (exit 0).
