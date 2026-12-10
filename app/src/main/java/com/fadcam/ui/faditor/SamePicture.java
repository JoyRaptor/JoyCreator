package com.fadcam.ui.faditor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * DR4-b (12-09): the same picture handed to a project twice is one layer, not two.
 *
 * <p>A JoyBrush image board sent to Studio ("Drawing" bubble, Send to Studio into an existing project) arrives as a
 * picture to put on a new layer. Sent again unchanged, it used to add a second layer and a second copy of the file.
 * The sprite-board path already knew better (BoardAttachPlan); this is the same rule for plain pictures: when a
 * picture layer already holds exactly these bytes, that layer is the answer. Only hand-offs use it: Add → Image the
 * person picks themself still adds what they asked for.</p>
 *
 * <p>Plain Java: the caller says how to open a link, so the JVM harness tests it.</p>
 */
public final class SamePicture {

    /** Opens a link's bytes; null or an exception when it cannot be read. */
    public interface Opener {
        @Nullable InputStream open(@NonNull String link) throws IOException;
    }

    private SamePicture() {}

    /** The first of {@code held} with exactly the bytes of {@code incoming}, or null (also when anything is unreadable). */
    @Nullable
    public static String match(@NonNull Opener o, @NonNull String incoming, @NonNull List<String> held) {
        byte[] want = read(o, incoming, MAX);
        if (want == null) return null;
        for (String h : held) {
            if (h == null) continue;
            if (h.equals(incoming)) return h;
            byte[] have = read(o, h, want.length + 1);
            if (have != null && java.util.Arrays.equals(want, have)) return h;
        }
        return null;
    }

    /** Pictures bigger than this are never compared (a hand-off board is a few MB at most). */
    static final int MAX = 64 * 1024 * 1024;

    /** At most {@code limit} bytes; null when unreadable or longer than {@code limit}. */
    @Nullable
    private static byte[] read(@NonNull Opener o, @NonNull String link, int limit) {
        try (InputStream in = o.open(link)) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > limit) return null;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
