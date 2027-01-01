package com.fadcam.ui.faditor.export;

import com.fadcam.ui.faditor.gif.KeptFilms;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * STU-gifroom, off device: an export counts room only for the GIF films it still has to make. It counted the kept ones too, so the
 * same project could be refused although nothing was to be made.
 */
public final class GifRoomTest {
    private static int passed, failed;

    private static void ok(boolean is, String what) {
        System.out.println((is ? "ok: " : "FAIL: ") + what);
        if (is) passed++; else failed++;
    }

    /** As the phone's check goes: it opens what is whole. */
    private static final Predicate<File> READS = f -> {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).endsWith("whole");
        } catch (java.io.IOException e) { return false; }
    };

    private static File write(File dir, String name, String what) throws Exception {
        File f = new File(dir, name);
        Files.write(f.toPath(), what.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("gifroom").toFile();
        String one = "gif-1111-", two = "gif-2222-";
        Map<String, Long> lasts = new LinkedHashMap<>();
        lasts.put(one, 60_000L);
        final long bps = 15_552_000L, film = 2 * 60_000L * bps / 8000, rest = 50L << 20;
        long free = rest;                                       // just enough for the export itself, by the service's own rule
        while (ExportSpace.shortOfSpace(rest, free)) free += 1 << 20;

        ok(KeptFilms.room(dir, lasts, bps, READS) == film, "no film there: counted as before");
        ok(ExportSpace.shortOfSpace(rest + KeptFilms.room(dir, lasts, bps, READS), free), "no film there, room just enough for the rest: refused as today");

        File kept = write(dir, one + "60000.mp4", "a film, whole");
        ok(KeptFilms.room(dir, lasts, bps, READS) == 0, "the film is there: takes none");
        ok(!ExportSpace.shortOfSpace(rest + KeptFilms.room(dir, lasts, bps, READS), free), "the same project, the film there, room just enough: goes on");
        ok(kept.equals(KeptFilms.find(dir, one, READS)) && KeptFilms.ms(kept, one) == 60_000, "and the export finds that film, with its length");

        lasts.put(two, 1000L);
        ok(KeptFilms.room(dir, lasts, bps, READS) == 2 * 1000L * bps / 8000, "of two GIFs only the one still to be made");
        lasts.remove(two);

        write(dir, one + "60000.mp4", "a film, cut sh");
        ok(KeptFilms.room(dir, lasts, bps, READS) == film && KeptFilms.find(dir, one, READS) == null, "a film that cannot be read: missing, and not used");
        write(dir, one + "60000.mp4", "");
        ok(KeptFilms.room(dir, lasts, bps, READS) == film, "an empty one: missing");
        kept.delete();
        write(dir, one + "60000.mp4.giffilm.part", "being made, whole");
        ok(KeptFilms.room(dir, lasts, bps, READS) == film, "a half one: missing");
        write(dir, one + "still.png", "whole");
        ok(KeptFilms.room(dir, lasts, bps, READS) == film, "one that stood still is tried again: missing");
        File single = write(dir, one + "single.png", "whole");
        ok(KeptFilms.room(dir, lasts, bps, READS) == 0 && KeptFilms.ms(single, one) == 0, "a GIF of one picture: its picture is there");

        for (File f : dir.listFiles()) f.delete();
        dir.delete();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
