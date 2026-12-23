package com.fadcam.joyfolder;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Puts an older copy of a piece of work into the folder as work of its own. A project or drawing is told apart by the id
 * inside its file, so a copy written as it was is taken for the one already on the list and never shown (edge hunt 12-22: a
 * restored backup and "bring back an earlier version" both did that). The copy gets a new id, and a project the copy's name.
 * Any other file, or one that cannot be read, is written byte for byte. Pure Java.
 */
public final class NewWork {

    private NewWork() {}

    private static final Pattern ID = Pattern.compile("(\"id\"\\s*:\\s*\")([^\"]+)(\")");

    /** Write {@code in} to the free path {@code to} as a piece of work of its own. */
    public static void write(JoyFolder jf, String to, InputStream in) throws IOException {
        write(jf, to, in, UUID.randomUUID().toString());
    }

    /**
     * Write {@code in} to {@code rel} as it is; or, when it is one of the pieces of work in {@code here} (ids), to {@code beside}
     * as work of its own. Looked at before anything is in the folder: closed half-way, neither is left as something it isn't.
     *
     * @return true when it went beside
     */
    static boolean writeUnlessHere(JoyFolder jf, String rel, InputStream in, java.util.Set<String> here, String beside) throws IOException {
        FileKind kind = FileKind.of(Placement.nameOf(rel));
        if (kind != FileKind.PROJECT && kind != FileKind.DRAWING) {
            jf.writeAtomicFrom(rel, in);
            return false;
        }
        File was = File.createTempFile("newwork", ".in");
        try {
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(was))) {
                pipe(in, out);
            }
            String id;
            try (InputStream src = new FileInputStream(was)) {
                id = idIn(kind, src);
            } catch (IOException | RuntimeException unreadable) {
                id = null;
            }
            boolean mine = id != null && here.contains(id);
            try (InputStream src = new BufferedInputStream(new FileInputStream(was))) {
                if (mine) write(jf, beside, src);
                else jf.writeAtomicFrom(rel, src);
            }
            return mine;
        } finally {
            was.delete();
        }
    }

    /** The same, under an id the caller gives it (BAK-2: two devices setting one file aside must make one piece of work). */
    static void write(JoyFolder jf, String to, InputStream in, String id) throws IOException {
        FileKind kind = FileKind.of(Placement.nameOf(to));
        if (kind != FileKind.PROJECT && kind != FileKind.DRAWING) {
            jf.writeAtomicFrom(to, in);
            return;
        }
        File was = File.createTempFile("newwork", ".in"), now = File.createTempFile("newwork", ".out");
        try {
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(was))) {
                pipe(in, out);
            }
            boolean done;
            try (InputStream src = new BufferedInputStream(new FileInputStream(was));
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(now))) {
                done = kind == FileKind.PROJECT ? project(src, out, FileKind.baseOf(Placement.nameOf(to)), id) : drawing(src, out, id);
            } catch (IOException | RuntimeException unreadable) {
                done = false;
            }
            try (InputStream src = new BufferedInputStream(new FileInputStream(done ? now : was))) {
                jf.writeAtomicFrom(to, src);
            }
        } finally {
            was.delete();
            now.delete();
        }
    }

    /** The id inside a project or drawing in the folder; null for any other file, or one that can't be read. */
    static String idOf(JoyFs fs, String rel) {
        FileKind kind = FileKind.of(Placement.nameOf(rel));
        if (kind != FileKind.PROJECT && kind != FileKind.DRAWING) return null;
        try (InputStream in = fs.open(rel)) {
            return idIn(kind, in);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private static String idIn(FileKind kind, InputStream from) throws IOException {
        InputStream doc = new BufferedInputStream(from);
        if (kind == FileKind.DRAWING) {
            ZipInputStream z = new ZipInputStream(doc);
            ZipEntry e;
            do e = z.getNextEntry(); while (e != null && !"document.json".equals(e.getName()));
            if (e == null) return null;
            doc = z;
        }
        byte[] head = new byte[8192];
        int n = 0, k;
        while (n < head.length && (k = doc.read(head, n, head.length - n)) > 0) n += k;
        Matcher m = ID.matcher(new String(head, 0, n, StandardCharsets.UTF_8));
        return m.find() ? m.group(2) : null;
    }

    private static boolean project(InputStream in, OutputStream out, String name, String id) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        pipe(in, all);
        JsonObject o = JsonParser.parseString(new String(all.toByteArray(), StandardCharsets.UTF_8)).getAsJsonObject();
        if (!o.has("id")) return false;
        o.addProperty("id", id);
        o.addProperty("name", name);
        out.write(new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o).getBytes(StandardCharsets.UTF_8));
        return true;
    }

    private static boolean drawing(InputStream in, OutputStream out, String id) throws IOException {
        boolean changed = false;
        ZipInputStream z = new ZipInputStream(in);
        ZipOutputStream o = new ZipOutputStream(out);
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) {
            boolean doc = "document.json".equals(e.getName());
            boolean stored = e.getMethod() == ZipEntry.STORED;
            ZipEntry n = new ZipEntry(e.getName());
            if (e.getTime() >= 0) n.setTime(e.getTime());
            if (!doc && !stored) {
                o.putNextEntry(n);
                pipe(z, o);
                o.closeEntry();
                continue;
            }
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            pipe(z, b);
            byte[] bytes = b.toByteArray();
            if (doc) {
                Matcher m = ID.matcher(new String(bytes, StandardCharsets.UTF_8));
                StringBuffer s = new StringBuffer();
                if (m.find()) {
                    m.appendReplacement(s, "$1" + Matcher.quoteReplacement(id) + "$3");
                    changed = true;
                }
                m.appendTail(s);
                bytes = s.toString().getBytes(StandardCharsets.UTF_8);
            }
            if (stored) {
                CRC32 crc = new CRC32();
                crc.update(bytes);
                n.setMethod(ZipEntry.STORED);
                n.setSize(bytes.length);
                n.setCompressedSize(bytes.length);
                n.setCrc(crc.getValue());
            }
            o.putNextEntry(n);
            o.write(bytes);
            o.closeEntry();
        }
        o.finish();
        o.flush();
        return changed;
    }

    private static void pipe(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
