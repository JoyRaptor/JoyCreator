package com.fadcam.ui.faditor.export;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * STU-5l (12-10): a one-frame export's covering item is built on the same clock as in the full export.
 *
 * <p>The single-frame export runs the composer twice (FrameExportDirective): a record pass over every item,
 * then a clamp pass that emits only [lead filler] + [covering item]. The filler gives the covering item's
 * frames their full-export presentation times, so the item must be BUILT with its full-export composition
 * start too: a shader transition reads progress = (pts - start) / duration, and clip-local clocks read
 * pts - start. The clamp pass skips every earlier item without advancing the cursor, so the cursor has to
 * start at the filler's length. It started at 0: a Defocus at mid-blend read progress 1 (crisp, the blend
 * already over) while the paused preview blurred.</p>
 *
 * <p>This walks both passes the way ExportManager.buildComposition does (noteItem per emitted item, skipSite
 * per skipped one in the clamp pass) on a two-clip project with a blend, and checks the progress the shader
 * and the clip clock would read against the full export's.</p>
 */
public class FrameClampClockTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    /** One emitted item of the full export: comp start, comp length, editor start, editor length, blend leg. */
    static final long[][] ITEMS = {
            {0, 1500, 0, 1500, 0},       // clip A's body
            {1500, 400, 1500, 800, 400}, // the blend (outgoing leg in the file, both legs on the editor)
            {1900, 2000, 2300, 2000, 0}, // clip B's body
    };

    /** What the covering item's effects read in a one-frame export at editor time {@code t}: {start, pts, len}. */
    static long[] oneFrame(long t) {
        FrameExportDirective plan = FrameExportDirective.framePlan(t);
        long cursor = plan.startCursorMs();
        check("the record pass starts at 0", cursor == 0);
        for (long[] it : ITEMS) {
            check("the record pass's cursor walks the full export", cursor == it[0]);
            plan.noteItem(cursor, it[1], it[2], it[3], it[4]);
            cursor += it[1];
        }
        int covering = plan.coveringOrdinal();
        long lead = plan.coveringLeadFillerMs();
        long local = plan.coveringLocalTargetMs();
        FrameExportDirective clamp = FrameExportDirective.frameClamp(covering, lead,
                Math.min(plan.coveringNaturalCompMs(), local + 120), plan.coveringNaturalCompMs());
        cursor = clamp.startCursorMs();
        long builtStart = -1;
        for (long[] it : ITEMS) {
            if (!clamp.isCoveringItem()) {   // skipped: the cursor does not move
                clamp.skipSite();
                continue;
            }
            builtStart = cursor;              // the covering item's effects are built with this start
            clamp.noteItem(cursor, it[1], it[2], it[3], it[4]);
            cursor += it[1];
        }
        check("the clamp pass emitted the covering item", clamp.wasCoveringEmitted());
        // The file's frame: the lead filler, then the covering item up to the requested frame.
        return new long[]{builtStart, lead + local, ITEMS[covering][1]};
    }

    static float progress(long[] r) {   // GlTransitionShaderProgram.drawFrame
        return Math.max(0f, Math.min(1f, (r[1] - r[0]) / (float) r[2]));
    }

    public static void main(String[] a) throws Exception {
        // Mid-blend: editor 1700 is 200 ms into the 400 ms outgoing leg -> half way, where Defocus blurs most.
        long[] mid = oneFrame(1700);
        check("a Defocus at mid-blend is built at its full-export start (1500), was " + mid[0], mid[0] == 1500);
        check("a Defocus at mid-blend reads progress 0.5, was " + progress(mid),
                Math.abs(progress(mid) - 0.5f) < 1e-4);
        // The incoming leg: editor 2000 maps into the blend's second half (progress 0.25 by §2d).
        long[] in = oneFrame(2000);
        check("the incoming leg reads progress 0.25, was " + progress(in), Math.abs(progress(in) - 0.25f) < 1e-4);
        // A plain clip after the blend: its clip-local clock is editor time less its editor start.
        long[] b = oneFrame(3000);
        check("clip B's clock reads 700 ms into the clip, was " + (b[1] - b[0]), b[1] - b[0] == 700);
        // The first clip has no lead filler: unchanged.
        long[] first = oneFrame(600);
        check("clip A starts at 0 and reads 600 ms, was " + first[0] + "/" + (first[1] - first[0]),
                first[0] == 0 && first[1] - first[0] == 600);

        // STU-8af: a 2x clip of 8 s source (4 s a pass) with a 60 s loop after it. A frame 2.1 s into any pass is
        // 2.1 s into that pass's item (the item's file time is pass time); the span ran to the loop's end.
        boolean old = a.length > 0 && a[0].equals("--old-span");
        long rep = 4000, loop = 60000, clipStart = 0, body = 4000;
        for (int k = 0; k < 15; k++) {
            FrameExportDirective p = FrameExportDirective.framePlan(clipStart + body + k * rep + 2100);
            long c = 0;
            p.noteItem(c, body, clipStart, body); c += body;
            for (int r = 0; r < 15; r++) {
                long e0 = clipStart + body + r * rep;
                long len = old ? Math.max(1L, loop - r * rep) : FrameExportDirective.loopRepEditorLenMs(false, loop, rep, r);
                long played = Math.min(rep, loop - r * rep);
                p.noteItem(c, played, e0, len); c += played;
            }
            check("pass " + k + ": the frame 2.1 s into it is 2.1 s into its item (was " + p.coveringLocalTargetMs()
                    + " ms, item " + p.coveringOrdinal() + ")", p.coveringOrdinal() == k + 1 && p.coveringLocalTargetMs() == 2100);
        }
        // The last pass is cut short by the loop's end; a still loop is one item over the whole loop.
        check("a short last pass spans what is left", FrameExportDirective.loopRepEditorLenMs(false, 10000, 4000, 2) == 2000);
        check("a still loop spans the whole loop", FrameExportDirective.loopRepEditorLenMs(true, 10000, 4000, 0) == 10000);
        check("ExportManager takes both loops' pass spans from loopRepEditorLenMs",
                new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java")),
                        StandardCharsets.UTF_8).split("FrameExportDirective.loopRepEditorLenMs\\(", -1).length == 3);

        // The composer starts its cursor from the directive (not a literal 0).
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java")), StandardCharsets.UTF_8);
        check("ExportManager.buildComposition starts its cursor at frameDirective.startCursorMs()",
                src.contains("long timelineCursorMs = frameDirective != null ? frameDirective.startCursorMs() : 0L;"));
        check("no other composer cursor starts at a literal 0", !src.contains("long timelineCursorMs = 0;"));

        System.out.println(failed == 0 ? "ALL GREEN (" + passed + ")" : "FAILURES: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
