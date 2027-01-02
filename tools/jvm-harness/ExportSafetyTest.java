package com.fadcam.ui.faditor.export;

import java.io.File;
import java.nio.file.Files;

/**
 * Export-safety audit 2026-11-12 (E15, E13), off device: the free-space estimate and refusal rule,
 * and the render-cache key reacting to a changed gallery (content://) source. Lives in the export
 * package because both classes are package-private.
 */
public class ExportSafetyTest {
    static int passed = 0, failed = 0;

    static void check(String name, boolean ok) {
        if (ok) { passed++; } else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] a) throws Exception {
        // ── E15: the estimate ────────────────────────────────────────────────────────────────
        long mb = 1024L * 1024;
        long tenMinHigh = ExportSpace.estimateBytes(600_000L, "HIGH", false, false);
        // 600 s * (20M + 0.32M) bits / 8 = ~1.52 GB, plus a quarter = ~1.9 GB
        check("10 min high is 1.5-2.5 GB", tenMinHigh > 1500 * mb && tenMinHigh < 2500 * mb);
        long fifteenMinHigh = ExportSpace.estimateBytes(900_000L, "HIGH", false, false);
        long fourteenFiftyNine = ExportSpace.estimateBytes(719_000L, "HIGH", false, false);
        check("long export (parts + join) needs about twice the single-pass size",
                fifteenMinHigh > ExportSpace.estimateBytes(900_000L - 1L, "HIGH", false, false) - 1
                        && fifteenMinHigh > fourteenFiftyNine * 2L * 0.95);
        check("12 min exactly counts as long",
                ExportSpace.estimateBytes(720_000L, "HIGH", false, false)
                        > 1.9 * ExportSpace.estimateBytes(719_999L, "HIGH", false, false));
        check("low is smaller than medium is smaller than high",
                ExportSpace.estimateBytes(300_000L, "LOW", false, false)
                        < ExportSpace.estimateBytes(300_000L, "MEDIUM", false, false)
                        && ExportSpace.estimateBytes(300_000L, "MEDIUM", false, false)
                        < ExportSpace.estimateBytes(300_000L, "HIGH", false, false));
        check("audio only is small and never doubled",
                ExportSpace.estimateBytes(3_600_000L, "HIGH", true, false) < 200 * mb);
        check("one picture is the floor", ExportSpace.estimateBytes(0, "HIGH", false, true)
                == ExportSpace.FLOOR_BYTES);
        check("zero length is the floor", ExportSpace.estimateBytes(0, "HIGH", false, false)
                == ExportSpace.FLOOR_BYTES);
        check("unknown quality counts as high",
                ExportSpace.estimateBytes(60_000L, "???", false, false)
                        == ExportSpace.estimateBytes(60_000L, "HIGH", false, false));
        check("negative length is safe", ExportSpace.estimateBytes(-5, "HIGH", false, false)
                == ExportSpace.FLOOR_BYTES);

        // ── 12-23: room for the picture's own size, and for what is left ─────────────────────
        long k4 = ExportSpace.videoBitsPerSecond("HIGH", 3840, 2160, 30f);
        check("4K at 30 is about 35 Mbit/s, as media3 asks", k4 > 34_000_000L && k4 < 36_000_000L);
        check("4K at 60 is twice that", ExportSpace.videoBitsPerSecond("HIGH", 3840, 2160, 60f) == 2 * k4);
        check("a small picture asks for little", ExportSpace.videoBitsPerSecond("HIGH", 320, 180, 30f) == 1_000_000L);
        check("no size known: as before", ExportSpace.videoBitsPerSecond("LOW", 0, 0, 30f) == 4_000_000L);
        long hour = 3_600_000L;
        long fresh = ExportSpace.stillNeeded(hour, hour, 0, 0, k4, false);
        long nearly = ExportSpace.stillNeeded(300_000L, hour, hour - 300_000L, 3300 * 4_350_000L, k4, true);
        check("an hour of 4K needs its parts and the film", fresh > 34_000 * mb && fresh < 40_000 * mb);
        check("with 55 of 60 minutes made, only the last part and the film", nearly < fresh * 0.55);
        check("the made parts' own size is the measure",
                ExportSpace.stillNeeded(300_000L, hour, hour - 300_000L, 3300 * 500_000L, k4, true) < nearly / 5);
        check("a full phone is seen through the wrapping", ExportSpace.saysFull(new RuntimeException("Muxer error",
                new java.io.IOException("write failed: ENOSPC (No space left on device)"))));
        check("a write that failed is known as one", ExportSpace.writeFailed(new RuntimeException("Part 3 of 3", new RuntimeException("Muxer error")))
                && !ExportSpace.writeFailed(new RuntimeException("Codec exception")));
        java.io.File held = java.nio.file.Files.createTempDirectory("held").toFile(), hf = new java.io.File(held, "faditor/export_room_held");
        ExportSpace.hold(held);
        check("a little room is held back for the end", hf.length() == 2 * 1024 * 1024);
        ExportSpace.letGo(held);
        check("and given back", !hf.exists());
        class Disk extends java.io.File {
            final long total, left;
            Disk(long total, long left) { super("disk"); this.total = total; this.left = left; }
            @Override public long getTotalSpace() { return total; }
            @Override public long getUsableSpace() { return left; }
        }
        check("a phone with nothing left is full, not unknown", ExportSpace.freeIn(new Disk(100, 0), new Disk(100, 40)) == 0L);
        check("a place that cannot be read is passed over", ExportSpace.freeIn(null, new Disk(0, 0), new Disk(100, 40)) == 40L
                && ExportSpace.freeIn(new Disk(0, 0)) == -1L);
        check("another trouble is not", !ExportSpace.saysFull(new RuntimeException("Muxer error", new java.io.IOException("EIO"))));
        check("what stopped is found again", ExportSpace.NoRoom.in(new Exception("Part 3 of 12",
                new ExportSpace.NoRoom(5, true, null))).neededBytes == 5);

        // ── E15: the refusal rule ───────────────────────────────────────────────────────────
        long need = 1000 * mb;
        check("plenty of room is not refused", !ExportSpace.shortOfSpace(need, 5000 * mb));
        check("less than needed is refused", ExportSpace.shortOfSpace(need, 900 * mb));
        check("exactly needed without the reserve is refused", ExportSpace.shortOfSpace(need, need));
        check("needed plus reserve is allowed",
                !ExportSpace.shortOfSpace(need, need + ExportSpace.RESERVE_BYTES));
        check("unknown free space lets the export try", !ExportSpace.shortOfSpace(need, -1L));
        check("missing bytes is the gap incl. reserve",
                ExportSpace.missingBytes(need, 400 * mb) == 600 * mb + ExportSpace.RESERVE_BYTES);
        check("missing bytes is never negative", ExportSpace.missingBytes(need, 9000 * mb) == 0L);

        // ── E13: a changed gallery source changes the key ───────────────────────────────────
        String json = "{\"timeline\":{\"clips\":[{\"id\":\"c1\",\"sourceUri\":\"content://media/external/video/media/42\","
                + "\"inPointMs\":0,\"outPointMs\":5000}],\"textOverlays\":[],\"audioClips\":[]}}";
        final String[] stamp = {"1000/50"};
        RenderCacheKeys.UriStamper st = uri -> uri.endsWith("/42") ? stamp[0] : null;
        String k1 = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", st);
        String k1b = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", st);
        stamp[0] = "1000/51";   // same size, touched later
        String k2 = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", st);
        stamp[0] = "2048/50";   // replaced by a different-size file
        String k3 = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", st);
        check("keys exist", k1 != null && k2 != null && k3 != null);
        check("unchanged source gives the same key", k1.equals(k1b));
        check("source touched later changes the key", !k1.equals(k2));
        check("source with another size changes the key", !k1.equals(k3));
        String old1 = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x");
        String old2 = RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", null);
        check("no stamper keeps the old behaviour (overload equals null)", old1.equals(old2));
        RenderCacheKeys.UriStamper silent = uri -> null;
        check("a provider that says nothing adds nothing (same as the old key)",
                old1.equals(RenderCacheKeys.partKey(json, 0, 1, 0, 5000, 5000, true, "x", silent)));
        String a1 = RenderCacheKeys.audioKey(json, "x", st);
        stamp[0] = "1000/50";
        String a2 = RenderCacheKeys.audioKey(json, "x", st);
        check("the sound key follows a changed source too", a1 != null && !a1.equals(a2));

        // A second clip's changed source must not invalidate a part that does not show it.
        String two = "{\"timeline\":{\"clips\":[{\"id\":\"c1\",\"sourceUri\":\"content://media/external/video/media/42\","
                + "\"inPointMs\":0,\"outPointMs\":5000},{\"id\":\"c2\",\"sourceUri\":\"content://media/external/video/media/43\","
                + "\"inPointMs\":0,\"outPointMs\":5000}],\"textOverlays\":[],\"audioClips\":[]}}";
        final String[] stamp43 = {"7/7"};
        RenderCacheKeys.UriStamper st2 = uri -> uri.endsWith("/43") ? stamp43[0] : "1/1";
        String p0a = RenderCacheKeys.partKey(two, 0, 1, 0, 5000, 10000, false, "x", st2);
        stamp43[0] = "8/8";
        String p0b = RenderCacheKeys.partKey(two, 0, 1, 0, 5000, 10000, false, "x", st2);
        String p1b = RenderCacheKeys.partKey(two, 1, 2, 5000, 10000, 10000, true, "x", st2);
        stamp43[0] = "7/7";
        String p1a = RenderCacheKeys.partKey(two, 1, 2, 5000, 10000, 10000, true, "x", st2);
        check("part 1 is reused when only clip 2's source changed", p0a.equals(p0b));
        check("part 2 re-renders when its own source changed", !p1a.equals(p1b));

        // STU-partolddoc: a part shows a document of the Joy Creator folder, its look, and the MusicScape look behind it. The project only names them.
        String doc = "{\"timeline\":{\"clips\":[{\"id\":\"c1\",\"inPointMs\":0,\"outPointMs\":5000},{\"id\":\"c2\",\"inPointMs\":0,\"outPointMs\":5000}],"
                + "\"textOverlays\":[{\"id\":\"o1\",\"startMs\":0,\"endMs\":2000,\"doc\":{\"rel\":\"Notes/Talk.md\",\"look\":\"folder:Supplies/Looks/mine.css\",\"vis\":\"my-waves\"}}],"
                + "\"waveformOverlays\":[{\"id\":\"w1\",\"startMs\":8000,\"endMs\":10000,\"visLook\":\"my-bars\",\"vis\":{\"looks\":{\"9000\":\"my-rings\"}}}],\"audioClips\":[]}}";
        final java.util.Map<String, String> there = new java.util.HashMap<>();
        for (String k : new String[]{"joydoc:Notes/Talk.md", "joylook:Supplies/Looks/mine.css", "vislook:my-waves", "vislook:my-bars", "vislook:my-rings"}) there.put(k, "1");
        RenderCacheKeys.UriStamper folder = there::get;
        String d0 = RenderCacheKeys.partKey(doc, 0, 1, 0, 5000, 10000, false, "x", folder), d1 = RenderCacheKeys.partKey(doc, 1, 2, 5000, 10000, 10000, true, "x", folder);
        String dSound = RenderCacheKeys.audioKey(doc, "x", folder);
        check("a part with a document is kept while nothing changed", d0 != null && d0.equals(RenderCacheKeys.partKey(doc, 0, 1, 0, 5000, 10000, false, "x", folder)));
        for (String k : new java.util.TreeSet<>(there.keySet())) {
            there.put(k, "2");
            boolean first = k.endsWith("Talk.md") || k.endsWith("mine.css") || k.endsWith("my-waves");
            check(k + " changed: the part that shows it is made again", !(first ? d0 : d1).equals(first
                    ? RenderCacheKeys.partKey(doc, 0, 1, 0, 5000, 10000, false, "x", folder) : RenderCacheKeys.partKey(doc, 1, 2, 5000, 10000, 10000, true, "x", folder)));
            check(k + " changed: the other part is kept", (first ? d1 : d0).equals(first
                    ? RenderCacheKeys.partKey(doc, 1, 2, 5000, 10000, 10000, true, "x", folder) : RenderCacheKeys.partKey(doc, 0, 1, 0, 5000, 10000, false, "x", folder)));
            check(k + " changed: the sound is kept", dSound != null && dSound.equals(RenderCacheKeys.audioKey(doc, "x", folder)));
            there.put(k, "1");
        }

        System.out.println("ExportSafetyTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
