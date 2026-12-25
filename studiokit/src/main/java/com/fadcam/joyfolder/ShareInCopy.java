package com.fadcam.joyfolder;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.TimeZone;

/**
 * One file another app shares into Joy Creator, copied into the folder: whole, once, and under a name something can
 * open. The sender's word is not taken for any of it. It may give no size or a wrong one, no name, no type or the
 * wrong type, send nothing at all, or take its permission back half way (12-25). Whatever goes wrong is thrown with
 * words for the person ({@link SpaceErrors#plain}), and nothing half-finished stays in the folder.
 *
 * <p>Pure Java so every one of those is tested on a plain JVM (tools/joyfolder-tests).</p>
 */
public final class ShareInCopy {

    private ShareInCopy() {}

    /** The shared file; opened more than once, and never null. */
    public interface Source { InputStream open() throws IOException; }

    public static final class Got {
        /** Its path in the folder. */
        public String rel;
        /** It was in the folder before: nothing was added. */
        public boolean already;
    }

    /** How much of a file's start {@link #endingOf} reads. */
    public static final int HEAD = 64;

    /**
     * @param name         the name the sender gave, or empty
     * @param typeEnding   the ending for the type it declared (".jpg"), or null
     * @param size         the size it gave; 0 or less when it gave none
     * @param originalGoes the original is removed afterwards: the copy must then be exactly the size it gave, and one that
     *                     is "already there" the same byte for byte
     */
    public static Got bring(JoyFolder jf, String dir, String name, String typeEnding, String app, long now, TimeZone zone,
                            long size, Source from, boolean originalGoes, JoyFolder.Progress progress) throws IOException {
        Got got = new Got();
        if (size > 0) {
            got.rel = findThere(jf, size, from);
            if (got.rel != null && originalGoes) {
                try (InputStream in = from.open()) {
                    if (!same(jf, in, got.rel)) got.rel = null;
                }
            }
            if (got.rel != null) {
                got.already = true;
                return got;
            }
        }
        final String[] there = {null};
        try (InputStream in = new BufferedInputStream(from.open(), 256 * 1024)) {
            byte[] head = new byte[HEAD];
            in.mark(HEAD);
            int n = readFully(in, head);
            if (n == 0) throw new IOException("it is empty: the app it came from sent a file with nothing in it");
            in.reset();
            got.rel = jf.addFile(dir, nameFor(name, typeEnding, endingOf(head, n), app, now, zone), in, "share-in", progress, (rel, came) -> {
                // A sender that stops part way just ends its stream: nothing threw, and it is not a copy (2026-11-10).
                if (size > 0 && (originalGoes ? came != size : came < size)) {
                    throw new IOException("only part of it came through. Share it again");
                }
                // With no size there was no telling beforehand that it is here already.
                if (size <= 0) there[0] = sameFile(jf, rel, came);
                return there[0];
            });
        }
        got.already = there[0] != null;
        return got;
    }

    /** The folder's own copy of a shared file of this size, or null. */
    public static String findThere(JoyFolder jf, long size, Source from) throws IOException {
        String print;
        try (InputStream in = from.open()) {
            print = Fingerprint.of(in, size);
        } catch (java.io.EOFException shorter) {
            return null;   // it is not the size it said: the copy tells whether anything is wrong
        }
        return jf.index.findThere(jf.fs, null, print, new FolderIndex.Look());
    }

    /** Another file in the folder with exactly the bytes of {@code rel}, or null. */
    private static String sameFile(JoyFolder jf, String rel, long size) throws IOException {
        String print = Fingerprint.of(jf.fs, rel);
        for (FolderIndex.Item it : jf.index.items()) {
            if (it.size != size || it.path.equals(rel)) continue;
            JoyFs.Entry e = jf.fs.stat(it.path);
            if (e == null || e.dir || e.size != size || !print.equals(jf.index.fingerprintOf(jf.fs, it.path))) continue;
            try (InputStream in = jf.fs.open(rel)) {
                if (same(jf, in, it.path)) return it.path;
            }
        }
        return null;
    }

