package cc.joycreator.portal;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The disk side of both directions, without Android: emptying the inbox, and clearing the copies made to send. */
final class PortalFiles {

    /** The engine keeps unfinished files here; never touched. */
    private static final String PARTS = ".portal-part";
    /** Names the job that needs a folder of copies. A shared name can never start with a dot. */
    private static final String JOB = ".job";
    private static final long DAY = 24L * 60 * 60 * 1000;

    /** Puts one received file where the owner finds it. */
    interface Publisher {
        /** @param folders "" or "a/b/": where it lay inside the inbox. False keeps the file for next time. */
        boolean publish(File file, String folders);
    }

    private PortalFiles() { }

    /**
     * Hand every finished file over and delete it here. Only call this while nothing is being received. The engine
     * claims a name with an empty file just before moving the real one in, so a brand-new empty file waits.
     */
    static int sweep(File inbox, Publisher to, long now) {
        return sweep(inbox, "", to, now);
    }

    private static int sweep(File dir, String folders, Publisher to, long now) {
        File[] in = dir.listFiles();
        if (in == null) return 0;
        int moved = 0;
        for (File f : in) {
            if (f.getName().equals(PARTS)) continue;
            if (f.isDirectory()) {
                moved += sweep(f, folders + f.getName() + "/", to, now);
                String[] left = f.list();
                if (left != null && left.length == 0) f.delete();
            } else if ((f.length() > 0 || now - f.lastModified() > 10_000) && to.publish(f, folders) && f.delete()) {
                moved++;
            }
        }
        return moved;
    }

    /** Streams, never holding more than a small buffer. */
    static void copy(InputStream in, OutputStream out, Stop stop) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int n; (n = in.read(buffer)) != -1; ) {
            out.write(buffer, 0, n);
            stop.check(n);
        }
    }

    /** Told after each piece; throws to stop the copy. */
    interface Stop {
        void check(int bytes) throws IOException;
    }

    static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            copy(in, out, n -> { });
        }
    }

    static void mark(File folder, String job) throws IOException {
        try (OutputStream out = new FileOutputStream(new File(folder, JOB))) {
            out.write(job.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private static String job(File folder) {
        File f = new File(folder, JOB);
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[128];
            int n = in.read(b);
            return n <= 0 ? null : new String(b, 0, n, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** The job is over: its copies go. */
    static void clear(File outgoing, String job) {
        File[] all = outgoing.listFiles();
        if (all == null) return;
        for (File f : all) if (job.equals(job(f))) delete(f);
    }

    /**
     * What nothing will clear any more. A queued send is kept as long as the engine keeps it (14 days); copies that
     * never became a job go after 3.
     */
    static void clearOld(File outgoing, long now) {
        File[] all = outgoing.listFiles();
        if (all == null) return;
        for (File f : all) if (now - f.lastModified() > (job(f) == null ? 3 : 15) * DAY) delete(f);
    }

    static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File child : in) delete(child);
        f.delete();
    }
}
