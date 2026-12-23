# SelectPaintBench on the emulator (Select G9, owner report 12-04): paint, not lines. Draws a blob with Ink set to make
# pixels, lassos it with the Select tool, then drag, Duplicate, Flip, Copy + Paste paint, Delete and Undo, each checked
# against the layer's pixels and the undo depth; then the same drag with a realistic pencil. Synthetic pen; the real pen
# stays on the Note 9. Uses the debug-only JoyBrushBenchActivity.
RID=$(python3 -c "import uuid; print(uuid.uuid4().hex)")
echo "run id $RID"
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench selectPaint --es jb_select_run_id "$RID" --ez jb_palm "${BENCH_PALM:-false}" --el jb_start_ms "${BENCH_START_MS:-12000}" >/dev/null
settle 8
shot bench_started
python3 "$HERE_LIB/selectbench_watch.py" "$OUT/selectpaint" "$PKG" "$RID" 300 selectPaintBench
code=$?
shot bench_end
cat "$OUT/selectpaint/steps.md" 2>/dev/null
exit $code