    /** True when {@code source} holds exactly the bytes of the folder file {@code rel}; can't tell counts as no. Leaves {@code source} open. */
    public static boolean same(JoyFolder jf, InputStream source, String rel) {
        try (InputStream y = jf.fs.open(rel)) {
            byte[] p = new byte[256 * 1024], q = new byte[256 * 1024];
            while (true) {
                int n = readFully(source, p);
                if (n != readFully(y, q)) return false;
                if (n == 0) return true;
                for (int i = 0; i < n; i++) if (p[i] != q[i]) return false;
            }
        } catch (IOException e) {
            return false;
        }
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n <= 0) break;
            off += n;
        }
        return off;
    }

    /** The name it is saved under: the sender's, with an ending that says what is in it. */
    static String nameFor(String name, String typeEnding, String byBytes, String app, long now, TimeZone zone) {
        String n = name == null ? "" : name.trim();
        String end = byBytes != null ? byBytes : typeEnding;
        FileKind named = FileKind.of(n);
        if (n.isEmpty()) return ReadableNames.forShareIn(n, app, now, zone, end);
        if (end != null && named == FileKind.OTHER) {
            String own = shortEnding(n);
            if (own.isEmpty()) n += end;                                                   // "Dr. Smith talk" has none
            else if (byBytes != null) n = n.substring(0, n.length() - own.length()) + end;   // "Clip.tmp"
        } else if (byBytes != null && (isPicture(named) && isFilmOrSound(FileKind.of("a" + byBytes))
                || isFilmOrSound(named) && isPicture(FileKind.of("a" + byBytes)))) {
            n = FileKind.baseOf(n) + byBytes;   // a film called ".jpg" opens nowhere
        }
        return ReadableNames.forShareIn(n, app, now, zone, null);
    }

    private static boolean isPicture(FileKind k) { return k == FileKind.IMAGE; }

    private static boolean isFilmOrSound(FileKind k) { return k == FileKind.VIDEO || k == FileKind.AUDIO; }

    private static final java.util.regex.Pattern SHORT_ENDING = java.util.regex.Pattern.compile("\\.(?=[0-9]*[A-Za-z])[A-Za-z0-9]{1,5}$");

    /** ".avi" of "Old.avi"; nothing for "Dr. Smith talk" or "Meeting v1.2". */
    private static String shortEnding(String name) {
        java.util.regex.Matcher m = SHORT_ENDING.matcher(name);
        return m.find() && m.start() > 0 ? m.group() : "";
    }

    /** The ending a file's first bytes call for (".mp4"), or null when they are nothing Joy Creator knows. */
    public static String endingOf(byte[] h, int n) {
        if (at(h, n, 0, "\u0089PNG")) return ".png";
        if (at(h, n, 0, "\u00FF\u00D8\u00FF")) return ".jpg";
        if (at(h, n, 0, "GIF8")) return ".gif";
        if (at(h, n, 0, "RIFF")) return at(h, n, 8, "WEBP") ? ".webp" : at(h, n, 8, "WAVE") ? ".wav" : null;
        if (at(h, n, 0, "\u001A\u0045\u00DF\u00A3")) {
            for (int i = 4; i < n; i++) if (at(h, n, i, "webm")) return ".webm";
            return ".mkv";
        }
        if (at(h, n, 0, "OggS")) {
            for (int i = 4; i < n; i++) if (at(h, n, i, "OpusHead")) return ".opus";
            return ".ogg";
        }
        if (at(h, n, 0, "fLaC")) return ".flac";
        if (at(h, n, 0, "ID3")) return ".mp3";
        if (at(h, n, 0, "\u00FF\u00FB") || at(h, n, 0, "\u00FF\u00F3") || at(h, n, 0, "\u00FF\u00F2")) return ".mp3";
        if (at(h, n, 0, "\u00FF\u00F1") || at(h, n, 0, "\u00FF\u00F9")) return ".aac";
        if (at(h, n, 4, "ftyp") && n >= 12) {
            for (String b : new String[]{"heic", "heix", "hevc", "mif1", "msf1"}) if (at(h, n, 8, b)) return ".heic";
            if (at(h, n, 8, "avif") || at(h, n, 8, "avis")) return null;   // a picture, of a kind the folder has no name for
            if (at(h, n, 8, "M4A") || at(h, n, 8, "M4B")) return ".m4a";
            if (at(h, n, 8, "qt")) return ".mov";
            return at(h, n, 8, "3g") ? ".3gp" : ".mp4";
        }
        return null;
    }

    private static boolean at(byte[] h, int n, int from, String what) {
        if (from + what.length() > n) return false;
        for (int i = 0; i < what.length(); i++) if ((h[from + i] & 0xFF) != what.charAt(i)) return false;
        return true;
    }

    /** The file name in a link that came without one ("primary:DCIM/Beach.jpg"), or empty when it holds only a number. */
    public static String nameInLink(String last) {
        if (last == null) return "";
        String n = last.substring(Math.max(last.lastIndexOf('/'), last.lastIndexOf(':')) + 1);
        return FileKind.of(n) == FileKind.OTHER ? "" : n;
    }
}
