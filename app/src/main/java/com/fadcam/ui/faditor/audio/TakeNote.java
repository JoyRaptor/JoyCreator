package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The note that lies beside a voice take from its first moment until the take is in a saved project: whose it is and where
 * it goes. Opening the project finds the takes that still have one (the app was killed while somebody was talking, or the
 * phone was too full to save) and puts them back. Plain Java: {@code VoiceTakeTest} on the PC.
 */
public final class TakeNote {
    private static final String END = ".take", FIRST = "joy take 1";

    @NonNull public final File wav;
    /** Where the playhead was, and how much later than the voice the film began ({@link TakeClock}). */
    public final long startMs, apartMs;

    private TakeNote(File wav, long startMs, long apartMs) {
        this.wav = wav;
        this.startMs = startMs;
        this.apartMs = apartMs;
    }

    private static File of(File wav) { return new File(wav.getPath() + END); }

    public static void write(@NonNull File wav, @NonNull String projectId, long startMs, long apartMs) throws IOException {
        File to = of(wav), fresh = new File(to.getPath() + ".new");   // the old note stays until the new one is whole: the phone may be full
        try {
            try (FileOutputStream o = new FileOutputStream(fresh)) {
                o.write((FIRST + "\n" + projectId + "\n" + startMs + "\n" + apartMs + "\n").getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            }
            if (!fresh.renameTo(to) && !(to.delete() && fresh.renameTo(to))) throw new IOException("no note beside " + wav.getName());
        } finally {
            fresh.delete();
        }
    }

    public static void clear(@NonNull File wav) { of(wav).delete(); }

    /** The takes in {@code dir} that this project never got, oldest first. */
    @NonNull
    public static List<TakeNote> left(@NonNull File dir, @NonNull String projectId) {
        List<TakeNote> out = new ArrayList<>();
        File[] notes = dir.listFiles((d, n) -> n.endsWith(END));
        if (notes == null) return out;
        Arrays.sort(notes);
        for (File n : notes) {
            File wav = new File(n.getPath().substring(0, n.getPath().length() - END.length()));
            if (!wav.exists()) {
                n.delete();
                continue;
            }
            TakeNote t = read(n, wav, projectId);
            if (t != null) out.add(t);
        }
        return out;
    }

    @Nullable
    private static TakeNote read(File note, File wav, String projectId) {
        byte[] b = new byte[1024];
        try (InputStream in = new FileInputStream(note)) {
            String[] l = new String(b, 0, Math.max(0, in.read(b)), StandardCharsets.UTF_8).split("\n");
            if (l.length < 4 || !FIRST.equals(l[0]) || !projectId.equals(l[1])) return null;
            return new TakeNote(wav, Math.max(0, Long.parseLong(l[2])), Long.parseLong(l[3]));
        } catch (IOException | NumberFormatException e) {
            return null;
        }
    }

    /** Whether a saved project speaks of this take: only then may the note go. */
    public static boolean isIn(@NonNull File saved, @NonNull File wav) {
        byte[] want = wav.getName().getBytes(StandardCharsets.UTF_8), buf = new byte[1 << 16];
        int have = 0;
        try (InputStream in = new FileInputStream(saved)) {
            for (int n; (n = in.read(buf, have, buf.length - have)) > 0; ) {
                have += n;
                for (int i = 0; i + want.length <= have; i++) {
                    int k = 0;
                    while (k < want.length && buf[i + k] == want[k]) k++;
                    if (k == want.length) return true;
                }
                int keep = Math.min(have, want.length - 1);
                System.arraycopy(buf, have - keep, buf, 0, keep);
                have = keep;
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }
}
