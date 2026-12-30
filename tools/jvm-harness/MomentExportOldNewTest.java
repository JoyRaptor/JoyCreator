package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/**
 * Detect's export, the old writing and ours on the same moments (FR1-d7): the same file names, the same pictures byte for byte,
 * the same list but for what ours adds. And where they differ, which is where the old one failed. bash tools/jvm-harness/run-detectmoments.sh
 */
public final class MomentExportOldNewTest {
    static int bad;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    static byte[] picture(String uri) {
        byte[] b = new byte[3000 + uri.length() * 37];
        new Random(uri.hashCode()).nextBytes(b);
        return b;
    }

    static final MomentExport.Pictures PICTURES = uri -> {
        if (uri.contains("gone")) throw new FileNotFoundException(uri);
        return new ByteArrayInputStream(picture(uri));
    };

    static byte[] old(List<ForensicsSnapshotWithMedia> rows) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OldExport.write(rows, PICTURES, out, 1700000000000L);
        return out.toByteArray();
    }

    static byte[] ours(List<ForensicsSnapshotWithMedia> rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MomentExport.write(rows, PICTURES, out, 1700000000000L, n -> true);
        return out.toByteArray();
    }

    /** Moments as the writer makes them: ids of letters, digits and dashes, pictures that end in .jpg, films with ordinary names. */
    static List<ForensicsSnapshotWithMedia> usual(int n, long seed) {
        Random r = new Random(seed);
        String[] kinds = {"person", "dog", "cat", "car", "stop sign", "bird", null}, types = {"PERSON", "PET", "PET", "VEHICLE", "OBJECT", "PET", "OBJECT"};
        List<ForensicsSnapshotWithMedia> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int k = r.nextInt(kinds.length);
            ForensicsSnapshotWithMedia row = MomentExportTest.pic(Long.toHexString(r.nextLong()) + "-" + i, kinds[k],
                    r.nextInt(9) == 0 ? "content://media/external/images/media/" + (1000 + i) : "file:///storage/FadCam/Forensics/Snapshots/2026-12-0" + (1 + r.nextInt(9)) + "/film/" + i + (r.nextInt(7) == 0 ? ".PNG" : ".jpg"));
            row.eventUid = "e" + r.nextInt(40);
            row.mediaUid = r.nextInt(12) == 0 ? null : "m" + r.nextInt(5);
            row.eventType = types[k];
            row.confidence = r.nextInt(15) == 0 ? 1f : r.nextFloat();
            row.capturedEpochMs = 1700000000000L + r.nextInt(1 << 30);
            row.timelineMs = r.nextInt(600000);
            row.mediaUri = r.nextInt(10) == 0 ? null : "file:///storage/FadCam/Camera/Tom's \"first\" film " + r.nextInt(5) + ".mp4";
            row.mediaMissing = r.nextInt(6) == 0;
            row.sha256 = r.nextInt(8) == 0 ? null : Long.toHexString(r.nextLong());
            rows.add(row);
        }
        return rows;
    }

    public static void main(String[] a) throws Exception {
        int same = 0, runs = 40;
        String first = null;
        for (int seed = 0; seed < runs; seed++) {
            List<ForensicsSnapshotWithMedia> rows = usual(seed == 0 ? 0 : 1 + seed * 7, seed);
            Map<String, byte[]> o = MomentExportTest.unzip(old(rows)), n = MomentExportTest.unzip(ours(rows));
            boolean ok = new TreeSet<>(o.keySet()).equals(new TreeSet<>(n.keySet()));
            for (String name : o.keySet()) if (ok && !name.equals("manifest.json")) ok = Arrays.equals(o.get(name), n.get(name));
            String was = new String(o.get("manifest.json"), StandardCharsets.UTF_8), is = new String(n.get("manifest.json"), StandardCharsets.UTF_8);
            // Ours says, last in each moment's line, which file holds its picture. Without that the list is the old one, sign for sign.
            ok = ok && is.replaceAll(",\"file\":\"snapshots/[^\"]*\"\\}", "}").equals(was) && count(is, "\"file\":\"snapshots/") == rows.size();
            if (ok) same++;
            else if (first == null) first = "rows " + rows.size() + "\nold  " + was + "\nours " + is;
        }
        check("usual moments, " + runs + " exports of 0 to 274 pictures: the same file names, every picture byte for byte, and the same list but for"
                + " the file name ours adds to each (" + same + " alike)" + (first == null ? "" : "\n" + first), same == runs);

        // ---- where they differ: each is a place the old export broke
        List<ForensicsSnapshotWithMedia> rows = usual(5, 99);
        rows.get(2).imageUri = "file:///x/gone.jpg";
        check("a picture that is gone: the old export stops with an error and nothing is exported; ours leaves it out, says so in the list, and exports the other four",
                fails(rows) && MomentExportTest.unzip(ours(rows)).size() == 5
                        && new String(MomentExportTest.unzip(ours(rows)).get("manifest.json"), StandardCharsets.UTF_8).contains("\"file\":\"\""));
        rows = usual(4, 98);
        rows.get(3).snapshotUid = rows.get(0).snapshotUid;
        rows.get(3).imageUri = rows.get(0).imageUri;
        check("two pictures of one name: the old export stops with an error; ours keeps both, the second with -2", fails(rows)
                && MomentExportTest.unzip(ours(rows)).containsKey("snapshots/" + rows.get(0).snapshotUid + "-2.jpg"));
        rows = usual(3, 97);
        rows.get(1).className = "tab\there";
        rows.get(2).confidence = Float.NaN;
        String was = new String(MomentExportTest.unzip(old(rows)).get("manifest.json"), StandardCharsets.UTF_8);
        String is = new String(MomentExportTest.unzip(ours(rows)).get("manifest.json"), StandardCharsets.UTF_8);
        check("a tab in a name and a sureness that is no number: the old list is then no JSON any reader takes (a bare tab, NaN); ours writes \\u0009 and 0",
                was.contains("tab\there") && was.contains("\"confidence\":NaN") && is.contains("tab\\u0009here") && is.contains("\"confidence\":0.0000") && !is.contains("NaN"));
        rows = usual(3, 96);
        byte[] o = old(rows), n = ours(rows);
        List<String> oldOrder = new ArrayList<>(MomentExportTest.unzip(o).keySet()), ourOrder = new ArrayList<>(MomentExportTest.unzip(n).keySet());
        check("the order in the file: the old one writes the list first, ours last (it has to know which pictures went in); a reader finds both by name",
                oldOrder.get(0).equals("manifest.json") && ourOrder.get(ourOrder.size() - 1).equals("manifest.json"));
        rows = usual(2, 95);
        rows.get(0).imageUri = "file:///x/picture.j_g";
        check("an ending that is no ending (.j_g): the old one keeps it, ours calls the picture .jpg",
                MomentExportTest.unzip(old(rows)).containsKey("snapshots/" + rows.get(0).snapshotUid + ".j_g")
                        && MomentExportTest.unzip(ours(rows)).containsKey("snapshots/" + rows.get(0).snapshotUid + ".jpg"));
        System.out.println(bad == 0 ? "MomentExportOldNewTest: ok" : "MomentExportOldNewTest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    static boolean fails(List<ForensicsSnapshotWithMedia> rows) {
        try {
            old(rows);
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    static int count(String in, String what) {
        int n = 0;
        for (int at = in.indexOf(what); at >= 0; at = in.indexOf(what, at + 1)) n++;
        return n;
    }
}