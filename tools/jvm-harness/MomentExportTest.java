package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Detect's export (FR1-d7): the file stays readable by whoever has one from before. bash tools/jvm-harness/run-detectmoments.sh */
public final class MomentExportTest {
    static int bad;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    static ForensicsSnapshotWithMedia pic(String id, String kind, String uri) {
        ForensicsSnapshotWithMedia r = new ForensicsSnapshotWithMedia();
        r.snapshotUid = id;
        r.eventUid = "e1";
        r.mediaUid = "m1";
        r.eventType = "PERSON";
        r.className = kind;
        r.confidence = 0.81234f;
        r.capturedEpochMs = 1700000000123L;
        r.timelineMs = 4500;
        r.imageUri = uri;
        r.mediaUri = "file:///a \"film\".mp4";
        r.sha256 = "ab";
        return r;
    }

    static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) out.put(e.getName(), in.readAllBytes());
        }
        return out;
    }

    public static void main(String[] a) throws IOException {
        byte[] big = new byte[200_000];
        new java.util.Random(1).nextBytes(big);
        MomentExport.Pictures pictures = uri -> {
            if (uri.contains("gone")) throw new FileNotFoundException(uri);
            if (uri.contains("null")) return null;
            if (uri.contains("half")) return new InputStream() {
                int n;
                @Override public int read() throws IOException { if (n++ > 100) throw new IOException("broken"); return 7; }
                @Override public int read(byte[] b, int o, int l) throws IOException { b[o] = (byte) read(); return 1; }
            };
            return new ByteArrayInputStream(big);
        };
        List<ForensicsSnapshotWithMedia> rows = new ArrayList<>();
        rows.add(pic("s/1 a", "person", "file:///x/1.jpg"));
        rows.add(pic("s2", "tab\there \\ \"quoted\"\nnew", "file:///x/gone.jpg"));
        rows.add(pic("s/1 a", "person", "content://some.place/files/77"));
        rows.add(pic("s4", "person", "file:///x/null.PNG"));
        rows.add(pic("s5", "person", "file:///x/half.PNG"));
        rows.add(pic("s6", null, null));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> steps = new ArrayList<>();
        int in = MomentExport.write(rows, pictures, out, 99, steps::add);
        Map<String, byte[]> got = unzip(out.toByteArray());
        String list = new String(got.get("manifest.json"), StandardCharsets.UTF_8);
        check("one missing picture does not stop the others (" + in + ")", in == 3 && got.size() == 4);
        check("names as they were", got.containsKey("snapshots/s_1_a.jpg"));
        check("two of one name are both kept", got.containsKey("snapshots/s_1_a-2.jpg"));
        check("pictures are whole", java.util.Arrays.equals(big, got.get("snapshots/s_1_a.jpg")));
        check("one that breaks off is kept as far as it goes", got.get("snapshots/s5.png").length == 101);
        check("every step is told", steps.size() == 6 && steps.get(5) == 6);
        check("the list begins as it did", list.startsWith("{\"generated_at\":99,\"snapshots\":[{\"snapshot_uid\":\"s/1 a\",\"event_uid\":\"e1\","
                + "\"media_uid\":\"m1\",\"event_type\":\"PERSON\",\"class_name\":\"person\",\"confidence\":0.8123,\"captured_epoch_ms\":1700000000123,"
                + "\"timeline_ms\":4500,\"media_uri\":\"file:///a \\\"film\\\".mp4\",\"media_missing\":false,\"sha256\":\"ab\",\"file\":\"snapshots/s_1_a.jpg\"},"));
        check("it says which have no picture", list.contains("\"snapshot_uid\":\"s2\"") && list.split("\"file\":\"\"").length == 4);
        check("odd signs are written as JSON wants them", list.contains("tab\\u0009here \\\\ \\\"quoted\\\"\\nnew") && list.endsWith("}]}"));

        out = new ByteArrayOutputStream();
        check("nothing gives an empty list", MomentExport.write(new ArrayList<>(), pictures, out, 1, n -> true) == 0
                && new String(unzip(out.toByteArray()).get("manifest.json"), StandardCharsets.UTF_8).equals("{\"generated_at\":1,\"snapshots\":[]}"));
        boolean full = false, stopped = false;
        try {
            MomentExport.write(rows, pictures, new OutputStream() {
                int n;
                @Override public void write(int b) throws IOException { if (n++ > 5000) throw new IOException("no room"); }
            }, 1, n -> true);
        } catch (IOException e) {
            full = true;
        }
        try {
            MomentExport.write(rows, pictures, new ByteArrayOutputStream(), 1, n -> n < 2);
        } catch (MomentExport.Stopped e) {
            stopped = true;
        }
        check("a full phone is an error, not half an export called done", full);
        check("it can be stopped", stopped);
        System.out.println(bad == 0 ? "MomentExportTest: ok" : "MomentExportTest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
