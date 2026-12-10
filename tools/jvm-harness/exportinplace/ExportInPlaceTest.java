package com.fadcam.joyfolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * STU-5e (2026-12-10): a Studio export is written in place in the Joy Creator folder and then MOVED
 * into its place, never copied there afterwards. Note 9 queue 30: the copy after every export took
 * 2.9 s (67 MB) to 5.8 s (92 MB), 9-32% of the export. The REAL JoyFolder on a temporary folder; the
 * export's muxer is stood in for by a plain file write to the path, as the app's fd write is.
 */
public class ExportInPlaceTest {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    /** Counts the bytes anything writes through the folder's own streams (a copy would). */
    static final class CountingFs implements JoyFs {
        final FileJoyFs in;
        long written;
        CountingFs(FileJoyFs in) { this.in = in; }
        public List<Entry> list(String relDir) throws IOException { return in.list(relDir); }
        public Entry stat(String rel) throws IOException { return in.stat(rel); }
        public InputStream open(String rel) throws IOException { return in.open(rel); }
        public OutputStream create(String rel) throws IOException {
            OutputStream o = in.create(rel);
            return new java.io.FilterOutputStream(o) {
                @Override public void write(byte[] b, int off, int len) throws IOException { written += len; o.write(b, off, len); }
                @Override public void write(int b) throws IOException { written++; o.write(b); }
            };
        }
        public boolean rename(String rel, String newName) throws IOException { return in.rename(rel, newName); }
        public boolean move(String rel, String newParentRel) throws IOException { return in.move(rel, newParentRel); }
        public void mkdirs(String relDir) throws IOException { in.mkdirs(relDir); }
        public boolean delete(String rel) throws IOException { return in.delete(rel); }
    }

    static byte[] read(File f) throws IOException { return Files.readAllBytes(f.toPath()); }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("exportinplace").toFile();
        try {
            long now = 1_765_300_000_000L;
            CountingFs fs = new CountingFs(new FileJoyFs(root));
            JoyFolder jf = JoyFolder.open(fs);
            fs.mkdirs("Exports");
            Files.write(new File(root, "Exports/Promo.mp4").toPath(), new byte[]{1, 2, 3});   // an earlier export

            String w = jf.beginWrite("Promo.mp4", now);
            check("the file being written lives in the hidden Writing folder",
                    w.equals(".joycreator/Writing/Promo.mp4"), w);
            check("it starts empty", fs.stat(w) != null && fs.stat(w).size == 0, "" + fs.stat(w));

            // the export's muxer writes it in place (an fd onto this document in the app)
            byte[] video = new byte[3 * 1024 * 1024 + 17];
            new Random(5).nextBytes(video);
            try (FileOutputStream out = new FileOutputStream(new File(root, w))) {
                out.write(video, 0, video.length / 2);
                // the Library opens the folder while the export is still writing: nothing of it may go
                JoyFolder.open(new FileJoyFs(root));
                out.write(video, video.length / 2, video.length - video.length / 2);
            }
            check("opening the folder mid-export leaves the file being written alone",
                    Arrays.equals(read(new File(root, w)), video), "" + new File(root, w).length());

            long before = fs.written;
            String rel = jf.finishWrite(w, "Exports", "Promo.mp4", "export");
            check("finished under a free name beside the earlier export", rel.equals("Exports/Promo 2.mp4"), rel);
            check("the finished file holds every byte the muxer wrote",
                    Arrays.equals(read(new File(root, "Exports/Promo 2.mp4")), video), "");
            check("finishing moves the file: no byte is copied again", fs.written - before == 0,
                    (fs.written - before) + " bytes rewritten");
            check("the earlier export is untouched", read(new File(root, "Exports/Promo.mp4")).length == 3, "");
            check("nothing is left in the Writing folder", fs.list(JoyFolder.WRITING).isEmpty(),
                    "" + fs.list(JoyFolder.WRITING).size());
            FolderIndex.Item it = jf.index.get("Exports/Promo 2.mp4");
            check("the index lists the export with its size and origin",
                    it != null && it.size == video.length && "export".equals(it.origin), "" + it);

            // a failed or stopped export leaves nothing behind
            String gone = jf.beginWrite("Draft.mp4", now);
            Files.write(new File(root, gone).toPath(), new byte[]{9, 9});
            jf.dropWrite(gone);
            check("a dropped write is removed", fs.stat(gone) == null, "");

            // a run that died a day ago left its file; a new export clears it, a fresh one stays
            String old = jf.beginWrite("Old.mp4", now);
            String fresh = jf.beginWrite("Fresh.mp4", now);
            new File(root, old).setLastModified(now - 2L * 24 * 60 * 60 * 1000);
            new File(root, fresh).setLastModified(now - 60_000);
            String next = jf.beginWrite("Next.mp4", now);
            check("a two-day-old leftover is cleared", fs.stat(old) == null, "");
            check("a minute-old file being written is kept", fs.stat(fresh) != null, "");
            check("two writes at once get different names",
                    !jf.beginWrite("Next.mp4", now).equals(next), "");
        } finally {
            deleteTree(root);
        }
        System.out.println("ExportInPlaceTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
