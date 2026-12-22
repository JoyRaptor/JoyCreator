package com.fadcam.ui.library;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Words the Joy Creator folder would not take (its SD card out, access gone, the phone full), kept inside the app until the
 * document is opened again. On a full phone there was no room for this copy either, so the words went with the screen (edge
 * hunt 12-22): a little room is set aside while there is some, and the words are written into it. Plain Java, host-tested.
 */
class DocDrafts {

    /** Set aside for one document's words. */
    static final int ROOM = 256 * 1024;

    /** One lock for every screen and the folder thread: they share the files. */
    private static final Object LOCK = new Object();

    private final File dir;

    DocDrafts(File dir) {
        this.dir = dir;
    }

    private File file(String rel) {
        return new File(dir, UUID.nameUUIDFromBytes(rel.getBytes(StandardCharsets.UTF_8)) + ".txt");
    }

    private File room() {
        return new File(dir, "room");
    }

    /** Set the room aside, if it isn't already; quiet when there is none to be had. */
    void reserve() {
        synchronized (LOCK) {
            File room = room();
            if (room.length() >= ROOM) return;
            dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(room)) {
                out.write(new byte[ROOM]);
                out.getFD().sync();
            } catch (IOException e) {
                room.delete();
            }
        }
    }

    /** Keep {@code body} for this document. False: it could not be kept, and an earlier kept copy is still as it was. */
    boolean keep(String rel, String body) {
        synchronized (LOCK) {
            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            dir.mkdirs();
            File from = new File(dir, "writing");
            try (FileOutputStream out = create(from)) {
                out.write(data);
                out.getFD().sync();
            } catch (IOException e) {
                from.delete();
                from = room();
                if (data.length > from.length()) return false;
                try (RandomAccessFile out = new RandomAccessFile(from, "rw")) {   // over what is there already: takes no new room
                    out.write(data);
                    out.setLength(data.length);
                    out.getFD().sync();
                } catch (IOException full) {
                    return false;
                }
            }
            File f = file(rel);
            return from.renameTo(f) || (f.delete() && from.renameTo(f));
        }
    }

    /** A new file to write into; the host test stands in for a full phone here. */
    FileOutputStream create(File f) throws IOException {
        return new FileOutputStream(f);
    }

    void drop(String rel) {
        synchronized (LOCK) {
            file(rel).delete();
        }
    }

    /** The words kept for this document, or null. */
    String read(String rel) {
        synchronized (LOCK) {
            File f = file(rel);
            if (!f.isFile()) return null;
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
                return new String(b.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return null;
            }
        }
    }
}
