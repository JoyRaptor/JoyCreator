Picked: Keyboard shortcuts in the sprite editor (Studio wing, Sprite Lab, audit Table 1 row 9, SPRITELAB_PARITY)

Why this one: my slot was the sixth open item, but the items near it were already taken by other open branches (scrubber,
model routing, before/after, AI launchers, zoom readout) or already built (the Joybot tricks tool, "Show me around" tour and
the Capture / Settings / About / packs help topics all exist; the audit is stale on those). Sprite keys was small, phone-free
to test and unclaimed.

**What was wrong:** with a keyboard plugged into the phone or tablet, Sprite Lab ignored every key. The web editor has them.

**What changed:**
- `app/.../ui/faditor/sprite/SpriteKeys.java` (new, pure Java): the key map. Arrows nudge the current frame 1 px, Shift+arrow 10 px;
  Space plays or pauses; Delete leaves the frame out ("Use this frame" off); Ctrl+Z undo; Ctrl+Shift+Z or Ctrl+Y redo.
  Ctrl+arrow, Shift+Space, Ctrl+A and so on are left alone.
- `SpriteSheetEditorActivity.java`: `onKeyDown` / `onKeyUp` call it. Typing in a text box is never touched. A held arrow is
  one undo step (the step closes when the key lifts). Delete is one undo step and Undo brings the frame back.
- `tools/jvm-harness/SpriteKeysTest.java`, `run-spritekeys.sh`; audit row marked built.

**Test:** failing first: `run-spritekeys.sh` on today's code stopped with "file not found: SpriteKeys.java" (no mapping existed).
After the change: 16 PASS, 0 FAIL.

**App compile:** `./gradlew :app:compileDefaultDebugJavaWithJavac` passes (exit 0).

**Needs the real phone (Note 9 or tablet with a keyboard):** press each key in Sprite Lab; check a held arrow is one Undo; check
Space does not also press a focused button; check Delete then Ctrl+Z.

**Not done:** no on-screen hint listing the shortcuts and no Joybot help topic for them. Preview zoom / Fit (row 10) untouched.
