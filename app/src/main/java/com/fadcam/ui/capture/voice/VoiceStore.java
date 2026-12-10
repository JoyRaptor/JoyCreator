package com.fadcam.ui.capture.voice;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * One recording's folder: its part files and {@link VoiceParts#JSON}. Segment file names are
 * relative to this folder, so the folder can be copied whole (the Joy Creator folder mirror).
 * Plain java.io, PC-tested.
 */
public final class VoiceStore {
    private final File dir;

    public VoiceStore(File dir) { this.dir = dir; }

    public File dir() { return dir; }

    /** {@code base/name}, or "name 2", "name 3"... when taken. */
    public static File freshDir(File base, String name) {
        File d = new File(base, name);
        for (int n = 2; d.exists(); n++) d = new File(base, name + " " + n);
        return d;
    }

    /** Moves a finished part file into the folder under the next part name; returns that name. */
    public synchronized String adopt(File recorded) throws IOException {
        mkdirs();
        List<String> names = new ArrayList<>();
        String[] list = dir.list();
        if (list != null) for (String n : list) names.add(n);
        String name = VoiceParts.nextName(names);
        File to = new File(dir, name);
        if (!recorded.renameTo(to)) {
            try (InputStream in = new FileInputStream(recorded); OutputStream out = new FileOutputStream(to)) {
                copy(in, out);
            }
            if (!recorded.delete()) recorded.deleteOnExit();
        }
        return name;
    }

    /** The file a segment names: relative to this folder, or as-is when absolute. */
    public File resolve(String file) {
        File f = new File(file);
        return f.isAbsolute() ? f : new File(dir, file);
    }

    /** Saves the state; a crash leaves the old file or the new one, never half of one. */
    public synchronized void save(VoiceState st) throws IOException {
        mkdirs();
        File json = new File(dir, VoiceParts.JSON), tmp = new File(dir, VoiceParts.JSON + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(VoiceJson.write(st).getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(json)) {
            // Windows (the PC tests) will not rename over a file; Android does.
            if (!json.delete() || !tmp.renameTo(json)) throw new IOException("could not save " + json);
        }
    }

    /** The saved state, or empty when there is none yet. */
    public synchronized VoiceState load() throws IOException {
        File json = new File(dir, VoiceParts.JSON);
        if (!json.isFile()) return VoiceState.EMPTY;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(json)) { copy(in, b); }
        try {
            return VoiceJson.read(new String(b.toByteArray(), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException("unreadable " + json, e);
        }
    }

    private void mkdirs() throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("could not make " + dir);
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
